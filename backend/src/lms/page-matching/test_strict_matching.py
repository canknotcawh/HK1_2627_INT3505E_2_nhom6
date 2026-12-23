"""Stricter boundary, degeneration and cache tests for page matching and V6."""
import cv2
import numpy as np
import pytest

from index_pdf import tokens
from matching import Evidence, corroborates_sparse_page, distribution, select, verify
from preprocessing import FILTERS, preprocess
from v6_fingerprint_buffers import CameraBuffers, TemplateBuffers
from v6_page_cache import PageCache


# ---------------------------------------------------------------- Evidence thresholds

def _evidence(method="sift", **overrides):
    values = dict(
        method=method,
        inliers=24 if method == "sift" else 32,
        ratio=0.45,
        error=2.5,
        query_coverage=0.035,
        page_coverage=0.015,
        query_cells=4,
        page_cells=4,
    )
    values.update(overrides)
    return Evidence(**values)


@pytest.mark.parametrize("method", ["sift", "lightglue"])
def test_evidence_passes_at_exact_thresholds_and_fails_just_below(method):
    minimum = 24 if method == "sift" else 32
    exact = _evidence(method)
    assert exact.passes()
    assert not _evidence(method, inliers=minimum - 1).passes()
    assert not _evidence(method, ratio=0.449999).passes()
    assert not _evidence(method, error=2.500001).passes()
    assert not _evidence(method, query_coverage=0.034999).passes()
    assert not _evidence(method, page_coverage=0.014999).passes()
    assert not _evidence(method, query_cells=3, page_cells=8).passes()
    assert not _evidence(method, query_cells=8, page_cells=3).passes()


def test_evidence_passes_stricter_margin_scales_every_floor_and_ceiling():
    assert _evidence(inliers=48, ratio=0.9, error=1.25, query_coverage=0.07, page_coverage=0.03).passes(2.0)
    assert not _evidence(inliers=47, ratio=0.9, error=1.25, query_coverage=0.07, page_coverage=0.03).passes(2.0)
    assert not _evidence(inliers=48, ratio=0.899, error=1.25, query_coverage=0.07, page_coverage=0.03).passes(2.0)
    assert not _evidence(inliers=48, ratio=0.9, error=1.26, query_coverage=0.07, page_coverage=0.03).passes(2.0)
    assert not _evidence(inliers=48, ratio=0.9, error=1.25, query_coverage=0.069, page_coverage=0.03).passes(2.0)
    assert not _evidence(inliers=48, ratio=0.9, error=1.25, query_coverage=0.07, page_coverage=0.029).passes(2.0)


# ---------------------------------------------------------------- selection boundaries

def test_select_competitor_below_nominal_threshold_but_near_three_quarters_is_ambiguous():
    winner = Evidence("sift", 30, 0.8, 0.8, 0.20, 0.20, 8, 8)
    at_boundary = Evidence("sift", 23, 0.8, 0.8, 0.20, 0.20, 8, 8)
    below_boundary = Evidence("sift", 22, 0.8, 0.8, 0.20, 0.20, 8, 8)
    too_weak_for_strict_check = Evidence("sift", 10, 0.8, 0.8, 0.20, 0.20, 8, 8)

    assert select({1: winner, 2: at_boundary}) == ("ambiguous", None)
    assert select({1: winner, 2: below_boundary}) == ("matched", 1)
    assert select({1: winner, 2: too_weak_for_strict_check}) == ("matched", 1)


def test_select_different_method_competitor_passing_strict_check_is_ambiguous():
    winner = Evidence("sift", 100, 0.9, 0.5, 0.2, 0.2, 8, 8)
    deep = Evidence("lightglue", 26, 0.9, 0.5, 0.2, 0.2, 8, 8)

    assert select({1: winner, 2: deep}) == ("ambiguous", None)


# ---------------------------------------------------------------- sparse corroboration boundaries

def _sparse_sift(**overrides):
    values = dict(method="sift", inliers=90, ratio=0.8, error=1.25,
                  query_coverage=0.045, page_coverage=0.045, query_cells=2, page_cells=2,
                  projection=((0, 0), (1, 0), (1, 1), (0, 1)))
    values.update(overrides)
    return Evidence(**values)


def _sparse_deep(**overrides):
    values = dict(method="lightglue", inliers=55, ratio=0.6, error=2.0,
                  query_coverage=0.045, page_coverage=0.045, query_cells=2, page_cells=2,
                  projection=((0, 0), (1, 0), (1, 1), (0, 1)))
    values.update(overrides)
    return Evidence(**values)


