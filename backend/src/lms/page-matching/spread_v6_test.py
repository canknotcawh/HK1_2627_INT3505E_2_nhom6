"""Standalone test issuance and direct capture detection for Block-DCT V6.

No application routes or production issuance modes are registered. The catalog
maps page numbers to reference, v5Templates and sessions (12-hex session IDs).
Use the compiled V6PreviewQr adapter on the application runtime classpath.
"""
import argparse
import base64
import hashlib
import json
import os
import re
import subprocess
import tempfile
import urllib.error
import urllib.parse
import urllib.request
from pathlib import Path
from time import perf_counter

import cv2
import numpy as np

from benchmark_camera_alignment import PageCatalog
from benchmark_camera_template import NULLS, Detector, blocks, luma, read, report, score, write
from benchmark_spread_v6 import calibrate, encode, models, quality, watermark


def read_json(path):
    return json.loads(Path(path).read_text(encoding="utf-8-sig"))


def qr(classpath, *args):
    return subprocess.run(["java", "-cp", classpath, "com.soa.gr6.lms.service.imple.V6PreviewQr",
                           *map(str, args)], check=True, capture_output=True, text=True).stdout.strip()


def chroma_preserving(base, reference, encoded):
    residual = np.rint(encoded - reference).astype(np.int16)
    return np.clip(base[..., :3].astype(np.int16) + residual[..., None], 0, 255).astype(np.uint8)


def issue(args):
    key = test_key()
    catalog = read_json(args.catalog)
    args.output.mkdir(parents=True, exist_ok=False)
    registry = {}
    for page, meta in catalog.items():
        if not page.isdecimal() or int(page) <= 0:
            raise ValueError("Catalog keys must be positive page numbers")
        sessions = meta["sessions"]
        if len(sessions) < 2 or len(sessions) != len(set(sessions)) or any(
                not re.fullmatch(r"[0-9a-f]{12}", value) for value in sessions):
            raise ValueError("Provide at least two distinct issued-format session IDs per page")
        base = read(Path(meta["reference"]))[..., :3]
        reference = luma(base)
        context = f"{hashlib.sha256(base.tobytes()).hexdigest()}:{page}"
        folder = args.output / page
        folder.mkdir()
        write(folder / "reference.png", base)
        config = {}
        target = quality(reference, luma(read(Path(meta["v5Templates"]) / f"{sessions[0]}.png")))
        calibration = watermark(reference.shape, context, "dct", "quality", "calibration", key)
        amplitude, texture = calibrate(reference, calibration, target, 0)
        np.save(folder / "texture.npy", texture)
        for session in sessions:
            previous = read(Path(meta["v5Templates"]) / f"{session}.png")
            mark = watermark(reference.shape, context, "dct", session, key=key)
            body = chroma_preserving(base, reference, encode(reference, mark, amplitude, texture, 0))
            with tempfile.TemporaryDirectory(dir=folder) as temporary:
                intermediate = Path(temporary) / "body.png"
                levels = {}
                for version, image in (("v5", previous), ("v6", body)):
                    write(intermediate, image)
                    file = folder / f"{version}-{session}.png"
                    qr(args.classpath, "mark", intermediate, file, session, page)
                    levels[version] = quality(reference, luma(read(file)))
                psnr_delta = levels["v6"][0] - levels["v5"][0]
                ssim_delta = levels["v6"][1] - levels["v5"][1]
                config[session] = dict(quality=levels, deltaPsnr=psnr_delta, deltaSsim=ssim_delta,
                                       qualityMatched=abs(psnr_delta) <= .2 and abs(ssim_delta) <= .001)
        registry[page] = dict(context=context, documentId=meta.get("documentId"), sessions=sessions,
                              amplitude=amplitude, quality=config, v5Templates=str(Path(meta["v5Templates"]).resolve()))
        print(f"Issued page {page} for {len(sessions)} test sessions", flush=True)
    (args.output / "registry.json").write_text(json.dumps(registry, indent=2), encoding="utf-8")


def test_key():
    key = os.environ.get("APP_BOOK_PREVIEW_V6_TEST_KEY", "").encode()
    if len(key) < 32:
        raise ValueError("Set a dedicated APP_BOOK_PREVIEW_V6_TEST_KEY with at least 32 bytes")
    return key


def worker_alignment(file, registry, url, selected_page=None):
    token = os.environ.get("PAGE_MATCHING_TOKEN")
    if not url or not token:
        return None
    media = "image/png" if file.suffix.lower() == ".png" else "image/jpeg"
    endpoint = url.rstrip("/") + "/align-preview"
    if selected_page and registry[selected_page]["documentId"]:
        endpoint += "?" + urllib.parse.urlencode({
            "documentId": registry[selected_page]["documentId"], "pageNumber": selected_page,
        })
    request = urllib.request.Request(endpoint, file.read_bytes(),
                                     {"Content-Type": media, "X-Page-Matching-Token": token})
    try:
        with urllib.request.urlopen(request, timeout=110) as response:
            result = json.load(response)
    except (OSError, urllib.error.URLError):
        return None
    page = str(result.get("pageNumber"))
    if (result.get("status") != "matched" or page not in registry
            or result.get("documentId") != registry[page]["documentId"]):
        return None
    alignment = result["alignment"]
    if not 0 <= alignment["medianError"] <= 2.5 or not .45 <= alignment["inlierRatio"] <= 1:
        return None

    def png(name):
        data = base64.b64decode(alignment[name], validate=True)
        return cv2.imdecode(np.frombuffer(data, dtype=np.uint8), cv2.IMREAD_UNCHANGED)

    raster, support = png("alignedImagePng"), png("validMaskPng")
    alpha = (raster[..., 3] == 255) if raster.shape[2] == 4 else np.ones(raster.shape[:2], bool)
    visibility = support == 255 if support.ndim == 2 else support[..., -1] == 255
    return dict(page=page, method="worker", medianError=alignment["medianError"],
                inlierRatio=alignment["inlierRatio"]), np.dstack((raster[..., :3], (alpha & visibility).astype(np.uint8)*255))


