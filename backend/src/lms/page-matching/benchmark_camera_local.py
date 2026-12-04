"""Local camera geometry and photometry helpers for V6."""

import cv2
import numpy as np

REGION = 128


def photometry(target, observed):
    centered = target - target.mean()
    gain = np.clip(np.dot(centered, observed - observed.mean()) /
                   max(np.dot(centered, centered), 1.), .55, 1.6)
    return gain, np.clip(observed.mean() - gain * target.mean(), -96, 96)


def loss(delta):
    delta = np.abs(delta)
    return float(np.mean(np.where(delta < 10, delta**2, 20 * delta - 100)))


def remap(image, x, y, kernel):
    return cv2.remap(image, x, y, kernel, borderMode=cv2.BORDER_REFLECT_101)


def fit_geometry(reference, observed, mask, model, local):
    dx, dy, sigma, kernel, gamma, gain, offset = model
    blurred = cv2.GaussianBlur(reference, (0, 0), sigma) if sigma else reference
    gradient = cv2.magnitude(cv2.Sobel(reference, cv2.CV_32F, 1, 0),
                             cv2.Sobel(reference, cv2.CV_32F, 0, 1))
    h, w = reference.shape
    side = REGION if local else max(h, w)
    step = 2 if local else 8
    field = np.empty(((h + side - 1) // side, (w + side - 1) // side, 2), np.float32)
    for row, top in enumerate(range(0, h, side)):
        for col, left in enumerate(range(0, w, side)):
            region = np.s_[top:min(top + side, h):step, left:min(left + side, w):step]
            yy, xx = np.nonzero(mask[region] & (gradient[region] > 20))
            field[row, col] = dx, dy
            if len(yy) < 64:
                continue
            yy, xx = (yy * step + top).astype(np.float32), (xx * step + left).astype(np.float32)
            target = observed[yy.astype(int), xx.astype(int)]
            best = np.inf
            offsets = (0, -.25, .25, -.75, .75) if local else (0, -.25, .25)
            for ox in offsets:
                for oy in offsets:
                    values = remap(blurred, (xx + dx + ox)[None], (yy + dy + oy)[None], kernel).ravel()
                    values = np.clip(offset + gain * 255 * (np.clip(values / 255, 0, 1)**gamma), 0, 255)
                    a, b = photometry(values, target)
                    error = loss(target - a * values - b) + (ox**2 + oy**2)
                    if error < best:
                        best = error
                        field[row, col] = dx + ox, dy + oy
    return field


def grid(field, shape):
    # Fixed-size regions, interpolated between their centers.
    h, w = shape
    y, x = np.mgrid[:h, :w].astype(np.float32)
    return remap(field, x / REGION - .5, y / REGION - .5, cv2.INTER_LINEAR) if field.size > 1 else field[0, 0]


def maps(field, shape):
    y, x = np.mgrid[:shape[0], :shape[1]].astype(np.float32)
    dx, dy = np.moveaxis(grid(field, shape), -1, 0)
    return x + dx, y + dy


def camera(image, model, coordinates, blur=None, light=None):
    _, _, sigma, kernel, gamma, gain, offset = model
    if blur is None:
        values = cv2.GaussianBlur(image, (0, 0), sigma) if sigma else image
    else:
        low, high, blend = blur
        a = cv2.GaussianBlur(image, (0, 0), low) if low else image
        b = cv2.GaussianBlur(image, (0, 0), high)
        values = a + (b - a) * blend
    pixels = remap(values, *coordinates, kernel)
    result = np.clip(offset + gain * 255 * np.power(np.clip(pixels / 255, 0, 1), gamma), 0, 255)
    return result if light is None else np.clip(light[..., 0] * result + light[..., 1], 0, 255)


def fit_regions(reference, observed, mask, model, coordinates):
    # Estimate local blur and illumination from canonical-only content fits.
    low, high = max(0, model[2] - .45), model[2] + .45
    options = [camera(reference, model, coordinates, (low, high, blend)) for blend in (0, .5, 1)]
    h, w = reference.shape
    shape = ((h + REGION - 1) // REGION, (w + REGION - 1) // REGION)
    blur = np.full(shape, .5, dtype=np.float32)
    light = np.zeros((*shape, 2), dtype=np.float32)
    light[..., 0] = 1
    for row, top in enumerate(range(0, h, REGION)):
        for col, left in enumerate(range(0, w, REGION)):
            region = np.s_[top:top + REGION:2, left:left + REGION:2]
            valid = mask[region]
            if valid.sum() < 64:
                continue
            goal = observed[region][valid]
            candidates = []
            for index, option in enumerate(options):
                sample = option[region][valid]
                a, b = photometry(sample, goal) if sample.std() >= 3 else (1, np.median(goal - sample))
                candidates.append((loss(goal - a * sample - b), index, a, b))
            _, index, a, b = min(candidates)
            blur[row, col] = index / 2
            light[row, col] = a, np.clip(b, -96, 96)
    return (low, high, grid(blur, reference.shape)), grid(light, reference.shape)


class Moire:
    """Project out narrowband residual peaks with one fixed, mask-aware basis."""
    def __init__(self, residual, mask):
        self.regions = []
        window = np.hanning(REGION).astype(np.float32)
        yy, xx = np.mgrid[:REGION, :REGION].astype(np.float32)
        fy = np.fft.fftfreq(REGION)[:, None]
        fx = np.fft.rfftfreq(REGION)[None, :]
        search = (np.hypot(fy, fx) >= .09) & (fx > 0)
        for top in range(0, residual.shape[0] - REGION + 1, REGION):
            for left in range(0, residual.shape[1] - REGION + 1, REGION):
                area = np.s_[top:top + REGION, left:left + REGION]
                valid = mask[area]
                if valid.sum() < REGION**2 / 2:
                    continue
                power = abs(np.fft.rfft2(np.where(valid, residual[area], 0) * window[:, None] * window))**2
                peaks = np.where(search, power, 0)
                vectors = []
                for _ in range(3):
                    y, x = np.unravel_index(peaks.argmax(), peaks.shape)
                    if peaks[y, x] <= .025 * power[search].sum():
                        break
                    phase = np.float32(2 * np.pi) * (yy[valid] * fy[y, 0] + xx[valid] * fx[0, x])
                    vectors.extend((np.cos(phase), np.sin(phase)))
                    peaks[(np.arange(y-2, y+3) % REGION)[:, None],
                          np.arange(max(0, x-2), min(peaks.shape[1], x+3))] = 0
                if vectors:
                    basis, _ = np.linalg.qr(np.array(vectors, dtype=np.float32).T, mode="reduced")
                    self.regions.append((area, valid, np.ascontiguousarray(basis.T)))

    def apply(self, residual):
        result = residual.copy()
        for area, valid, basis in self.regions:
            patch = result[area]
            vector = patch[valid]
            patch[valid] = vector - ((basis @ vector) @ basis)
        return result
