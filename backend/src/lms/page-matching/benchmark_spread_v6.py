"""Offline V6 encoder prototypes and labeled V5 capture replay.

Use the camera-quality manifest and matching V5 template caches. Full-size masks
and exact V5 templates are retained. V6 replay is a model-based experiment.
"""
import argparse
import hashlib
import hmac
import json
from pathlib import Path
from time import perf_counter

import cv2
import numpy as np

from benchmark_camera_local import camera, fit_geometry, fit_regions, maps
from benchmark_camera_template import NULLS, Detector, apply_camera, blocks, dwt, fit_camera, luma, read, report, score, supports

SIZE = 32
BANDS = ((1, 2), (2, 1), (3, 2), (2, 3), (3, 3), (1, 4), (4, 1), (4, 3))
ENCODERS = ("v5", "swt", "swt-repeat", "dct", "dct-repeat", "dct-repeat-pilot")
# Reproducible experiment key, isolated from all issuance keys.
REPLAY_KEY = b"v6-offline-replay-benchmark-only"


def rng(domain, page, label, key=REPLAY_KEY):
    message = json.dumps([domain, page, label], separators=(",", ":")).encode()
    seed = hmac.digest(key, message, hashlib.sha256)
    return np.random.default_rng(int.from_bytes(seed[:16], "big"))


def dct_atoms():
    atoms = []
    for y, x in BANDS:
        basis = np.zeros((SIZE, SIZE), np.float32)
        basis[y, x] = 1
        atoms.append(cv2.idct(basis) * SIZE)
    return np.ascontiguousarray(atoms).reshape(len(atoms), -1)


DCT_ATOMS = dct_atoms()


def redundant_code(random, height, width, repeated):
    if not repeated:
        return random.standard_normal((height, width, len(BANDS)), dtype=np.float32)
    # Repeat an identity-bearing codeword across regions and frequency channels.
    # A deterministic page-independent interleave and sign pattern prevents tiled duplicates.
    word = random.standard_normal(96, dtype=np.float32)
    interleave = np.random.default_rng(625).permutation(96)
    positions = (np.arange(height * width * len(BANDS)) * 29 + 7) % len(word)
    signs = np.random.default_rng(821).choice(np.float32([-1, 1]), size=positions.size)
    return (word[interleave[positions]] * signs).reshape(height, width, len(BANDS))


