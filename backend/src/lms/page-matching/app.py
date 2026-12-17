import hmac
import io
import logging
import os
import re
from time import monotonic
from uuid import uuid4
from threading import Lock

if os.getenv("LMS_OTEL_ENABLED") == "true":
    from opentelemetry.instrumentation.auto_instrumentation import initialize

    initialize()

import cv2
import numpy as np
from flask import Flask, abort, jsonify, request, send_file
from opentelemetry import metrics, trace
from opentelemetry.trace import StatusCode
from PIL import Image, UnidentifiedImageError

from index_pdf import ROOT, connect
from worker import Supervisor, align_image, preview_filter
from preprocessing import FILTERS, EsdnetUnavailable, preprocess

app = Flask(__name__)
app.config["MAX_CONTENT_LENGTH"] = 10 * 1024 * 1024
Image.MAX_IMAGE_PIXELS = 25_000_000
secret = os.environ["PAGE_MATCHING_TOKEN"]
if not secret:
    raise RuntimeError("PAGE_MATCHING_TOKEN must be configured")

inference = Lock()
supervisor = Supervisor(inference)
matching_limit_ms = int(os.getenv("PAGE_MATCHING_DEADLINE_MS", "100000"))
logger = logging.getLogger(__name__)
tracer = trace.get_tracer(__name__)
job_duration = metrics.get_meter(__name__).create_histogram("lms.page_matching.job.duration", unit="s")


@app.before_request
def require_internal_token():
    supplied = request.headers.get("X-Page-Matching-Token", "")
    if not hmac.compare_digest(supplied.encode(), secret.encode()):
        abort(403)


@app.post("/identify")
@app.post("/align")
@app.post("/align-preview")
def identify_image():
    if request.mimetype not in ("image/jpeg", "image/png"):
        abort(415)
    document = request.args.get("documentId")
    page = request.args.get("pageNumber", type=int)
    if (document is not None or "pageNumber" in request.args) and (
            request.path not in ("/identify", "/align-preview") or not document
            or not re.fullmatch("[0-9a-f]{64}", document) or (request.path == "/identify" and "pageNumber" in request.args)
            or (request.path == "/align-preview" and (not page or not 0 < page < 2**31))):
        abort(422)
    selection = (document, page) if document else None
    return supervise(align_image, (request.path, request.mimetype, request.get_data(), selection), matching_limit_ms)


def supervise(operation, args, limit_ms):
    analysis_id = request.headers.get("X-Analysis-Id", str(uuid4()))
    if not re.fullmatch("[0-9a-f-]{36}", analysis_id):
        abort(422)
    budget = request.headers.get("X-Analysis-Budget-Ms", str(limit_ms))
    if not budget.isdecimal() or len(budget) > 8:
        abort(422)
    started = monotonic()
    with tracer.start_as_current_span("page-matching job", record_exception=False, set_status_on_exception=False) as span:
        status, result = supervisor.run(analysis_id, min(int(budget), limit_ms) / 1000, operation, args)
        attributes = {"http.response.status_code": status}
        span.set_attributes(attributes)
        job_duration.record(monotonic() - started, attributes)
        if status >= 500:
            span.set_status(StatusCode.ERROR)
            logger.error("Page matching job failed", extra={"lms.event": "page_matching_job_failed"})
    return jsonify(result), status


@app.get("/analyses/<uuid:analysis_id>")
def analysis_stage(analysis_id):
    return jsonify(supervisor.status(str(analysis_id)))


@app.post("/analyses/<uuid:analysis_id>/cancel")
def cancel_analysis(analysis_id):
    supervisor.cancel(str(analysis_id))
    return "", 204


@app.get("/pages/<document_id>/<int:page_number>")
def original_page(document_id, page_number):
    row = indexed_page(document_id, page_number)
    return send_file(ROOT / row["canonical_image_path"], mimetype="image/png", conditional=False)


@app.post("/preprocess/<method>/<document_id>/<int:page_number>")
def preprocess_image(method, document_id, page_number):
    if method not in FILTERS:
        abort(404)
    if request.mimetype != "image/png":
        abort(415)
    request.max_content_length = 25 * 1024 * 1024
    row = indexed_page(document_id, page_number)
    if not inference.acquire(blocking=False):
        abort(503)
    try:
        with Image.open(io.BytesIO(request.get_data())) as uploaded:
            if (uploaded.format != "PNG" or uploaded.mode != "RGBA"
                    or uploaded.size != (row["canonical_w"], row["canonical_h"])
                    or uploaded.width * uploaded.height > 6_000_000
                    or getattr(uploaded, "is_animated", False)):
                abort(422)
            aligned = cv2.cvtColor(np.asarray(uploaded), cv2.COLOR_RGBA2BGRA)
        reference = cv2.imread(str(ROOT / row["canonical_image_path"]), cv2.IMREAD_COLOR)
        if reference is None:
            abort(500)
        output = preprocess(aligned, reference, method)
        ok, png = cv2.imencode(".png", output)
        if not ok:
            abort(500)
        return png.tobytes(), {"Content-Type": "image/png", "Cache-Control": "no-store"}
    except EsdnetUnavailable:
        abort(503)
    except (Image.DecompressionBombError, UnidentifiedImageError, OSError, ValueError):
        abort(422)
    finally:
        inference.release()


@app.post("/preprocess-preview/<method>")
def preprocess_preview(method):
    if method not in FILTERS or method == "esdnet":
        abort(404)
    request.max_content_length = 40 * 1024 * 1024
    try:
        args = (method, request.files["suspect"].read(), request.files["reference"].read())
    except KeyError:
        abort(422)
    return supervise(preview_filter, args, 113_000)


def indexed_page(document_id, page_number):
    if not re.fullmatch("[0-9a-f]{64}", document_id) or not 0 < page_number < 2**31:
        abort(404)
    with connect() as db:
        row = db.execute("""
            SELECT canonical_image_path, canonical_w, canonical_h FROM page_matching_page
            WHERE document_id = %s AND page_number = %s
        """, (document_id, page_number)).fetchone()
    if row is None:
        abort(404)
    return row
