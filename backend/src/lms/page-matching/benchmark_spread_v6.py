"""Block DCT and camera modeling helpers for V6."""
import hashlib
import hmac
import json
from time import perf_counter

import cv2
import numpy as np

from benchmark_camera_local import camera, fit_geometry, fit_regions, maps
from benchmark_camera_template import apply_camera, fit_camera

SIZE = 32
BANDS = ((1, 2), (2, 1), (3, 2), (2, 3), (3, 3), (1, 4), (4, 1), (4, 3))
QUALITY_TARGET = (56.3, 0.9977)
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
        carrier = mark * texture + pilot_signal
        image = np.empty_like(reference)
        low, high = 0., 8.
        for _ in range(13):
            amplitude = (low + high) / 2
            # Reuse one raster across the binary search. Saturating round-to-even is
            # the same operation as encode(); the published page still uses encode().
            np.multiply(carrier, amplitude, out=image)
            np.add(image, reference, out=image)
            np.clip(image, 0, 255, out=image)
            np.rint(image, out=image)
            mse = cv2.norm(image, reference, cv2.NORM_L2SQR) / image.size
            psnr = 10*np.log10(255**2/max(mse, 1e-12))
            if abs(psnr - target[0]) < 1e-4:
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


def models(reference, observed, mask, *, reuse_buffers=False):
    start = perf_counter()
    model = fit_camera(reference, observed, mask)
    global_ms = (perf_counter() - start) * 1000
    global_camera = lambda image: apply_camera(image, model)
    coords = maps(fit_geometry(reference, observed, mask, model, local=True), reference.shape)
    blur, light = fit_regions(reference, observed, mask, model, coords)
    if reuse_buffers:
        from v6_fingerprint_buffers import CameraBuffers
        local_camera = CameraBuffers(reference.shape, model, coords, blur, light, mask)
    else:
        local_camera = lambda image: camera(image, model, coords, blur, light)
    return dict(global_=(global_camera, global_ms), local=(local_camera, (perf_counter()-start)*1000))