def swt_kernel(scale, vertical):
    # Undecimated Haar synthesis atoms using dilated filters with no decimation.
    width = 2**scale
    low = np.ones(width, dtype=np.float32) / np.sqrt(width)
    high = low.copy()
    high[width // 2:] *= -1
    return (low, high) if vertical else (high, low)


def watermark(shape, page, encoder, label, domain="candidate", key=REPLAY_KEY):
    random = rng(f"V6/{encoder.replace('-pilot', '')}/{domain}", page, label, key)
    h, w = shape
    hy, wx = (h + SIZE - 1) // SIZE, (w + SIZE - 1) // SIZE
    code = redundant_code(random, hy, wx, "-repeat" in encoder)
    if encoder.startswith("dct"):
        cells = (code @ DCT_ATOMS).reshape(hy, wx, SIZE, SIZE)
        values = cells.transpose(0, 2, 1, 3).reshape(hy * SIZE, wx * SIZE)[:h, :w]
    else:
        values = np.zeros(shape, np.float32)
        for i in range(len(BANDS)):
            scale = 2 + i // 2
            carrier = np.zeros(shape, np.float32)
            stride = 2**(scale - 1)
            # Each spatial chip spans many undecimated coefficients, with page-stable phase.
            signs = np.random.default_rng(405 + i).choice(np.float32([-1, 1]),
                                                         size=(SIZE // stride, SIZE // stride))
            patches = code[..., i, None, None] * signs
            chips = patches.transpose(0, 2, 1, 3).reshape(hy * SIZE // stride, wx * SIZE // stride)
            positions = carrier[::stride, ::stride]
            positions[:] = chips[:positions.shape[0], :positions.shape[1]]
            a, b = swt_kernel(scale, i % 2)
            band = cv2.sepFilter2D(carrier, -1, a, b)
            values += band / max(float(np.sqrt(np.mean(band**2))), 1e-8)
    return values / max(float(np.sqrt(np.mean(values**2))), 1e-8)


def pilot(shape, page):
    y, x = np.ogrid[:shape[0], :shape[1]]
    phase = rng("V6/pilot", page, "shared").uniform(0, 2 * np.pi, 4)
    frequencies = ((.08, .027), (.035, -.11), (.115, .061), (-.064, .091))
    return np.asarray(sum(np.cos(2 * np.pi * (a * x + b * y) + angle)
                          for (a, b), angle in zip(frequencies, phase)), dtype=np.float32) / np.sqrt(2)


def quality(reference, image):
    sigma = 1.5
    gaussian = lambda x: cv2.GaussianBlur(x, (11, 11), sigma)
    a, b = gaussian(reference), gaussian(image)
    aa, bb, ab = a*a, b*b, a*b
    var_a = np.maximum(gaussian(reference*reference) - aa, 0)
    var_b = np.maximum(gaussian(image*image) - bb, 0)
    cov = gaussian(reference*image) - ab
    c1, c2 = (255*.01)**2, (255*.03)**2
    ssim = np.mean(((2*ab + c1) * (2*cov + c2)) / ((aa + bb + c1) * (var_a + var_b + c2)))
    mse = float(np.mean((image - reference)**2))
    return float(10 * np.log10(255**2/max(mse, 1e-12))), float(ssim)


def encode(reference, mark, amplitude, texture, pilot_signal):
    mark = mark * texture
    # Both branches budget the entire encoded raster, including the pilot.
    return np.rint(np.clip(reference + amplitude * (mark + pilot_signal), 0, 255)).astype(np.float32)


def calibrate(reference, mark, target, pilot_signal):
    detail = abs(reference - cv2.GaussianBlur(reference, (0, 0), 2))
    detail = detail / np.maximum(detail + 6, 1)
    best = None
    for bias in (-2, 0, 1, 2, 3, 4, 5):
        texture = np.exp(np.float32(bias) * detail)
        texture /= np.sqrt(np.mean(texture**2))
        low, high = 0., 8.
        for _ in range(13):
            amplitude = (low + high) / 2
            image = encode(reference, mark, amplitude, texture, pilot_signal)
            psnr = 10*np.log10(255**2/max(float(np.mean((image-reference)**2)), 1e-12))
            if psnr > target[0]:
                low = amplitude
            else:
                high = amplitude
        result = quality(reference, image)
        loss = abs(result[1] - target[1]) + .001 * abs(result[0] - target[0])
        if best is None or loss < best[0]:
            best = loss, amplitude, texture
    return best[1:]


def translation(image, dx, dy):
    matrix = np.float32([[1, 0, dx], [0, 1, dy]])
    return cv2.warpAffine(image, matrix, image.shape[::-1], flags=cv2.INTER_CUBIC | cv2.WARP_INVERSE_MAP,
                          borderMode=cv2.BORDER_REFLECT_101)


def adjust_detector(transform, residual, mask, reference, pilot_signal, amplitude):
    # Candidate-independent phase search. Pilot energy is removed before chipping.
    expected = transform(np.clip(reference + amplitude * pilot_signal, 0, 255)) - transform(reference)
    measured = residual[mask]
    observed_norm = np.linalg.norm(measured)
    best = (-np.inf, 0., 0.)
    for dx in (0., -.25, .25, -.5, .5):
        for dy in (0., -.25, .25, -.5, .5):
            template = translation(expected, dx, dy)[mask]
            similarity = np.dot(template, measured) / max(np.linalg.norm(template) * observed_norm, 1e-9)
            if similarity > best[0]:
                best = float(similarity), dx, dy
    confidence, dx, dy = best
    # Fixed minimum pilot agreement; weak pilots leave the geometry unchanged.
    if confidence < .015:
        dx = dy = 0.
    return lambda v: translation(transform(v), dx, dy), dict(cosine=confidence, dx=dx, dy=dy)


def models(reference, observed, mask):
    start = perf_counter()
    model = fit_camera(reference, observed, mask)
    global_ms = (perf_counter() - start) * 1000
    global_camera = lambda image: apply_camera(image, model)
    coords = maps(fit_geometry(reference, observed, mask, model, local=True), reference.shape)
    blur, light = fit_regions(reference, observed, mask, model, coords)
    local_camera = lambda image: camera(image, model, coords, blur, light)
    return dict(global_=(global_camera, global_ms), local=(local_camera, (perf_counter()-start)*1000))


def band_transfer(reference, observed, encoded, mask):
    residual = dwt(blocks(observed - reference))
    expected = dwt(blocks(encoded - reference))
    row = {}
    for name, x, y, support in zip(("L1-X", "L1-Y", "L1-XY", "L2-X", "L2-Y", "L2-XY"),
                                   residual, expected, supports(blocks(mask))):
        actual = x[support]
        template = y[support]
        power = float(np.dot(template, template))
        act = float(np.dot(actual, actual))
        cross = float(np.dot(actual, template))
        row[name] = dict(cosine=cross/max(np.sqrt(power*act), 1e-12),
                         signedGain=cross/max(power, 1e-12), residualToTemplateEnergy=act/max(power, 1e-12))
    return row


def load_case(entry):
    folder = Path(entry["cache"]) / str(entry["page"])
    suspect = read(folder / "cases" / entry["case"] / "raw-suspect.png")
    sessions = (folder / "sessions.txt").read_text().splitlines()
    path = folder / "templates"
    return (luma(read(folder / "reference.png")), luma(suspect), suspect[..., 3] == 255, sessions, path)


def compare(entry, out, variants):
    reference, observed, mask, sessions, folder = load_case(entry)
    truth, page = entry["truth"], str(entry["page"])
    v5 = luma(read(folder / f"{truth}.png"))
    case_models = models(reference, observed, mask)
    local = case_models["local"][0]
    # Capture background includes alignment/moire/sensor mismatch. Subtract the modeled V5
    # component so every encoder, including V5, is replayed against the same residual.
    clean = observed - (local(v5) - local(reference))
    # Replay uses a fixed, deliberately mismatched post-camera subpixel offset.
    channel = lambda image: translation(local(image), .31, -.22)
    channel_reference = channel(reference)
    target = quality(reference, v5)
    for variant in variants:
        with_pilot = variant.endswith("-pilot")
        pilot_signal = .5 * pilot(reference.shape, page) if with_pilot else 0.
        start = perf_counter()
        if variant == "v5":
            amplitude, texture = 0., None
            true_image = v5
        else:
            mark = watermark(reference.shape, page, variant, "quality", "calibration")
            amplitude, texture = calibrate(reference, mark, target, pilot_signal)
            true_image = encode(reference, watermark(reference.shape, page, variant, truth),
                                amplitude, texture, pilot_signal)
        prep_ms = (perf_counter() - start) * 1000
        measured_quality = quality(reference, true_image)
        valid_quality = abs(measured_quality[0] - target[0]) <= .2 and abs(measured_quality[1] - target[1]) <= .001
        actual = np.clip(clean + channel(true_image) - channel_reference, 0, 255)
        unmarked = encode(reference, np.zeros_like(reference), amplitude, 1, pilot_signal) if with_pilot else reference
        negative = np.clip(clean + channel(unmarked) - channel_reference, 0, 255)
        modes = {}
        for name, (transform, fit_ms) in case_models.items():
            start = perf_counter()
            options = [("content", transform, None)]
            if with_pilot:
                # Positive and negative use identical estimation logic and no candidate scores.
                pos, pilot_pos = adjust_detector(transform, actual - transform(reference),
                                                 mask, reference, pilot_signal, amplitude)
                neg, pilot_neg = adjust_detector(transform, negative - transform(reference),
                                                 mask, reference, pilot_signal, amplitude)
                options.append(("pilot", (pos, neg), (pilot_pos, pilot_neg)))
            for mode, correction, pilot_info in options:
                pos, neg = correction if mode == "pilot" else (correction, correction)
                base_pos, base_neg = pos(unmarked), neg(unmarked)
                prepared = [Detector(blocks(np.where(mask, field - base, 0)), blocks(mask))
                            for field, base in ((actual, base_pos), (negative, base_neg))]
                modes[(name.rstrip("_"), mode)] = [
                    pos, neg, base_pos, base_neg, prepared, [], [], fit_ms + (perf_counter()-start)*1000,
                    pilot_info]
        for index, key in enumerate(sessions + [f"null-{i}" for i in range(NULLS)]):
            start = perf_counter()
            if variant == "v5":
                encoded = luma(read(folder / f"{key}.png"))
            else:
                domain = "NULL_V6" if index >= len(sessions) else "candidate"
                mark = watermark(reference.shape, page, variant, key, domain)
                encoded = encode(reference, mark, amplitude, texture, pilot_signal)
            encode_ms = (perf_counter()-start)*1000
            for item in modes.values():
                start = perf_counter()
                pos, neg, base_pos, base_neg, detectors, positive, negatives, *_ = item
                expected = blocks(pos(encoded)-base_pos)
                positive.append(score([detectors[0].terms(expected)]))
                projected = expected if neg is pos else blocks(neg(encoded)-base_neg)
                item[7] += encode_ms + (perf_counter()-start)*1000
                negatives.append(score([detectors[1].terms(projected)]))
        for (detector, sync), (_, _, _, _, _, pos, neg, ms, pilot_info) in modes.items():
            positive = report(sessions, pos, truth)
            negative_report = report(sessions, neg, None)
            row = dict(**entry, encoder=variant, detector=detector, sync=sync, durationMs=ms, setupMs=prep_ms,
                       psnr=measured_quality[0], ssim=measured_quality[1], v5Psnr=target[0], v5Ssim=target[1],
                       qualityMatched=valid_quality, pilotInfo=pilot_info,
                       positive={k: v for k, v in positive.items() if k != "truth"}, negative=negative_report)
            print(json.dumps(row, allow_nan=False), file=out, flush=True)
        print(f"Completed replay {entry['case']} p{page} {variant}", flush=True)


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("manifest", type=Path)
    parser.add_argument("output", type=Path)
    parser.add_argument("--bands-only", action="store_true")
    parser.add_argument("--encoders", nargs="+", choices=ENCODERS, default=ENCODERS)
    args = parser.parse_args()
    cases = json.loads(args.manifest.read_text(encoding="utf-8-sig"))
    cv2.setNumThreads(1)
    with args.output.open("x", encoding="utf8") as out:
        for entry in cases:
            if args.bands_only:
                reference, observed, mask, _, folder = load_case(entry)
                encoded = luma(read(folder / f"{entry['truth']}.png"))
                print(json.dumps(dict(**entry, bands=band_transfer(reference, observed, encoded, mask)),
                                 allow_nan=False), file=out, flush=True)
            else:
                compare(entry, out, args.encoders)


if __name__ == "__main__":
    main()
