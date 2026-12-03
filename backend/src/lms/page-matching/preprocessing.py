from functools import lru_cache
from pathlib import Path

import cv2
import numpy as np


FILTERS = ("notch", "color", "gamma", "contrast", "wiener", "median", "deblock", "esdnet")


class EsdnetUnavailable(Exception):
    pass


@lru_cache(maxsize=1)
def esdnet_model():
    import torch

    path = Path("/models/esdnet.pt")
    if not path.is_file():
        raise EsdnetUnavailable
    return torch.jit.load(str(path), map_location="cpu").eval()


def esdnet(values, mask):
    import torch

    model = esdnet_model()
    h, w = mask.shape
    if h * w > 2_500_000:
        raise ValueError("ESDNet region exceeds pixel limit")
    bgr = np.dstack([fill_missing(values[:, :, channel], mask) for channel in range(3)])
    rgb = cv2.cvtColor(bgr, cv2.COLOR_BGR2RGB)
    padded = cv2.copyMakeBorder(rgb, 0, -h % 32, 0, -w % 32, cv2.BORDER_REFLECT_101)
    tensor = torch.from_numpy(padded).permute(2, 0, 1).unsqueeze(0).float() / 255
    with torch.inference_mode():
        restored = model(tensor)
    if isinstance(restored, (tuple, list)):
        restored = restored[0]
    if restored.shape != tensor.shape or not torch.isfinite(restored).all():
        raise RuntimeError("Invalid ESDNet output")
    bgr = restored[0, [2, 1, 0], :h, :w].permute(1, 2, 0)
    return (bgr.clamp(0, 1) * 255).round().to(torch.uint8).numpy()


def fill_missing(values, mask):
    if mask.all():
        return values.copy()
    _, labels = cv2.distanceTransformWithLabels(
        np.uint8(~mask), cv2.DIST_L2, 5, labelType=cv2.DIST_LABEL_PIXEL,
    )
    lookup = np.zeros(int(labels.max()) + 1, dtype=values.dtype)
    lookup[labels[mask]] = values[mask]
    return lookup[labels]


def adaptive_notch(values, guide=None):
    height, width = values.shape
    if min(height, width) < 32:
        return values
    # A tapered spectrum finds peaks without treating the crop edge as a stripe.
    window = np.outer(np.hanning(height), np.hanning(width))
    guide = values if guide is None else guide
    spectrum = np.fft.fftshift(np.fft.fft2((guide - np.mean(guide)) * window))
    amplitude = np.float32(np.log1p(np.abs(spectrum)))
    excess = amplitude - cv2.medianBlur(amplitude, 5)
    y, x = np.ogrid[:height, :width]
    cy, cx = height // 2, width // 2
    radius = np.hypot((x - cx) / width, (y - cy) / height)
    peaks = (excess == cv2.dilate(excess, np.ones((5, 5), np.uint8))) & (radius >= 0.025)
    scores = excess[radius >= 0.025]
    median = np.median(scores)
    cutoff = max(2.0, median + 8 * np.median(np.abs(scores - median)))
    peaks &= (excess > cutoff) & (amplitude >= np.quantile(amplitude, 0.97))
    coordinates = np.argwhere(peaks)
    if len(coordinates) == 0:
        return values
    transfer = np.ones(values.shape, dtype=np.float32)
    used = set()
    ordered = sorted(coordinates, key=lambda point: excess[tuple(point)], reverse=True)
    for py, px in ordered:
        opposite = ((2 * cy - py) % height, (2 * cx - px) % width)
        if (py, px) in used:
            continue
        used.update(((py, px), opposite))
        sigma = float(np.clip(excess[py, px] / cutoff, 1, 3))
        for iy, ix in {(py, px), opposite}:
            dy = np.minimum(abs(y - iy), height - abs(y - iy))
            dx = np.minimum(abs(x - ix), width - abs(x - ix))
            transfer *= 1 - 0.85 * np.exp(-(dx * dx + dy * dy) / (2 * sigma * sigma))
        if len(used) >= 12:
            break
    filtered = np.fft.fftshift(np.fft.fft2(values)) * transfer
    return np.fft.ifft2(np.fft.ifftshift(filtered)).real


def wiener(values, guide=None):
    # Mild Gaussian PSF estimate and regularization limit noise amplification.
    pad = 12
    padded = np.pad(values, pad, mode="reflect")
    fy = np.fft.fftfreq(padded.shape[0])[:, None]
    fx = np.fft.rfftfreq(padded.shape[1])[None, :]
    psf = np.exp(-2 * np.pi ** 2 * (fx * fx + fy * fy) * 1.0 ** 2)
    guide = values if guide is None else guide
    residual = guide - cv2.medianBlur(guide, 3)
    noise = (1.4826 * np.median(np.abs(residual - np.median(residual)))) ** 2
    regularization = float(np.clip(noise / max(float(np.var(guide)), 1), 0.015, 0.12))
    transfer = (1 + regularization) * psf / (psf * psf + regularization)
    restored = np.fft.irfft2(np.fft.rfft2(padded) * transfer, s=padded.shape)[pad:-pad, pad:-pad]
    return values + 0.65 * (restored - values)


