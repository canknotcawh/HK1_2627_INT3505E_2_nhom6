from types import SimpleNamespace

import cv2
import numpy as np
import pytest

from benchmark_camera_local import camera
from benchmark_camera_template import luma
from benchmark_spread_v6 import encode, watermark
from spread_v6_test import chroma_preserving, fingerprint
from v6_fingerprint_buffers import CameraBuffers, TemplateBuffers

cv2.setNumThreads(1)


@pytest.mark.parametrize('shape', [(128, 160), (133, 177)])
@pytest.mark.parametrize('low,gamma', [(0, .8), (.3, 1.), (.7, 1.2)])
def test_camera_buffers_are_bit_exact_and_reusable(shape, low, gamma):
    rng = np.random.default_rng(42)
    y, x = np.mgrid[:shape[0], :shape[1]].astype(np.float32)
    coords = (x + .2, y - .4)
    model = (0, 0, .4, cv2.INTER_CUBIC, gamma, np.float64(.93), np.float64(4.1))
    blur = (low, low + .6, rng.random(shape, dtype=np.float32))
    light = rng.uniform(.8, 1.2, (*shape, 2)).astype(np.float32)
    buffers = CameraBuffers(shape, model, coords, blur, light)
    for _ in range(3):
        image = rng.uniform(0, 255, shape).astype(np.float32)
        expected = camera(image, model, coords, blur, light)
        np.testing.assert_array_equal(buffers(image), expected)


def test_camera_crop_keeps_every_visible_pixel_bit_exact():
    rng = np.random.default_rng(11)
    shape = (277, 311)
    y, x = np.mgrid[:shape[0], :shape[1]].astype(np.float32)
    coords = x + .45, y - .3
    model = (0, 0, .5, cv2.INTER_CUBIC, 1.2, np.float64(.91), np.float64(3.9))
    blur = (.2, .9, rng.random(shape, dtype=np.float32))
    light = rng.uniform(.8, 1.2, (*shape, 2)).astype(np.float32)
    mask = np.zeros(shape, bool); mask[33:191, 51:287] = True
    buffers = CameraBuffers(shape, model, coords, blur, light, mask)
    for _ in range(3):
        image = rng.uniform(0, 255, shape).astype(np.float32)
        expected = camera(image, model, coords, blur, light)
        actual = buffers(image)
        np.testing.assert_array_equal(actual[mask], expected[mask])
        assert np.count_nonzero(actual[~mask]) == 0


@pytest.mark.parametrize('shape', [(128, 160), (133, 177)])
@pytest.mark.parametrize('amplitude', [0., 3.141592, 128.])
def test_template_buffers_preserve_rounding_clipping_and_luminance(shape, amplitude):
    rng = np.random.default_rng(7)
    base = rng.integers(0, 256, (*shape, 4), dtype=np.uint8)
    reference = luma(base)
    texture = rng.uniform(.2, 2., shape).astype(np.float32)
    for array in (base, reference, texture):
        array.flags.writeable = False
    buffers = TemplateBuffers(base, reference, texture, amplitude)
    for session in ['a', 'b', 'a']:
        mark = watermark(shape, 'test-page', 'dct', session, key=b'test')
        expected = luma(chroma_preserving(base, reference, encode(reference, mark, amplitude, texture, 0)))
        np.testing.assert_array_equal(buffers(mark), expected)


@pytest.mark.parametrize('kind', ['issued', 'unmarked', 'partial', 'insufficient'])
def test_fingerprint_preserves_all_scores_and_decisions(tmp_path, monkeypatch, kind):
    import spread_v6_test as module
    rng = np.random.default_rng(73)
    base = rng.integers(5, 251, (512, 512, 3), dtype=np.uint8)
    reference = luma(base)
    texture = np.ones(reference.shape, np.float32)
    key = b'test-key'
    meta = dict(context='equivalence', amplitude=3.7, sessions=['a', 'b', 'c'])
    mark = watermark(reference.shape, meta['context'], 'dct', 'a', key=key)
    pixels = base if kind == 'unmarked' else chroma_preserving(base, reference, encode(reference, mark, meta['amplitude'], texture, 0))
    alpha = np.full(reference.shape, 255, np.uint8)
    if kind == 'partial': alpha[:160] = 0
    if kind == 'insufficient': alpha[:] = 0
    aligned = np.dstack([pixels, alpha])
    for array in (base, reference, texture, aligned): array.flags.writeable = False
    raw = []
    report = module.report
    def capture(sessions, values, truth):
        raw.append(values.copy())
        return report(sessions, values, truth)
    monkeypatch.setattr(module, 'report', capture)
    args = SimpleNamespace(registry=tmp_path)
    monkeypatch.setenv('APP_V6_FINGERPRINT_OPTIMIZED', 'false')
    old = fingerprint(args, '1', meta, base, aligned, key, 'a', reference=reference, texture=texture)
    monkeypatch.setenv('APP_V6_FINGERPRINT_OPTIMIZED', 'true')
    new = fingerprint(args, '1', meta, base, aligned, key, 'a', reference=reference, texture=texture)
    old.pop('durationMs', None); new.pop('durationMs', None)
    assert old == new
    if raw:
        assert len(raw) == 2 and len(raw[0]) == 103
        assert raw[0] == raw[1]