def test_sparse_corroboration_exact_thresholds_and_projection_distance():
    assert corroborates_sparse_page(_sparse_sift(), _sparse_deep())
    assert not corroborates_sparse_page(_sparse_sift(inliers=89), _sparse_deep())
    assert not corroborates_sparse_page(_sparse_sift(ratio=0.799), _sparse_deep())
    assert not corroborates_sparse_page(_sparse_sift(error=1.251), _sparse_deep())
    assert not corroborates_sparse_page(_sparse_sift(query_coverage=0.044), _sparse_deep())
    assert not corroborates_sparse_page(_sparse_sift(query_cells=1), _sparse_deep())
    assert not corroborates_sparse_page(_sparse_sift(projection=()), _sparse_deep())
    assert not corroborates_sparse_page(_sparse_sift(), _sparse_deep(inliers=54))
    assert not corroborates_sparse_page(_sparse_sift(), _sparse_deep(ratio=0.599))
    assert not corroborates_sparse_page(_sparse_sift(), _sparse_deep(error=2.001))
    assert not corroborates_sparse_page(_sparse_sift(), _sparse_deep(page_coverage=0.044))
    assert corroborates_sparse_page(
        _sparse_sift(), _sparse_deep(projection=((0.05, 0), (1.05, 0), (1.05, 1), (0.05, 1)))
    )
    assert not corroborates_sparse_page(
        _sparse_sift(), _sparse_deep(projection=((0.081, 0), (1.081, 0), (1.081, 1), (0.081, 1)))
    )


# ---------------------------------------------------------------- geometric verification edges

def test_verify_rejects_degenerate_inputs_and_out_of_range_page_area():
    points = np.random.default_rng(5).uniform(50, 450, (40, 2)).astype(np.float32)
    matrix = np.float64([[1.5, 0.1, 30], [-0.05, 1.4, 20], [0.0001, 0.0002, 1]])
    target = cv2.perspectiveTransform(points[None], matrix)[0]
    assert verify(points[:3], target[:3], (500, 500), (500, 500), "sift") is None
    assert verify(points, target, (500, 500), (500, 500), "sift") is not None

    huge = points * 6
    assert verify(points, huge, (500, 500), (500, 500), "sift") is None
    tiny = points * 0.05
    assert verify(points, tiny, (500, 500), (500, 500), "sift") is None


def test_distribution_returns_exact_coverage_and_cell_count_for_corners_and_line():
    corners = np.float32([[0, 0], [100, 0], [100, 100], [0, 100]])
    coverage, cells = distribution(corners, (100, 100))
    assert coverage == pytest.approx(1.0)
    assert cells == 4

    line = np.float32([[0, 0], [50, 0], [100, 0]])
    coverage, cells = distribution(line, (100, 100))
    assert coverage == 0.0
    assert cells == 3


# ---------------------------------------------------------------- PageCache edges

def _page(root, name):
    folder = root / name
    folder.mkdir()
    for filename in ("reference.png", "texture.npy", "config.json"):
        (folder / filename).write_bytes(b"input")
    return folder


def test_page_cache_resolves_equivalent_paths(tmp_path):
    folder = _page(tmp_path, "a")
    calls: list[str] = []

    def load(target):
        calls.append(str(target))
        return np.ones(8, dtype=np.float32), {"page": target.name}

    cache = PageCache(64, max_pages=2)
    first = cache.get(folder, load)
    equivalent = tmp_path / "a" / ".." / "a"
    assert cache.get(equivalent, load) is first
    assert len(calls) == 1
    assert cache.hits == 1 and cache.bytes == 32


def test_page_cache_does_not_retain_oversized_replacement_and_keeps_other_entry(tmp_path):
    a, b = _page(tmp_path, "a"), _page(tmp_path, "b")
    cache = PageCache(40, max_pages=2)
    cache.get(a, lambda _: (np.ones(4, dtype=np.float32),))
    cache.get(b, lambda _: (np.ones(4, dtype=np.float32),))
    assert set(cache.entries) == {a, b} and cache.bytes == 32

    (a / "config.json").write_bytes(b"version-2")
    oversized_value = cache.get(a, lambda _: (np.ones(20, dtype=np.float32),))
    assert oversized_value[0].flags.writeable is False
    assert set(cache.entries) == {b}
    assert cache.bytes == 16


# ---------------------------------------------------------------- V6 buffers extremes

