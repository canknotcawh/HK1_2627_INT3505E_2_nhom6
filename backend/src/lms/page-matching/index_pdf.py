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


RENDERER = "pymupdf-144-sift3000-v1"


def digest(path):
    with path.open("rb") as stream:
        return hashlib.file_digest(stream, "sha256").hexdigest()


def index_pdf(pdf_path, name, expected=None):
    document_id = digest(pdf_path)
    if expected and document_id != expected:
        raise ValueError("PDF SHA-256 differs from the active preview")
    rebuilt = 0
    with pymupdf.open(pdf_path) as pdf, connect() as db:
        if not pdf.is_pdf or pdf.needs_pass or not pdf.page_count:
            raise ValueError("PDF must contain readable pages")
        db.execute("INSERT INTO page_matching_document VALUES (%s, %s) ON CONFLICT DO NOTHING",
                   (document_id, name))
        db.commit()
        for number, page in enumerate(pdf, 1):
            with db.transaction():
                db.execute("SELECT pg_advisory_xact_lock(hashtextextended(%s, %s))", (document_id, number))
                row = db.execute("""SELECT canonical_image_path, sift_feature_path, renderer,
                                    png_sha256, sift_sha256 FROM page_matching_page
                                    WHERE document_id=%s AND page_number=%s""", (document_id, number)).fetchone()
                if row and row["renderer"] == RENDERER:
                    png, sift_file = ROOT / row["canonical_image_path"], ROOT / row["sift_feature_path"]
                    if (png.is_file() and sift_file.is_file() and digest(png) == row["png_sha256"]
                            and digest(sift_file) == row["sift_sha256"]):
                        continue
                # A unique generation is invisible to readers until this page transaction commits.
                directory = ROOT / document_id / uuid.uuid4().hex
                directory.mkdir(parents=True)
                try:
                    index_page(db, page, document_id, number, directory)
                except Exception:
                    shutil.rmtree(directory)
                    raise
                rebuilt += 1
        print(f"pages={pdf.page_count} rebuilt={rebuilt}", flush=True)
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
            canonical_image_path, page_text, sift_feature_path, search_vector, renderer, png_sha256, sift_sha256
        ) VALUES (
            %(document_id)s, %(page_number)s, %(canonical_w)s, %(canonical_h)s, %(block_size)s,
            %(canonical_image_path)s, %(page_text)s, %(sift_feature_path)s,
            to_tsvector('simple', %(search_text)s), %(renderer)s, %(png_sha)s, %(sift_sha)s
        )
        ON CONFLICT (document_id,page_number) DO UPDATE SET
            (canonical_w,canonical_h,block_size,canonical_image_path,page_text,sift_feature_path,
             search_vector,renderer,png_sha256,sift_sha256) =
            (EXCLUDED.canonical_w,EXCLUDED.canonical_h,EXCLUDED.block_size,EXCLUDED.canonical_image_path,
             EXCLUDED.page_text,EXCLUDED.sift_feature_path,EXCLUDED.search_vector,EXCLUDED.renderer,
             EXCLUDED.png_sha256,EXCLUDED.sift_sha256)
    """, {**metadata, "search_text": " ".join(tokens(metadata["page_text"])), "renderer": RENDERER,
          "png_sha": digest(png), "sift_sha": digest(features)})


if __name__ == "__main__":
    parser = argparse.ArgumentParser()
    parser.add_argument("pdf", type=Path)
    parser.add_argument("--name")
    parser.add_argument("--expected-sha256")
    args = parser.parse_args()
    print(index_pdf(args.pdf, args.name or args.pdf.stem, args.expected_sha256))
