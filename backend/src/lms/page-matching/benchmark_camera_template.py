"""Camera-aware V5 benchmark on aligned evidence and encoder-generated controls.

Compile camera-benchmark/CameraBenchmark.java against the application runtime
classpath and include the compiled benchmark classes in the supplied classpath.
The Java subprocess reads APP_BOOK_PREVIEW_SPREAD_SPECTRUM_SECRET for the group.
The context file uses page|session|book UUID|PDF version|canonical UUID|relative PNG|encoder config.
The capture manifest maps page numbers to lists of {"path": "...", "truth": "..."}.
Paths are resolved from the working directory. Omit truth for unlabeled captures.
"""
import argparse
import json
import subprocess
import tracemalloc
from pathlib import Path
from time import perf_counter

import cv2
import numpy as np

from preprocessing import preprocess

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


def prepare_case(path, suspect, reference):
    path.mkdir(parents=True, exist_ok=False)
    if suspect.shape[:2] != reference.shape[:2]:
        raise ValueError(f"Aligned image dimensions differ from canonical: {path}")
    mask = suspect[..., 3] == 255 if suspect.shape[2] == 4 else np.ones(suspect.shape[:2], dtype=bool)
    if suspect.shape[2] == 4 and np.any((suspect[..., 3] != 0) & (suspect[..., 3] != 255)):
        raise ValueError("Visibility mask must be binary")
    a, b = luma(suspect), luma(reference)
    # Same 16px occlusion rule as the V5 decoder on the combined visibility mask.
    for y in range(0, a.shape[0], 16):
        for x in range(0, a.shape[1], 16):
            region = np.s_[y:y+16, x:x+16]
            visible = mask[region]
            source, target = a[region][visible], b[region][visible]
            n = len(source)
            if (n >= 32 and np.ptp(target) >= 45
                    and max(np.count_nonzero(source >= 252), np.count_nonzero(source <= 3)) >= .95 * n
                    and np.count_nonzero(abs(source - target) > 35) >= .3 * n):
                visible[:] = False
    suspect = np.dstack((suspect[..., :3], mask.astype(np.uint8) * 255))
    target = np.dstack((reference[..., :3], suspect[..., 3]))
    target[~mask] = suspect[~mask] = 0
    write(path / "raw-suspect.png", suspect)
    write(path / "raw-reference.png", target)
    x, y, w, h = cv2.boundingRect(suspect[..., 3])
    start = perf_counter()
    for method in FILTERS:
        if method in ("notch", "wiener") and not mask[y:y+h, x:x+w].all():
            continue
        colors = target[..., :3]
        write(path / f"{method}-suspect.png", preprocess(suspect, colors, method))
        write(path / f"{method}-reference.png", preprocess(target, colors, method, guide=suspect))
    (path / "filter-ms.txt").write_text(str((perf_counter() - start) * 1000))