def adaptive_median(values):
    original = np.uint8(np.clip(np.rint(values), 0, 255))
    pending = np.ones(values.shape, dtype=bool)
    result = original.copy()
    for window in (3, 5, 7):
        kernel = np.ones((window, window), dtype=np.uint8)
        low = cv2.erode(original, kernel)
        high = cv2.dilate(original, kernel)
        middle = cv2.medianBlur(original, window)
        usable = pending & (middle > low) & (middle < high)
        impulse = (original == low) | (original == high)
        result[usable & impulse] = middle[usable & impulse]
        pending &= ~usable
    # In a flat region the median can equal an extreme after all window sizes.
    impulse = pending & ((original <= 5) | (original >= 250))
    result[impulse] = middle[impulse]
    return result


def controlled_deblock(values):
    smooth = cv2.bilateralFilter(values, 5, 9, 2)
    delta = np.clip(smooth - values, -6, 6)
    # JPEG block boundaries may shift or rotate during alignment.
    local_range = cv2.dilate(values, np.ones((3, 3), np.uint8)) - cv2.erode(values, np.ones((3, 3), np.uint8))
    return values + 0.7 * delta * np.clip((32 - local_range) / 22, 0, 1)


def reference_luminance(values, reference, mask, method):
    source = values[mask]
    target = reference[mask]
    if source.size < 64:
        return values
    if method == "gamma":
        usable = (source > 12) & (source < 243)
        if np.count_nonzero(usable) < 64:
            return values
        exponent = np.median(np.log(np.clip(target[usable], 8, 250) / 255) / np.log(source[usable] / 255))
        return 255 * np.power(np.clip(values / 255, 0, 1), np.clip(exponent, 0.5, 2.0))
    source_lo, source_hi = np.percentile(source, (5, 95))
    target_lo, target_hi = np.percentile(target, (5, 95))
    if min(source_hi - source_lo, target_hi - target_lo) < 12:
        return values
    gain = np.clip((target_hi - target_lo) / (source_hi - source_lo), 0.6, 1.8)
    return (values - (source_lo + source_hi) / 2) * gain + (target_lo + target_hi) / 2


def preprocess(aligned, reference, method, *, guide=None):
    if method not in FILTERS or aligned.shape[:2] != reference.shape[:2]:
        raise ValueError("Invalid filter or canonical dimensions")
    alpha = aligned[:, :, 3]
    if np.any((alpha != 0) & (alpha != 255)):
        raise ValueError("Expected binary alignment mask")
    mask = alpha == 255
    if not np.any(mask):
        raise ValueError("Empty alignment mask")
    x, y, w, h = cv2.boundingRect(np.uint8(mask))
    crop = np.s_[y:y + h, x:x + w]
    valid = mask[crop]
    if method == "esdnet":
        result = aligned.copy()
        result[crop][:, :, :3] = esdnet(aligned[crop][:, :, :3], valid)
        result[~mask] = 0
        return result
    lab = np.float32(cv2.cvtColor(np.ascontiguousarray(aligned[crop][:, :, :3]), cv2.COLOR_BGR2LAB))
    original = lab.copy()
    if method in ("color", "gamma", "contrast"):
        target = np.float32(cv2.cvtColor(reference[crop], cv2.COLOR_BGR2LAB))
        if method == "color":
            low_gradient = cv2.morphologyEx(target[:, :, 0], cv2.MORPH_GRADIENT, np.ones((3, 3), np.uint8)) < 12
            background = valid & low_gradient & (target[:, :, 0] >= 180) & (lab[:, :, 0] >= 35)
            if np.count_nonzero(background) >= 64:
                offset = np.median(target[:, :, 1:][background] - lab[:, :, 1:][background], axis=0)
                lab[:, :, 1:] += np.clip(offset, -40, 40)
        else:
            lab[:, :, 0] = reference_luminance(lab[:, :, 0], target[:, :, 0], valid, method)
    else:
        values = fill_missing(lab[:, :, 0], valid)
        if min(values.shape) >= 7:
            filters = {"notch": adaptive_notch, "wiener": wiener,
                       "median": adaptive_median, "deblock": controlled_deblock}
            if guide is not None and method in ("notch", "wiener"):
                guide_lab = cv2.cvtColor(np.ascontiguousarray(guide[crop][:, :, :3]), cv2.COLOR_BGR2LAB)
                guide_values = fill_missing(np.float32(guide_lab[:, :, 0]), valid)
                lab[:, :, 0] = filters[method](values, guide_values)
            else:
                lab[:, :, 0] = filters[method](values)
    changed = np.any(np.abs(lab - original) >= 0.5, axis=2) & valid
    result = aligned.copy()
    color = cv2.cvtColor(np.uint8(np.clip(np.rint(lab), 0, 255)), cv2.COLOR_LAB2BGR)
    result[crop][:, :, :3][changed] = color[changed]
    result[~mask] = 0
    return result
