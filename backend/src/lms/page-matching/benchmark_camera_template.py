"""Spatial detector and image helpers for V6."""

import cv2
import numpy as np


METHODS = ("reference", "spatial", "dwt", "matched-filter")
FILTERS = ("notch", "color", "gamma", "contrast", "wiener", "median", "deblock")
BLOCK = 128
NULLS = 100


def read(path):
    image = cv2.imdecode(np.fromfile(path, dtype=np.uint8), cv2.IMREAD_UNCHANGED)
    if image is None or image.ndim != 3 or image.shape[2] not in (3, 4):
        raise ValueError(f"Expected RGB or RGBA image: {path}")
    return image


def write(path, image):
    cv2.imencode(".png", image)[1].tofile(path)


def luma(image):
    return np.ascontiguousarray(image[..., :3], dtype=np.float32) @ np.float32([.114, .587, .299])


def warp(values, dx, dy, sigma, kernel):
    if sigma:
        values = cv2.GaussianBlur(values, (0, 0), sigma)
    if dx or dy:
        values = cv2.warpAffine(values, np.float32([[1, 0, dx], [0, 1, dy]]),
                                (values.shape[1], values.shape[0]), flags=kernel | cv2.WARP_INVERSE_MAP,
                                borderMode=cv2.BORDER_REFLECT_101)
    return values


def apply_camera(values, model):
    dx, dy, sigma, kernel, gamma, gain, offset = model
    pixels = warp(values, dx, dy, sigma, kernel)
    return np.clip(offset + gain * 255 * np.power(np.clip(pixels / 255, 0, 1), gamma), 0, 255)


def fit_camera(canonical, suspect, mask):
    # Search content alignment on the downsampled coordinate list, without any watermark template.
    eligible = np.zeros(mask.shape, dtype=bool)
    eligible[3:-3:4, 3:-3:4] = True
    eligible &= mask
    y, x = np.nonzero(eligible)
    if len(y) < 64:
        raise ValueError("Too little coverage to fit camera model")
    sample = suspect[y, x]
    errors = np.abs(np.roll(canonical, 1, 0) - canonical) + np.abs(np.roll(canonical, 1, 1) - canonical)
    # Weight text/edges more for geometric identifiability, while retaining flat pixels for photometry.
    weights = np.where(errors[y, x] > 10, 4.0, 1.0)
    best, model = np.inf, None
    for sigma in (0, .45, .75, 1.1):
        base = cv2.GaussianBlur(canonical, (0, 0), sigma) if sigma else canonical
        mx, my = x.astype(np.float32)[None, :], y.astype(np.float32)[None, :]
        # OpenCV remap limits each output dimension to less than 32767.
        for kernel in (cv2.INTER_LINEAR, cv2.INTER_CUBIC):
            for dx in (0, -.5, .5, -1, 1):
                for dy in (0, -.5, .5, -1, 1):
                    values = np.concatenate([
                        cv2.remap(base, mx[:, i:i + 16000] + dx, my[:, i:i + 16000] + dy,
                                  kernel, borderMode=cv2.BORDER_REFLECT_101).ravel()
                        for i in range(0, len(x), 16000)])
                    for gamma in (1.0, .8, 1.2):
                        design = 255 * np.power(np.clip(values / 255, 0, 1), gamma)
                        center = np.average(design, weights=weights)
                        deviation = design - center
                        gain = np.clip(np.sum(weights * deviation * sample) /
                                       max(np.sum(weights * deviation**2), 1e-9), .4, 2)
                        offset = np.clip(np.average(sample, weights=weights) - gain * center, -128, 128)
                        delta = np.abs(sample - np.clip(gain * design + offset, 0, 255))
                        loss = np.average(np.where(delta < 12, delta**2, 24 * delta - 144), weights=weights)
                        if loss < best:
                            best, model = loss, (dx, dy, sigma, kernel, gamma, gain, offset)
    return model


def blocks(plane):
    h, w = (n // BLOCK for n in plane.shape)
    return plane[:h * BLOCK, :w * BLOCK].reshape(h, BLOCK, w, BLOCK).transpose(0, 2, 1, 3)


class Detector:
    def __init__(self, signal, visible):
        count = visible.sum(axis=(-2, -1))
        energy = np.sum(signal * signal, axis=(-2, -1))
        weight = np.where(count >= 48, count / np.maximum(energy / np.maximum(count, 1), 4), 0)
        self.signal = signal
        self.visible = visible
        self.weight = weight
        self.energy = float(np.sum(energy * weight))

    def terms(self, expected):
        expected = np.where(self.visible, expected, 0)
        dot = np.sum(self.signal * expected, axis=(-2, -1))
        norm = np.sum(expected * expected, axis=(-2, -1))
        return float(np.sum(self.weight * dot)), float(np.sum(self.weight * norm)), self.energy


def score(terms, matched=False):
    dot, expected, actual = np.sum(terms, axis=0)
    scale = np.sqrt(expected if matched else expected * actual)
    return float(dot / scale) if scale > 0 else None


def report(sessions, values, truth):
    observed = dict(zip(sessions, values[:-NULLS], strict=True))
    null = np.array(values[-NULLS:], dtype=float)
    mean, deviation = np.mean(null), np.std(null, ddof=1)
    ranked = sorted(((name, value) for name, value in observed.items() if value is not None and np.isfinite(value)),
                    key=lambda item: item[1], reverse=True)
    z = {name: float((value - mean) / deviation) for name, value in ranked} if deviation > 0 else {}
    winner = ranked[0][0] if ranked else None
    wrong = next((name for name, _ in ranked if name != truth), None) if truth else None
    return dict(scores={name: value if value is not None and np.isfinite(value) else None
                        for name, value in observed.items()}, z=z, top1=winner, truth=truth,
                trueScore=observed.get(truth) if truth in z else None, wrongSession=wrong,
                wrongScore=observed.get(wrong) if wrong in z else None,
                nullSamples=int(np.isfinite(null).sum()),
                trueZMargin=z[truth] - z[wrong] if truth in z and wrong in z else None,
                topZMargin=z[ranked[0][0]] - z[ranked[1][0]] if len(z) >= 2 else None)
