import unittest
from dataclasses import replace
from unittest.mock import Mock, patch

import cv2
import numpy as np
from PIL import Image

from matching import Evidence, corroborates_sparse_page, identify, select, verify


class GeometricVerificationTest(unittest.TestCase):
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
