import hmac
import io
import os
import re
from threading import Lock

import cv2
import numpy as np
from flask import Flask, abort, jsonify, request, send_file
from PIL import Image, ImageOps, UnidentifiedImageError

from index_pdf import ROOT, connect
from matching import Models, identify
from preprocessing import FILTERS, EsdnetUnavailable, preprocess

app = Flask(__name__)
app.config["MAX_CONTENT_LENGTH"] = 10 * 1024 * 1024
Image.MAX_IMAGE_PIXELS = 25_000_000
secret = os.environ["PAGE_MATCHING_TOKEN"]
if not secret:
    raise RuntimeError("PAGE_MATCHING_TOKEN must be configured")

models = Models()
inference = Lock()


@app.before_request
def require_internal_token():
    supplied = request.headers.get("X-Page-Matching-Token", "")
    if not hmac.compare_digest(supplied.encode(), secret.encode()):
        abort(403)


@app.post("/identify")
@app.post("/align")
def identify_image():
    media_types = {"image/jpeg": "JPEG", "image/png": "PNG"}
    if request.mimetype not in media_types:
        abort(415)
    try:
        with Image.open(io.BytesIO(request.get_data())) as uploaded:
            if (uploaded.format != media_types[request.mimetype]
                    or uploaded.width * uploaded.height > Image.MAX_IMAGE_PIXELS
                    or min(uploaded.size) < 32
                    or getattr(uploaded, "is_animated", False)):
                abort(422)
            source = ImageOps.exif_transpose(uploaded)
            alignment_source = source if request.path == "/align" else None
            image = source.convert("RGB")
            image.thumbnail((1920, 1920), Image.Resampling.LANCZOS)
    except (Image.DecompressionBombError, UnidentifiedImageError, OSError, ValueError):
        abort(422)

    if not inference.acquire(blocking=False):
        abort(503)
    try:
        with connect() as db:
            return jsonify(identify(db, image, models, alignment_source=alignment_source))
    except TimeoutError:
        abort(504)
    finally:
        inference.release()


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