def fingerprint(args, page, meta, base, aligned, key, truth):
    if base.shape[:2] != aligned.shape[:2]:
        raise ValueError("Aligned raster does not match canonical dimensions")
    start = perf_counter()
    reference = luma(base)
    observed = luma(aligned)
    mask = aligned[..., 3] == 255
    if mask.sum() < 512:
        return dict(status="insufficient_evidence", reason="visibility")
    transform = models(reference, observed, mask)["local"][0]
    baseline = transform(reference)
    detector = Detector(blocks(np.where(mask, observed - baseline, 0)), blocks(mask))
    if np.count_nonzero(detector.weight) < 4 or int(detector.visible[detector.weight > 0].sum()) < 512:
        return dict(status="insufficient_evidence", reason="visibility")
    folder = args.registry / page
    texture = np.load(folder / "texture.npy", allow_pickle=False)
    sessions = meta["sessions"]
    scores = []
    for index, session in enumerate(sessions + [f"null-{i}" for i in range(NULLS)]):
        if args.v5_baseline:
            template = luma(read(Path(meta["v5Templates"]) / f"{session}.png"))
        else:
            domain = "NULL_V6" if index >= len(sessions) else "candidate"
            mark = watermark(reference.shape, meta["context"], "dct", session, domain, key)
            image = chroma_preserving(base, reference, encode(reference, mark, meta["amplitude"], texture, 0))
            template = luma(image)
        expected = blocks(transform(template) - baseline)
        scores.append(score([detector.terms(expected)]))
    result = report(sessions, scores, truth)
    winner = result["top1"]
    passed = (result["nullSamples"] == NULLS and len(result["z"]) == len(sessions)
              and result["z"].get(winner, -np.inf) >= 6 and result["topZMargin"] is not None
              and result["topZMargin"] >= 3)
    return dict(status="above_test_thresholds" if passed else "insufficient_evidence",
                method="v5-local-spatial" if args.v5_baseline else "v6-local-spatial",
                durationMs=(perf_counter()-start)*1000, **result)


def run_trace(args):
    registry = read_json(args.registry / "registry.json")
    key = test_key()
    files = read_json(args.inputs)
    catalog = PageCatalog({page: args.registry / page / "reference.png" for page in registry})
    with args.output.open("x", encoding="utf-8") as output:
        for item in files:
            file = Path(item["path"])
            start = perf_counter()
            result = None
            if not args.fingerprint_only:
                for page, meta in registry.items():
                    reference = read(args.registry / page / "reference.png")
                    height, width = reference.shape[:2]
                    session = qr(args.classpath, "inspect", file, page, width, height, *meta["sessions"])
                    if session:
                        result = dict(status="qr_match", method="qr-v2", top1=session, page=page)
                        break
            if result is None:
                alignment = worker_alignment(file, registry, args.worker_url)
                if alignment is None:
                    recovered = catalog.align(file)
                    if recovered:
                        info, image = recovered
                        alignment = (dict(method="offline-sift", **info), image)
                if alignment is None:
                    result = dict(status="no_match")
                else:
                    info, image = alignment
                    page = info["page"]
                    base = read(args.registry / page / "reference.png")
                    result = dict(page=page, alignment=info, **fingerprint(
                        args, page, registry[page], base, image, key, item.get("truth")))
            row = dict(input=item, elapsedMs=(perf_counter()-start)*1000, **result)
            print(json.dumps(row, allow_nan=False), file=output, flush=True)
            print(file.name, result["status"], result.get("top1"), flush=True)


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    commands = parser.add_subparsers(required=True)
    issuing = commands.add_parser("issue")
    issuing.add_argument("catalog", type=Path)
    issuing.add_argument("output", type=Path)
    issuing.add_argument("classpath")
    issuing.set_defaults(handler=issue)
    tracing = commands.add_parser("trace")
    tracing.add_argument("registry", type=Path)
    tracing.add_argument("inputs", type=Path)
    tracing.add_argument("output", type=Path)
    tracing.add_argument("classpath")
    tracing.add_argument("--worker-url")
    tracing.add_argument("--fingerprint-only", action="store_true")
    tracing.add_argument("--v5-baseline", action="store_true",
                         help="Use cached V5 candidate and null templates with the same spatial detector")
    tracing.set_defaults(handler=run_trace)
    args = parser.parse_args()
    cv2.setNumThreads(1)
    args.handler(args)


if __name__ == "__main__":
    main()