@pytest.mark.parametrize(("gain", "offset", "gamma"), [(0.0, 0.0, 2.0), (2.5, -40.0, 1.0)])
def test_camera_buffers_match_reference_at_extreme_model_and_single_pixel_mask(gain, offset, gamma):
    from benchmark_camera_local import camera

    rng = np.random.default_rng(17)
    shape = (37, 41)
    y, x = np.mgrid[:shape[0], :shape[1]].astype(np.float32)
    coords = (x + 0.35, y - 0.25)
    model = (0, 0, 0.5, cv2.INTER_CUBIC, gamma, np.float64(gain), np.float64(offset))
    blur = (0.2, 0.8, rng.random(shape, dtype=np.float32))
    light = rng.uniform(0.0, 1.5, (*shape, 2)).astype(np.float32)
    mask = np.zeros(shape, bool)
    mask[11, 19] = True
    buffers = CameraBuffers(shape, model, coords, blur, light, mask)
    for _ in range(2):
        image = rng.uniform(0, 255, shape).astype(np.float32)
        expected = camera(image, model, coords, blur, light)
        actual = buffers(image)
        np.testing.assert_array_equal(actual[mask], expected[mask])
        assert np.count_nonzero(actual[~mask]) == 0


@pytest.mark.parametrize("base_value", [0, 255])
def test_template_buffers_clip_into_uint8_range_for_extreme_base_and_amplitude(base_value):
    from benchmark_camera_template import luma
    from benchmark_spread_v6 import encode, watermark
    from spread_v6_test import chroma_preserving

    shape = (96, 128)
    base = np.full((*shape, 4), base_value, dtype=np.uint8)
    reference = luma(base)
    texture = np.ones(shape, dtype=np.float32)
    for array in (base, reference, texture):
        array.flags.writeable = False
    buffers = TemplateBuffers(base, reference, texture, amplitude=10_000.0)
    mark = watermark(shape, "extreme", "dct", "a", key=b"key")
    expected = luma(chroma_preserving(base, reference, encode(reference, mark, 10_000.0, texture, 0)))

    actual = buffers(mark)

    np.testing.assert_array_equal(actual, expected)
    assert actual.min() >= 0.0 and actual.max() <= 255.0
    assert actual.dtype == np.float32


# ---------------------------------------------------------------- preprocessing strict input validation

@pytest.mark.parametrize(
    ("aligned", "reference", "method", "message"),
    [
        (
            np.zeros((16, 16, 4), np.uint8),
            np.zeros((16, 16, 3), np.uint8),
            "unknown",
            "Invalid filter or canonical dimensions",
        ),
        (
            np.full((16, 16, 4), 255, np.uint8),
            np.zeros((16, 15, 3), np.uint8),
            "color",
            "Invalid filter or canonical dimensions",
        ),
        (
            np.dstack([np.full((16, 16, 3), 10, np.uint8), np.full((16, 16), 128, np.uint8)]),
            np.zeros((16, 16, 3), np.uint8),
            "color",
            "Expected binary alignment mask",
        ),
        (
            np.zeros((16, 16, 4), np.uint8),
            np.zeros((16, 16, 3), np.uint8),
            "color",
            "Empty alignment mask",
        ),
    ],
)
def test_preprocess_rejects_invalid_method_dimensions_alpha_and_empty_mask(aligned, reference, method, message):
    with pytest.raises(ValueError, match=message):
        preprocess(aligned, reference, method)


def test_preprocess_single_visible_pixel_is_a_valid_tiny_crop_for_all_filters():
    from unittest.mock import patch

    reference = np.full((32, 32, 3), 200, np.uint8)
    aligned = np.zeros((32, 32, 4), np.uint8)
    aligned[7, 9] = [100, 120, 140, 255]
    original = aligned.copy()

    with patch("preprocessing.esdnet_model", return_value=lambda tensor: (tensor,)):
        for method in FILTERS:
            result = preprocess(aligned, reference, method)
            assert result.shape == original.shape
            np.testing.assert_array_equal(result[:, :, 3], original[:, :, 3])
            assert not np.any(result[original[:, :, 3] == 0])
            np.testing.assert_array_equal(result[7, 9, :3], original[7, 9, :3])
    np.testing.assert_array_equal(aligned, original)


# ---------------------------------------------------------------- text tokenization

def test_tokens_normalizes_unicode_casefolds_and_splits_on_punctuation_and_underscore():
    assert tokens("  Đoạn_văn 123, ĐOẠN!  ") == ["đoạn", "văn", "123", "đoạn"]
    assert tokens("Café") == tokens("Cafe\u0301") == ["café"]
    assert tokens("Straße") == ["strasse"]
    assert tokens("---___") == []
