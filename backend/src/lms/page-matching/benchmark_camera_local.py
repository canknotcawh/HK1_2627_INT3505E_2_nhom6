"""Spatial-only camera ablations using the issued and NULL_V5 PNG cache."""
import argparse
import json
from pathlib import Path
from time import perf_counter

import cv2
import numpy as np

from benchmark_camera_template import NULLS, Detector, apply_camera, blocks, fit_camera, luma, read, report, score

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


def evaluate(reference, observed, mask, templates):
    start = perf_counter()
    model = fit_camera(reference, observed, mask)
    shared = perf_counter() - start
    results = {}
    transforms = {}

    def add(name, transform, fit_time=0, notch=False):
        start = perf_counter()
        base = transform(reference)
        residual = np.where(mask, observed - base, 0)
        projection = Moire(residual, mask) if notch else None
        actual = projection.apply(residual) if projection else residual
        detector = Detector(blocks(actual), blocks(mask))
        transforms[name] = (transform, base, projection, detector)
        results[name] = dict(values=[], ms=(shared + fit_time + perf_counter() - start) * 1000,
                             moireRegions=len(projection.regions) if projection else 0)

    add("global", lambda v: apply_camera(v, model))
    add("moire-only", lambda v: apply_camera(v, model), notch=True)
    start = perf_counter()
    global_subpixel = maps(fit_geometry(reference, observed, mask, model, local=False), reference.shape)
    subpixel_time = perf_counter() - start
    add("subpixel", lambda v: camera(v, model, global_subpixel), subpixel_time)
    start = perf_counter()
    local_coordinates = maps(fit_geometry(reference, observed, mask, model, local=True), reference.shape)
    geometry_time = perf_counter() - start
    add("local-geometry", lambda v: camera(v, model, local_coordinates), geometry_time)
    start = perf_counter()
    blur, light = fit_regions(reference, observed, mask, model, local_coordinates)
    regions_time = geometry_time + perf_counter() - start
    add("local-blur", lambda v: camera(v, model, local_coordinates, blur=blur), regions_time)
    add("local-illumination", lambda v: camera(v, model, local_coordinates, light=light), regions_time)
    add("local-combined", lambda v: camera(v, model, local_coordinates, blur, light), regions_time)
    add("local-combined-moire", lambda v: camera(v, model, local_coordinates, blur, light), regions_time, notch=True)

    for template in templates:
        start = perf_counter()
        encoded = luma(read(template))
        read_ms = (perf_counter() - start) * 1000
        # Identical transforms for the moire/no-moire pair are shared per image.
        residuals = {}
        for name, (transform, base, projection, detector) in transforms.items():
            start = perf_counter()
            key = {"moire-only": "global", "local-combined-moire": "local-combined"}.get(name, name)
            if key not in residuals:
                residuals[key] = transform(encoded) - base, (perf_counter() - start) * 1000
            expected, transform_ms = residuals[key]
            start = perf_counter()
            if projection:
                expected = projection.apply(expected)
            results[name]["values"].append(score([detector.terms(blocks(expected))]))
            results[name]["ms"] += read_ms + transform_ms + (perf_counter() - start) * 1000
    return results


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("cache", type=Path, help="Existing camera template benchmark results directory")
    parser.add_argument("labels", type=Path, help="JSON mapping page to the independently supplied Session ID")
    parser.add_argument("output", type=Path, help="New JSONL report path")
    args = parser.parse_args()
    labels = json.loads(args.labels.read_text(encoding="utf-8-sig"))
    with args.output.open("x", encoding="utf-8") as stream:
        for page, truth in labels.items():
            folder = args.cache / page
            sessions = (folder / "sessions.txt").read_text().splitlines()
            if truth not in sessions:
                raise ValueError(f"Ground truth missing from candidate set for page {page}")
            paths = [folder / "templates" / f"{name}.png"
                     for name in sessions + [f"null-{i}" for i in range(NULLS)]]
            src = read(folder / "cases/phone-0/raw-suspect.png")
            observed, mask = luma(src), src[..., 3] == 255
            reference = luma(read(folder / "reference.png"))
            baseline_path = folder / "cases/phone-0/baseline.tsv"
            previous = [float(line.split("\t")[1]) for line in baseline_path.read_text().splitlines()]
            raw = evaluate(reference, observed, mask, paths)
            raw["baseline-v5"] = dict(values=previous, ms=sum(
                float((baseline_path.parent / f"{part}-ms.txt").read_text()) for part in ("filter", "baseline")))
            for name, item in raw.items():
                results = report(sessions, item.pop("values"), truth)
                ranked = sorted(results["z"], key=results["z"].get, reverse=True)
                row = dict(page=page, method=name, truthRank=ranked.index(truth) + 1 if truth in ranked else None,
                           **item, **results)
                print(json.dumps(row, allow_nan=False), file=stream, flush=True)
            print(f"Completed labeled phone page {page}", flush=True)


if __name__ == "__main__":
    cv2.setNumThreads(1)
    main()
