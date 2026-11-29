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
@app.post("/align-preview")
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
            alignment_source = source if request.path != "/identify" else None
            image = source.convert("RGB")
            image.thumbnail((1920, 1920), Image.Resampling.LANCZOS)
    except (Image.DecompressionBombError, UnidentifiedImageError, OSError, ValueError):
        abort(422)

    if not inference.acquire(blocking=False):
        abort(503)
    try:
        with connect() as db:
            if request.path == "/align-preview":
                return jsonify(identify(db, image, models, alignment_source=alignment_source, preview=True))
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


@app.post("/preprocess-preview/<method>")
def preprocess_preview(method):
    if method not in FILTERS or method == "esdnet":
        abort(404)
    request.max_content_length = 40 * 1024 * 1024
    if not inference.acquire(blocking=False):
        abort(503)
    try:
        suspect = read_preview_raster("suspect")
        reference = read_preview_raster("reference")
        if suspect.shape != reference.shape or not np.array_equal(suspect[:, :, 3], reference[:, :, 3]):
            abort(422)
        mask = suspect[:, :, 3]
        x, y, w, h = cv2.boundingRect(mask)
        if not w or not h:
            abort(422)
        if method in ("notch", "wiener") and not np.all(mask[y:y+h, x:x+w] == 255):
            return jsonify({"usable": False})
        baseline = reference[:, :, :3].copy()
        from alignment import encode_png
        return jsonify({
            "usable": True,
            "suspectPng": encode_png(preprocess(suspect, baseline, method)),
            "referencePng": encode_png(preprocess(reference, baseline, method, guide=suspect)),
        })
    except (Image.DecompressionBombError, UnidentifiedImageError, OSError, ValueError, KeyError):
        abort(422)
    finally:
        inference.release()


def read_preview_raster(field):
    with Image.open(request.files[field].stream) as raster:
        if (raster.format != "PNG" or raster.mode != "RGBA" or raster.width * raster.height > 6_000_000
                or getattr(raster, "is_animated", False)):
            raise ValueError("Invalid preview raster")
        return cv2.cvtColor(np.asarray(raster), cv2.COLOR_RGBA2BGRA)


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
