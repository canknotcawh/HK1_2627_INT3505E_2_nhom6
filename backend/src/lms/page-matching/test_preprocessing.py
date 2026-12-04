import unittest
from unittest.mock import patch

import cv2
import numpy as np

from preprocessing import FILTERS, adaptive_median, adaptive_notch, controlled_deblock, preprocess, reference_luminance, wiener


class PreprocessingTest(unittest.TestCase):
    def test_notch_reduces_periodic_stripe(self):
        stripe = np.float32(160 + 25 * np.cos(np.arange(128) * 2 * np.pi * 13 / 128))
        source = np.repeat(stripe[None, :], 128, axis=0)
        self.assertLess(np.std(adaptive_notch(source)), np.std(source) * 0.4)

    def test_gamma_and_linear_correction_use_reference(self):
        reference = np.tile(np.linspace(45, 235, 128, dtype=np.float32), (16, 1))
        mask = np.ones(reference.shape, bool)
        for method, source in [
            ("gamma", 255 * (reference / 255) ** 1.5),
            ("contrast", reference * 0.7 + 20),
        ]:
            result = reference_luminance(source, reference, mask, method)
            self.assertLess(np.mean(np.abs(result - reference)), 1)

    def test_median_removes_impulses_and_deblock_limits_correction(self):
        flat = np.full((48, 48), 120, np.float32)
        impulses = flat.copy()
        impulses[12, 12] = 255
        impulses[22, 22] = 0
        np.testing.assert_array_equal(adaptive_median(impulses), flat)
        neighbor = flat.copy()
        neighbor[:, 24:] = 128
        output = controlled_deblock(neighbor)
        self.assertLess(output[23, 24] - output[23, 23], 8)
        self.assertLessEqual(np.abs(output - neighbor).max(), 6)

    def test_wiener_improves_mild_gaussian_blur(self):
        original = np.full((64, 64), 225, np.float32)
        original[16:48, 30:34] = 50
        blurred = cv2.GaussianBlur(original, (7, 7), 1)
        self.assertLess(np.mean((wiener(blurred) - original) ** 2), np.mean((blurred - original) ** 2))

    def test_all_branches_keep_canonical_dimensions_and_exact_mask(self):
        reference = np.full((96, 96, 3), 225, np.uint8)
        aligned = np.zeros((96, 96, 4), np.uint8)
        aligned[8:80, 12:84] = [125, 134, 155, 255]
        aligned[20, 20] = 0
        original = aligned.copy()
        with patch("preprocessing.esdnet_model", return_value=lambda tensor: (tensor,)):
            results = {method: preprocess(aligned, reference, method) for method in FILTERS}

        for result in results.values():
            self.assertEqual(original.shape, result.shape)
            np.testing.assert_array_equal(original[:, :, 3], result[:, :, 3])
            self.assertFalse(np.any(result[original[:, :, 3] == 0]))
        np.testing.assert_array_equal(aligned, original)
        self.assertFalse(np.array_equal(results["color"], original))
        self.assertFalse(np.array_equal(results["gamma"], results["color"]))
        np.testing.assert_array_equal(results["esdnet"], original)