def blocks(plane):
    h, w = (n // BLOCK for n in plane.shape)
    return plane[:h * BLOCK, :w * BLOCK].reshape(h, BLOCK, w, BLOCK).transpose(0, 2, 1, 3)


def dwt(plane):
    bands = []
    for _ in range(2):
        a, b = plane[..., ::2, ::2], plane[..., ::2, 1::2]
        c, d = plane[..., 1::2, ::2], plane[..., 1::2, 1::2]
        bands.extend(((a - b + c - d) / 2, (a + b - c - d) / 2, (a - b - c + d) / 2))
        plane = (a + b + c + d) / 2
    return bands


def supports(mask):
    bands = []
    for _ in range(2):
        mask = (mask[..., ::2, ::2] & mask[..., ::2, 1::2]
                & mask[..., 1::2, ::2] & mask[..., 1::2, 1::2])
        bands.extend([mask] * 3)
    return bands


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


def evaluate(case, reference, templates, sessions, truth):
    data = read(case / "raw-suspect.png")
    observed, mask = luma(data), data[..., 3] == 255
    start = perf_counter()
    model = fit_camera(reference, observed, mask)
    base = apply_camera(reference, model)
    valid = blocks(mask)
    actual = blocks(np.where(mask, observed - base, 0))
    spatial = Detector(actual, valid)
    subbands = [Detector(np.where(support, band, 0), support)
                for band, support in zip(dwt(actual), supports(valid))]
    shared_ms = (perf_counter() - start) * 1000
    timings = dict.fromkeys(METHODS, 0.0)
    camera_ms = read_ms = 0.0
    results = {name: [] for name in METHODS}
    for template in templates:
        start = perf_counter()
        encoded = luma(read(template))
        read_ms += (perf_counter() - start) * 1000
        start = perf_counter()
        template_bands = dwt(blocks(encoded - reference))
        terms = [detector.terms(band) for detector, band in zip(subbands, template_bands)]
        results["reference"].append(score(terms))
        timings["reference"] += (perf_counter() - start) * 1000

        start = perf_counter()
        expected = blocks(apply_camera(encoded, model) - base)
        camera_ms += (perf_counter() - start) * 1000
        start = perf_counter()
        terms = [spatial.terms(expected)]
        results["spatial"].append(score(terms))
        timings["spatial"] += (perf_counter() - start) * 1000
        start = perf_counter()
        terms = [detector.terms(band) for detector, band in zip(subbands, dwt(expected))]
        results["dwt"].append(score(terms))
        timings["dwt"] += (perf_counter() - start) * 1000
        start = perf_counter()
        results["matched-filter"].append(score(terms, matched=True))
        timings["matched-filter"] += (perf_counter() - start) * 1000
    timings["matched-filter"] += timings["dwt"]
    baseline = [float(line.split("\t")[1]) for line in (case / "baseline.tsv").read_text().splitlines()]
    output = {"baseline": report(sessions, baseline, truth)}
    output["baseline"]["ms"] = sum(float((case / f"{part}-ms.txt").read_text()) for part in ("filter", "baseline"))
    output["baseline"]["javaHeapMiB"] = int((case / "baseline-heap.txt").read_text()) / 1024**2
    for name, values in results.items():
        output[name] = report(sessions, values, truth)
        output[name]["ms"] = shared_ms + read_ms + timings[name] + (camera_ms if name != "reference" else 0)
    return dict(model=model, methods=output)


def simulated(encoded, real, profile):
    # Known-session controls share the real visibility geometry. Add independent sensor noise
    # and, for the moire profile, structured interference outside the fitted camera family.
    rng = np.random.default_rng(241)
    mask = real[..., 3] == 255 if real.shape[2] == 4 else np.ones(real.shape[:2], bool)
    model = ((.56, -.37, .82, cv2.INTER_CUBIC, .91, .78, 18) if profile == "blur"
             else (-.64, .41, 1.45, cv2.INTER_LINEAR, 1.12, .78, 18))
    image = apply_camera(luma(encoded), model)
    noise = rng.normal(0, .65 if profile == "blur" else 1.6, image.shape).astype(np.float32)
    if profile == "moire":
        y, x = np.ogrid[:image.shape[0], :image.shape[1]]
        noise += (3 * np.sin(.8 * x + .07 * y) + 2 * np.sin(.34 * y)).astype(np.float32)
    gray = np.uint8(np.rint(np.clip(image + noise, 0, 255)))
    return np.dstack((gray, gray, gray, mask.astype(np.uint8) * 255))


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("canonical_store", type=Path)
    parser.add_argument("contexts", type=Path, help="Pipe-delimited V5 issuance contexts")
    parser.add_argument("captures", type=Path, help="JSON mapping page to aligned evidence and optional truth")
    parser.add_argument("work", type=Path, help="Fresh workspace for private temporary artifacts")
    parser.add_argument("classpath", help="Benchmark classes and application runtime classpath")
    parser.add_argument("--controls-only", action="store_true",
                        help="Use capture masks for known-session simulations without scoring real captures")
    args = parser.parse_args()
    captures = json.loads(args.captures.read_text(encoding="utf-8-sig"))
    args.work.mkdir(parents=True, exist_ok=False)

    def java(action):
        subprocess.run(["java", "-Xmx768m", "-cp", args.classpath,
                        "com.soa.gr6.lms.service.imple.CameraBenchmark", action,
                        str(args.canonical_store), str(args.work), str(args.contexts)], check=True)

    java("export")
    cases = []
    for page, entries in captures.items():
        group = args.work / page
        reference = read(group / "reference.png")
        sessions = (group / "sessions.txt").read_text().splitlines()
        templates = [group / "templates" / f"{name}.png"
                     for name in sessions + [f"null-{i}" for i in range(NULLS)]]
        for index, entry in enumerate(entries):
            real = read(Path(entry["path"]))
            truth = entry.get("truth")
            if truth and truth not in sessions:
                raise ValueError(f"Ground-truth session is missing from candidate set on page {page}")
            inputs = [] if args.controls_only else [(f"phone-{index}", real, truth)]
            if index == 0:
                for profile, session in zip(("blur", "moire"), (sessions[0], sessions[-1])):
                    encoded = read(group / "templates" / f"{session}.png")
                    inputs.append((profile, simulated(encoded, real, profile), session))
            for name, image, label in inputs:
                case = group / "cases" / name
                prepare_case(case, image, reference)
                cases.append((page, case, templates, sessions, label))
    java("baseline")
    rows = []
    with (args.work / "report.jsonl").open("w", encoding="utf8") as output:
        for page, case, templates, sessions, truth in cases:
            tracemalloc.start()
            result = evaluate(case, luma(read(args.work / page / "reference.png")), templates, sessions, truth)
            _, peak = tracemalloc.get_traced_memory()
            tracemalloc.stop()
            row = dict(page=page, case=case.name, pythonPeakMiB=peak / 1024**2, **result)
            rows.append(row)
            print(json.dumps(row, allow_nan=False), file=output, flush=True)
            print(f"Completed page {page} {case.name}", flush=True)
    for name in ("baseline", *METHODS):
        labeled = [row["methods"][name] for row in rows if row["methods"][name]["truth"] is not None]
        hits = sum(row["truth"] == row["top1"] for row in labeled)
        print(f"{name}: labeled Top-1 {hits}/{len(labeled)}", flush=True)


if __name__ == "__main__":
    cv2.setNumThreads(1)
    np.seterr(invalid="ignore")
    main()
