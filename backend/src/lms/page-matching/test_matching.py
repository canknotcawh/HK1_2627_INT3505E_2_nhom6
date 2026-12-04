import unittest
import base64
from dataclasses import replace
from pathlib import Path
from tempfile import TemporaryDirectory
from unittest.mock import Mock, patch

import cv2
import numpy as np
from PIL import Image

from alignment import align, resize_transform
from matching import Evidence, canonical_features, corroborates_sparse_page, identify, select, verify


class GeometricVerificationTest(unittest.TestCase):
    def test_alignment_restores_crop_and_masks_missing_or_transparent_pixels(self):
        canvas = (384, 384)
        source = np.full((256, 256, 4), 255, dtype=np.uint8)
        source[:, :, :3] = [60, 120, 180]
        source[10, 10, 3] = 0
        db = Mock()
        db.execute.return_value.fetchall.return_value = []
        row = dict(document_id="test", page_number=1, canonical_w=384, canonical_h=384, block_size=128)
        translation = np.float64([[1, 0, 128], [0, 1, 128], [0, 0, 1]])
        matching_size = (128, 128)
        matching_to_canonical = translation @ np.linalg.inv(resize_transform((256, 256), matching_size))
        result = align(db, Image.fromarray(source), matching_size, row, matching_to_canonical)

        def decode(name):
            png = np.frombuffer(base64.b64decode(result[name]), dtype=np.uint8)
            return cv2.imdecode(png, cv2.IMREAD_UNCHANGED)

        mask = decode("validMaskPng")
        aligned = decode("alignedImagePng")
        self.assertEqual(canvas, mask.shape)
        self.assertEqual(256 * 256 - 1, cv2.countNonZero(mask))
        self.assertEqual(0, mask[138, 138])
        np.testing.assert_array_equal(aligned[:, :, 3], mask)
        np.testing.assert_array_equal(aligned[150, 150], [180, 120, 60, 255])
        np.testing.assert_allclose(result["sourceToCanonical"], translation)
        self.assertEqual(dict(x=128, y=128, width=256, height=256), result["visibleBounds"])
        self.assertEqual([(2, 3), (3, 2), (3, 3)],
                         [(c["row"], c["column"]) for c in result["dwtGrid"]["validCells"]])

    def test_actual_preview_raster_drives_original_dwt_grid(self):
        db = Mock()
        db.execute.return_value.fetchall.return_value = [{"width": 256, "height": 256}]
        row = dict(document_id="test", page_number=1, canonical_w=384, canonical_h=384, block_size=128)
        result = align(db, Image.new("RGB", (384, 384)), (384, 384), row, np.eye(3))
        grid = result["dwtGrid"]
        self.assertEqual(("preview", 256, 256), (grid["space"], grid["width"], grid["height"]))
        self.assertEqual(4, len(grid["validCells"]))
        np.testing.assert_allclose(grid["sourceToGrid"], resize_transform((384, 384), (256, 256)))

    def test_empty_index_does_not_run_ocr(self):
        db = Mock()
        db.execute.return_value = []
        models = Mock()
        self.assertEqual({"status": "empty_index"}, identify(db, Image.new("RGB", (32, 32)), models))
        models.read_text.assert_not_called()

    def test_perspective_with_outliers(self):
        rng = np.random.default_rng(42)
        source = rng.uniform(50, 750, (75, 2)).astype(np.float32)
        matrix = np.float64([[0.8, 0.05, 100], [-0.05, 0.9, 80], [0.0001, 0.0002, 1]])
        target = cv2.perspectiveTransform(source[None], matrix)[0]
        target[:15] = rng.uniform(0, 800, (15, 2))
        result = verify(source, target, (800, 800), (800, 800), "sift")
        self.assertIsNotNone(result)
        self.assertTrue(result.passes())

    def test_clustered_repeated_features_do_not_verify(self):
        source = np.random.default_rng(42).uniform(0, 30, (75, 2)).astype(np.float32)
        result = verify(source, source + 100, (800, 800), (800, 800), "lightglue")
        self.assertIsNotNone(result)
        self.assertFalse(result.passes())

    def test_sparse_page_needs_two_strong_agreeing_projections(self):
        corners = ((0, 0), (1, 0), (1, 1), (0, 1))
        sift = Evidence("sift", 142, 0.93, 0.42, 0.058, 0.055, 2, 2, corners)
        deep = Evidence("lightglue", 77, 0.69, 1.44, 0.058, 0.055, 2, 2, corners)
        self.assertFalse(sift.passes())
        self.assertTrue(corroborates_sparse_page(sift, deep))
        self.assertFalse(corroborates_sparse_page(sift, None))
        self.assertFalse(corroborates_sparse_page(sift, replace(deep, query_coverage=0.01)))
        self.assertFalse(corroborates_sparse_page(sift, replace(deep, projection=(
            (0.2, 0), (1.2, 0), (1.2, 1), (0.2, 1),
        ))))

    def test_weak_hits_and_competitors_are_not_selected(self):
        strong = Evidence("sift", 40, 0.8, 0.8, 0.20, 0.20, 8, 8)
        close = Evidence("sift", 33, 0.44, 0.8, 0.20, 0.20, 8, 8)
        self.assertEqual(("no_match", None), select({2: close}))
        self.assertEqual(("matched", 1), select({1: strong}))
        self.assertEqual(("ambiguous", None), select({1: strong, 2: close}))
        self.assertEqual(("ambiguous", None), select({1: strong, 2: strong}))

    def test_empty_ocr_and_insufficient_sift_use_lightglue(self):
        db = Mock()
        db.execute.return_value = [dict(document_id="test", page_number=6, display_name="PDF",
                                        canonical_w=800, canonical_h=800, sift_feature_path="6.npz")]
        points = np.random.default_rng(42).uniform(50, 750, (75, 2)).astype(np.float32)
        models = Mock()
        models.read_text.return_value = []
        models.deep_pairs.return_value = points, points + 20
        with patch("matching.visual_candidates", return_value=[("test", 6)]), \
                patch("matching.sift_pairs", return_value=(points[:4], points[:4])):
            result = identify(db, Image.new("RGB", (800, 800)), models)
        self.assertEqual("matched", result["status"])
        self.assertEqual(6, result["pageNumber"])
        self.assertEqual("lightglue", result["method"])
        models.deep_pairs.assert_called_once()

    def test_empty_retrieval_does_not_fall_back_to_the_whole_library(self):
        db = Mock()
        db.execute.return_value = [dict(document_id="test", page_number=6)]
        models = Mock()
        models.read_text.return_value = []
        with patch("matching.visual_candidates", return_value=[]):
            result = identify(db, Image.new("RGB", (32, 32)), models)
        self.assertEqual({"status": "no_match"}, result)
        models.deep_pairs.assert_not_called()

    def test_manual_checks_only_selected_page_and_skips_retrieval(self):
        db = Mock()
        db.execute.return_value = [dict(document_id="test", page_number=6, display_name="PDF",
                                        canonical_w=100, canonical_h=100, sift_feature_path="6.npz")]
        models = Mock()
        points = np.random.default_rng(10).uniform(5, 90, (40, 2)).astype(np.float32)
        with patch("matching.visual_candidates") as visual, \
                patch("matching.sift_pairs", return_value=(points, points)) as match:
            result = identify(db, Image.new("RGB", (100, 100)), models, selection=("test", 6))
        self.assertEqual("matched", result["status"])
        self.assertEqual(("test", 6), db.execute.call_args.args[1])
        match.assert_called_once()
        visual.assert_not_called()
        models.read_text.assert_not_called()

    def test_canonical_cache_reuses_features_and_invalidates_on_version_change(self):
        with TemporaryDirectory() as folder:
            path = Path(folder) / "page.npz"
            features = np.ones((1, 128), dtype=np.float32)
            points = np.zeros((1, 2), dtype=np.float32)
            np.savez(path, coordinates=points, descriptors=features)
            first = canonical_features(path, 1, (100, 100), "extractor-1")
            self.assertIs(first, canonical_features(path, 1, (100, 100), "extractor-1"))
            np.savez(path, coordinates=points, descriptors=features * 2)
            newer = canonical_features(path, 2, (100, 100), "extractor-1")
            np.testing.assert_array_equal(newer[1], features * 2)
            self.assertIsNot(newer, canonical_features(path, 2, (100, 100), "extractor-2"))
