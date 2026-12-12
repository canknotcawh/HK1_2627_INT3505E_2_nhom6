import os
from concurrent.futures import ThreadPoolExecutor
from pathlib import Path
from tempfile import TemporaryDirectory
import unittest
from unittest.mock import patch
from uuid import uuid4

import psycopg
import pymupdf

import index_pdf


@unittest.skipUnless(os.getenv("PREVIEW_INDEX_TEST_DB"), "requires a disposable PostgreSQL schema")
class IndexRecoveryTest(unittest.TestCase):
    def test_resume_repair_and_concurrent_indexers(self):
        schema = "preview_index_test_" + uuid4().hex
        with psycopg.connect(autocommit=True) as admin, TemporaryDirectory() as tmp:
            admin.execute("CREATE SCHEMA " + schema)
            try:
                with patch.dict(os.environ, PGOPTIONS="-c search_path=" + schema), patch.object(index_pdf, "ROOT", Path(tmp)):
                    self.exercise(Path(tmp))
            finally:
                admin.execute("DROP SCHEMA " + schema + " CASCADE")

    def exercise(self, folder):
        with index_pdf.connect() as db:
            db.execute("CREATE TABLE page_matching_document(document_id text PRIMARY KEY, display_name text)")
            db.execute("""CREATE TABLE page_matching_page(document_id text,page_number int,canonical_w int,
                canonical_h int,block_size int,canonical_image_path text,page_text text,sift_feature_path text,
                search_vector tsvector,renderer text,png_sha256 text,sift_sha256 text,PRIMARY KEY(document_id,page_number))""")
        pdf = folder / "fixture.pdf"
        with pymupdf.open() as doc:
            for number in range(3):
                doc.new_page(width=128,height=160).insert_text((10,25), str(number))
            doc.save(pdf)
        original = index_pdf.index_page

        def interrupt(db, page, version, number, dest):
            if number == 2:
                raise RuntimeError("simulated interruption")
            original(db, page, version, number, dest)

        with patch.object(index_pdf, "index_page", side_effect=interrupt), self.assertRaises(RuntimeError):
            index_pdf.index_pdf(pdf, "fixture")
        with patch.object(index_pdf, "index_page", wraps=original) as renderer:
            with ThreadPoolExecutor(2) as pool:
                versions = list(pool.map(lambda _: index_pdf.index_pdf(pdf, "fixture"), range(2)))
            self.assertEqual(versions[0], versions[1])
            self.assertEqual(renderer.call_count, 2)
            index_pdf.index_pdf(pdf, "fixture")
            self.assertEqual(renderer.call_count, 2)
            with index_pdf.connect() as db:
                row = db.execute("SELECT sift_feature_path FROM page_matching_page WHERE page_number=2").fetchone()
            (folder / row["sift_feature_path"]).write_bytes(b"bad feature data")
            index_pdf.index_pdf(pdf, "fixture")
            self.assertEqual(renderer.call_count, 3)
