"""Local subprocess bridge for the authenticated development V6 controller."""
import argparse
import hashlib
import json
import time
from pathlib import Path
from types import SimpleNamespace

import cv2
import numpy as np
from PIL import Image, ImageOps

from benchmark_camera_alignment import PageCatalog
from benchmark_camera_template import luma, read, write
from benchmark_spread_v6 import QUALITY_TARGET, calibrate, encode, watermark
from spread_v6_test import chroma_preserving, fingerprint, read_json, test_key, worker_alignment


def issue(folder, page, session, output, key):
    base = read(folder / "reference.png")
    reference = luma(base)
    config_path = folder / "config.json"
    if config_path.exists():
        config = read_json(config_path)
        texture = np.load(folder / "texture.npy", allow_pickle=False)
    else:
        context = f"{hashlib.sha256(base[..., :3].tobytes()).hexdigest()}:{page}"
        calibration = watermark(reference.shape, context, "dct", "quality", "calibration", key)
        amplitude, texture = calibrate(reference, calibration, QUALITY_TARGET, 0)
        np.save(folder / "texture.npy", texture)
        config = dict(context=context, amplitude=amplitude)
        temporary = config_path.with_suffix(".tmp")
        temporary.write_text(json.dumps(config), encoding="utf-8")
        temporary.replace(config_path)
    mark = watermark(reference.shape, config["context"], "dct", session, key=key)
    write(output, chroma_preserving(base, reference, encode(reference, mark, config["amplitude"], texture, 0)))


def trace(root, page, document, source, output, worker, sessions, key):
    start = time.perf_counter()
    folder = root / page
    config = read_json(folder / "config.json")
    config.update(documentId=document, sessions=sessions)
    alignment = worker_alignment(source, {page: config}, worker if worker != "-" else None, selected_page=page)
    base = read(folder / "reference.png")
    if alignment is None:
        recovered = PageCatalog({page: folder / "reference.png"}, verify_crops=True).align(source)
        if recovered:
            info, image = recovered
            alignment = (dict(method="offline-sift", **info), image)
    result = dict(status="no_match")
    if alignment is not None:
        info, image = alignment
        mask = image[..., 3] == 255
        if mask[3:-3:4, 3:-3:4].sum() >= 64:
            result = fingerprint(SimpleNamespace(registry=root), page, config, base, image, key, None)
        else:
            result = dict(status="insufficient_evidence", reason="visibility")
        matrix = info.pop("sourceToCanonical", None)
        if matrix is not None and mask.any():
            with Image.open(source) as uploaded:
                size = ImageOps.exif_transpose(uploaded).size
            visible = mask.astype(np.uint8)
            projected = cv2.warpPerspective(visible, np.asarray(matrix, dtype=np.float64), size,
                                             flags=cv2.INTER_NEAREST | cv2.WARP_INVERSE_MAP)
            if projected.any():
                def bounds(plane):
                    x, y, width, height = cv2.boundingRect(plane)
                    return dict(x=x, y=y, width=width, height=height)
                result["coverage"] = dict(suspect=bounds(projected), original=bounds(visible))
        result["alignment"] = info
    result["elapsedMs"] = (time.perf_counter() - start) * 1000
    output.write_text(json.dumps(result, allow_nan=False), encoding="utf-8")


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    commands = parser.add_subparsers(dest="action", required=True)
    issuing = commands.add_parser("issue")
    issuing.add_argument("folder", type=Path)
    issuing.add_argument("page")
    issuing.add_argument("session")
    issuing.add_argument("output", type=Path)
    tracing = commands.add_parser("trace")
    tracing.add_argument("root", type=Path)
    tracing.add_argument("page")
    tracing.add_argument("document")
    tracing.add_argument("source", type=Path)
    tracing.add_argument("output", type=Path)
    tracing.add_argument("worker")
    tracing.add_argument("sessions", nargs="*")
    tracing.add_argument("--sessions-file", type=Path)
    locating = commands.add_parser("locate")
    locating.add_argument("catalog", type=Path)
    locating.add_argument("source", type=Path)
    locating.add_argument("output", type=Path)
    args = parser.parse_args()
    cv2.setNumThreads(1)
    if args.action == "locate":
        result = PageCatalog(read_json(args.catalog), verify_crops=True).align(args.source)
        args.output.write_text(json.dumps(result[0] if result else {}), encoding="utf-8")
    elif args.action == "issue":
        issue(args.folder, args.page, args.session, args.output, test_key())
    else:
        sessions = args.sessions_file.read_text(encoding="utf-8").splitlines() if args.sessions_file else args.sessions
        trace(args.root, args.page, args.document, args.source, args.output, args.worker, sessions, test_key())


if __name__ == "__main__":
    main()
