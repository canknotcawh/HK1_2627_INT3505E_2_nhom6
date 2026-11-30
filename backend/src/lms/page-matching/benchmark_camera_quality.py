"""Spatial quality and camera-model ablations over cached V5 candidate and NULL_V5 images."""
import argparse
import json
from pathlib import Path
from time import perf_counter

import cv2
import numpy as np

from benchmark_camera_local import camera, fit_geometry, fit_regions, maps
from benchmark_camera_template import NULLS, Detector, apply_camera, blocks, fit_camera, luma, read, report


def gradient(image):
    image = np.asarray(image, dtype=np.float32)
    return cv2.magnitude(cv2.Sobel(image, cv2.CV_32F, 1, 0), cv2.Sobel(image, cv2.CV_32F, 0, 1))


def diagnostics(reference, observed, mask, base, displacement, blur):
    support = blocks(mask)
    count = np.maximum(support.sum(axis=(-2, -1)), 1)
    actual = blocks(np.where(mask, observed - base, 0))
    rms = np.sqrt(np.sum(actual**2, axis=(-2, -1)) / count)
    mismatch = np.sum(np.where(support, blocks(np.abs(gradient(observed) - gradient(base))), 0),
                      axis=(-2, -1)) / count
    shift = np.sum(blocks(displacement) * support, axis=(-2, -1)) / count
    blur = np.sum(blocks(np.broadcast_to(blur, mask.shape)) * support, axis=(-2, -1)) / count
    side = actual.shape[-1]
    taper = np.hanning(side)
    power = np.abs(np.fft.rfft2(actual * taper * taper[:, None]))**2
    fx = np.fft.rfftfreq(side)[None, :]
    fy = np.fft.fftfreq(side)[:, None]
    band = np.hypot(fx, fy) >= .09
    peaks = power[..., band]
    moire = peaks.max(axis=-1) / np.maximum(peaks.sum(axis=-1), 1e-9)
    sharpness = np.sum(np.where(support, blocks(gradient(reference)), 0), axis=(-2, -1)) / count
    # Fixed quality factors use only visible image content and the canonical fit.
    quality = ((1 / (1 + mismatch / 32)) * (1 / (1 + .45 * blur**2))
               * (1 / (1 + 8 * moire)) * (1 / (1 + .2 * shift**2)))
    block_info = dict(visibleSites=support.sum(axis=(-2, -1)), residualRms=rms, gradientMismatch=mismatch,
                      displacement=shift, blur=blur, moirePeakShare=moire, referenceSharpness=sharpness,
                      quality=quality)
    return Detector(actual, support), quality, block_info


def camera_choices(reference, observed, mask):
    start = perf_counter()
    model = fit_camera(reference, observed, mask)
    global_fit = (perf_counter() - start) * 1000
    global_transform = lambda image: apply_camera(image, model)
    global_base = global_transform(reference)
    valid = blocks(mask)[..., 1::4, 1::4]

    def error(image):
        delta = np.abs(blocks(observed - image)[..., 1::4, 1::4])
        return np.sum(np.where(valid, np.minimum(delta, 30), 0), axis=(-2, -1))

    global_error = error(global_base)
    reliable = valid.sum(axis=(-2, -1)) >= 64
    site_count = valid.sum(axis=(-2, -1))[reliable]
    # Skip local fitting when the held-out content is already explained by the global model.
    fast_global = bool(site_count.size and np.quantile(global_error[reliable] / site_count, .9) <= 2.5)
    gate_ms = (perf_counter() - start) * 1000 - global_fit
    start = perf_counter()
    field = fit_geometry(reference, observed, mask, model, local=True)
    coordinates = maps(field, reference.shape)
    blur, light = fit_regions(reference, observed, mask, model, coordinates)
    local_transform = lambda image: camera(image, model, coordinates, blur, light)
    local_base = local_transform(reference)
    local_error = error(local_base)
    per_block_gain = (global_error - local_error) / np.maximum(global_error, 1)
    choose_local = (not fast_global and np.sum(local_error[reliable]) < .95 * np.sum(global_error[reliable])
                    and np.count_nonzero((per_block_gain > .05) & reliable) >= .25 * reliable.sum())
    select_ms = (perf_counter() - start) * 1000
    h, w = reference.shape
    x, y = np.arange(w)[None, :], np.arange(h)[:, None]
    displacement = np.hypot(coordinates[0] - x, coordinates[1] - y)
    low, high, blend = blur
    return (
        dict(global_=(global_transform, global_base, global_fit,
                      np.full(reference.shape, np.hypot(*model[:2])), model[2]),
             local=(local_transform, local_base, global_fit + select_ms, displacement, low + (high - low) * blend)),
        "local" if choose_local else "global_", gate_ms + (0 if fast_global else select_ms), fast_global,
    )


