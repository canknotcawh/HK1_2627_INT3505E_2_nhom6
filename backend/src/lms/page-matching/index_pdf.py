import argparse
import hashlib
import json
import os
import re
import shutil
import unicodedata
import uuid
from pathlib import Path

import cv2
import numpy as np
import psycopg
import pymupdf
from psycopg.rows import dict_row

ROOT = Path(os.getenv("PAGE_MATCHING_DATA", "/data"))
cv2.setNumThreads(2)


def connect():
    return psycopg.connect(row_factory=dict_row, connect_timeout=5)


def tokens(text):
    normalized = unicodedata.normalize("NFC", text).casefold()
    return re.findall(r"[^\W_]+", normalized)


def sift(gray):
    points, descriptors = cv2.SIFT_create(nfeatures=3000).detectAndCompute(gray, None)
    coordinates = np.asarray([point.pt for point in points], dtype=np.float32).reshape(-1, 2)
    if descriptors is None:
        descriptors = np.empty((0, 128), dtype=np.float32)
    return coordinates, descriptors


def index_pdf(pdf_path, name):
    with pdf_path.open("rb") as source:
        document_id = hashlib.file_digest(source, "sha256").hexdigest()

    with connect() as db:
        db.execute("SELECT pg_advisory_xact_lock(%s)", (int(document_id[:15], 16),))
        if db.execute("SELECT 1 FROM page_matching_document WHERE document_id = %s",
                      (document_id,)).fetchone():
            return document_id

        # Each attempt has its own directory, so an interrupted attempt cannot overwrite published files.
        artifact_dir = ROOT / document_id / uuid.uuid4().hex
        artifact_dir.mkdir(parents=True)
        try:
            db.execute("INSERT INTO page_matching_document VALUES (%s, %s)", (document_id, name))
            with pymupdf.open(pdf_path) as pdf:
                if not pdf.is_pdf or pdf.needs_pass or not pdf.page_count:
                    raise ValueError("PDF must contain readable pages")
                for number, page in enumerate(pdf, 1):
                    index_page(db, page, document_id, number, artifact_dir)
        except Exception:
            shutil.rmtree(artifact_dir)
            raise

    return document_id


def index_page(db, page, document_id, number, directory):
    pixmap = page.get_pixmap(dpi=144, colorspace=pymupdf.csRGB, alpha=False, annots=False)
    png = directory / f"{number}.png"
    features = directory / f"{number}.npz"
    pixmap.save(png)
    rgb = np.frombuffer(pixmap.samples, dtype=np.uint8).reshape(pixmap.height, pixmap.width, 3)
    coordinates, descriptors = sift(cv2.cvtColor(rgb, cv2.COLOR_RGB2GRAY))
    np.savez_compressed(features, coordinates=coordinates, descriptors=descriptors)
    metadata = dict(
        document_id=document_id, page_number=number, canonical_w=pixmap.width,
        canonical_h=pixmap.height, block_size=128,
        canonical_image_path=png.relative_to(ROOT).as_posix(),
        page_text=page.get_text(sort=True).replace("\x00", ""),
        sift_feature_path=features.relative_to(ROOT).as_posix(),
    )
    png.with_suffix(".json").write_text(json.dumps(metadata, ensure_ascii=False, indent=2), encoding="utf-8")
    db.execute("""
        INSERT INTO page_matching_page (
            document_id, page_number, canonical_w, canonical_h, block_size,
            canonical_image_path, page_text, sift_feature_path, search_vector
        ) VALUES (
            %(document_id)s, %(page_number)s, %(canonical_w)s, %(canonical_h)s, %(block_size)s,
            %(canonical_image_path)s, %(page_text)s, %(sift_feature_path)s,
            to_tsvector('simple', %(search_text)s)
        )
    """, {**metadata, "search_text": " ".join(tokens(metadata["page_text"]))})


if __name__ == "__main__":
    parser = argparse.ArgumentParser()
    parser.add_argument("pdf", type=Path)
    parser.add_argument("--name")
    args = parser.parse_args()
    print(index_pdf(args.pdf, args.name or args.pdf.stem))