def evaluate(reference, observed, mask, templates, truth_index):
    choices, selected, select_ms, fast_global = camera_choices(reference, observed, mask)
    result, details = {}, {}
    for name, (transform, base, fit_ms, displacement, blur) in choices.items():
        start = perf_counter()
        detector, quality, info = diagnostics(reference, observed, mask, base, displacement, blur)
        base_ms = fit_ms + (perf_counter() - start) * 1000
        signal_energy = np.sum(detector.signal**2, axis=(-2, -1))
        modes = {"plain": detector.weight, "quality": detector.weight * quality}
        energy = {method: float(np.sum(signal_energy * weight)) for method, weight in modes.items()}
        times = dict.fromkeys(modes, base_ms)
        values = {method: [] for method in modes}
        for i, path in enumerate(templates):
            start = perf_counter()
            expected = blocks(transform(luma(read(path))) - base)
            expected = np.where(detector.visible, expected, 0)
            dot = np.sum(detector.signal * expected, axis=(-2, -1))
            norm = np.sum(expected**2, axis=(-2, -1))
            shared_ms = (perf_counter() - start) * 1000
            for method, weight in modes.items():
                start = perf_counter()
                scale = np.sqrt(np.sum(weight * norm) * energy[method])
                values[method].append(float(np.sum(weight * dot) / scale) if scale > 0 else None)
                times[method] += shared_ms + (perf_counter() - start) * 1000
            if i == truth_index:
                denominator = np.sqrt(signal_energy * norm)
                info["trueCosine"] = np.divide(dot, denominator, out=np.zeros_like(dot), where=denominator > 0)
        for method in modes:
            result[f"{name.rstrip('_')}-{method}"] = dict(values=values[method], ms=times[method])
            if name == selected:
                result[f"adaptive-{method}"] = dict(values=values[method], selected=name.rstrip("_"),
                                                  fastGlobal=fast_global,
                                                  ms=times[method] + (select_ms if name == "global_" else 0))
        details[name.rstrip("_")] = {key: value.tolist() for key, value in info.items()}
    return result, details


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("manifest", type=Path, help="JSON list with cache, page, case, truth and capture cohort")
    parser.add_argument("output", type=Path)
    args = parser.parse_args()
    cases = json.loads(args.manifest.read_text(encoding="utf-8-sig"))
    with args.output.open("x", encoding="utf-8") as output:
        for case in cases:
            folder = Path(case["cache"]) / str(case["page"])
            sessions = (folder / "sessions.txt").read_text().splitlines()
            truth = case["truth"]
            suspect = read(folder / "cases" / case["case"] / "raw-suspect.png")
            reference = luma(read(folder / "reference.png"))
            templates = [folder / "templates" / f"{key}.png"
                         for key in sessions + [f"null-{i}" for i in range(NULLS)]]
            rows, details = evaluate(reference, luma(suspect), suspect[..., 3] == 255,
                                     templates, sessions.index(truth))
            for name, metrics in rows.items():
                values = report(sessions, metrics.pop("values"), truth)
                ranked = sorted(values["z"], key=values["z"].get, reverse=True)
                row = dict(**case, method=name, rank=ranked.index(truth) + 1 if truth in ranked else None,
                           **metrics, **{k: v for k, v in values.items() if k != "truth"})
                print(json.dumps(row, allow_nan=False), file=output, flush=True)
            blocks_path = args.output.with_name(f"{args.output.stem}-{case['cohort']}-{case['case']}-p{case['page']}-blocks.json")
            blocks_path.write_text(json.dumps(details), encoding="utf-8")
            print(f"Completed {case['cohort']} {case['case']} page {case['page']}", flush=True)


if __name__ == "__main__":
    cv2.setNumThreads(1)
    main()
