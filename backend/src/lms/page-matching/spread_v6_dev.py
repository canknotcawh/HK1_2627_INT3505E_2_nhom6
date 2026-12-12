"""Local subprocess bridge for the authenticated development V6 controller."""
import argparse
import hashlib
import json
import sys
import traceback
import contextlib
import ctypes
import gc
import os
import time
from pathlib import Path
from types import SimpleNamespace

import cv2
import numpy as np
from PIL import Image, ImageOps

from benchmark_camera_alignment import PageCatalog
from benchmark_camera_template import luma, read, write
from benchmark_spread_v6 import QUALITY_TARGET, calibrate, encode, watermark
from spread_v6_test import chroma_preserving, decode_worker_alignment, fingerprint, read_json, test_key, worker_alignment
from v6_page_cache import PAGE_CACHE

CURRENT_REQUEST_ID = 'oneshot'


def release_memory():
    gc.collect()
    if sys.platform.startswith('linux'):
        trim = getattr(ctypes.CDLL(None), 'malloc_trim', None)
        if trim is not None:
            trim(0)


def prepare(folder, page, key):
    base = read(folder / "reference.png")
    reference = luma(base)
    context = f"{hashlib.sha256(base[..., :3].tobytes()).hexdigest()}:{page}"
    calibration = watermark(reference.shape, context, "dct", "quality", "calibration", key)
    amplitude, texture = calibrate(reference, calibration, QUALITY_TARGET, 0)
    with (folder / "texture.tmp").open("wb") as stream:
        np.save(stream, texture)
    (folder / "texture.tmp").replace(folder / "texture.npy")
    config_path = folder / "config.json"
    temporary = config_path.with_suffix(".tmp")
    temporary.write_text(json.dumps(dict(context=context, amplitude=amplitude)), encoding="utf-8")
    temporary.replace(config_path)


def load_input(folder):
    base = read(folder / "reference.png")
    return base, luma(base), read_json(folder / "config.json"), np.load(folder / "texture.npy", allow_pickle=False)


def prepared_input(folder):
    return PAGE_CACHE.get(folder, load_input)


def issue(folder, page, session, output, key):
    if not (folder / "config.json").is_file() or not (folder / "texture.npy").is_file():
        prepare(folder, page, key)
    base, reference, config, texture = prepared_input(folder)
    mark = watermark(reference.shape, config["context"], "dct", session, key=key)
    pixels = chroma_preserving(base, reference, encode(reference, mark, config["amplitude"], texture, 0))
    if output.suffix == ".bmp":
        ok, encoded = cv2.imencode(".bmp", pixels)
        if not ok:
            raise IOError("Could not encode preview body")
        encoded.tofile(output)
    else:
        write(output, pixels)


def serve(key):
    for line in sys.stdin:
        try:
            folder, page, session, output = json.loads(line)
            issue(Path(folder), page, session, Path(output), key)
            print("OK", flush=True)
        except Exception:
            traceback.print_exc(file=sys.stderr)
            print("ERROR", flush=True)


def trace(root, page, document, source, output, worker, sessions, key, alignment_file=None):
    start = time.perf_counter()
    folder = root / page
    base, reference, config, texture = prepared_input(folder)
    config = dict(config)
    config.update(documentId=document, sessions=sessions)
    loaded = time.perf_counter()
    if alignment_file:
        alignment = decode_worker_alignment(read_json(alignment_file), {page: config})
    else:
        alignment = worker_alignment(source, {page: config}, worker if worker != "-" else None, selected_page=page)
    if alignment is None or alignment[1].shape[:2] != base.shape[:2]:
        alignment = None
        recovered = PageCatalog({page: folder / "reference.png"}, verify_crops=True).align(source)
        if recovered:
            info, image = recovered
            alignment = (dict(method="offline-sift", **info), image)
    aligned = time.perf_counter()
    result = dict(status="no_match")
    if alignment is not None:
        info, image = alignment
        mask = image[..., 3] == 255
        if mask[3:-3:4, 3:-3:4].sum() >= 64:
            result = fingerprint(SimpleNamespace(registry=root), page, config, base, image, key, None,
                                 reference=reference, texture=texture)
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
    print(json.dumps(dict(requestId=CURRENT_REQUEST_ID, stage='trace',
                          loadMs=(loaded-start)*1000, alignmentMs=(aligned-loaded)*1000,
                          fingerprintMs=result.get('durationMs', 0), totalMs=result['elapsedMs'])),
          file=sys.stderr, flush=True)
    output.write_text(json.dumps(result, allow_nan=False), encoding="utf-8")


def parser():
    parser = argparse.ArgumentParser(description=__doc__)
    commands = parser.add_subparsers(dest="action", required=True)
    commands.add_parser("serve")
    commands.add_parser("serve-v6")
    preparing = commands.add_parser("prepare")
    preparing.add_argument("folder", type=Path)
    preparing.add_argument("page")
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
    tracing.add_argument("--alignment-file", type=Path)
    locating = commands.add_parser("locate")
    locating.add_argument("catalog", type=Path)
    locating.add_argument("source", type=Path)
    locating.add_argument("output", type=Path)
    return parser


def execute(args, key):
    cv2.setNumThreads(1)
    if args.action == "locate":
        result = PageCatalog(read_json(args.catalog), verify_crops=True).align(args.source)
        args.output.write_text(json.dumps(result[0] if result else {}), encoding="utf-8")
    elif args.action == "serve":
        serve(key)
    elif args.action == "serve-v6":
        serve_v6(key)
    elif args.action == "prepare":
        prepare(args.folder, args.page, key)
    elif args.action == "issue":
        issue(args.folder, args.page, args.session, args.output, key)
    else:
        sessions = args.sessions_file.read_text(encoding="utf-8").splitlines() if args.sessions_file else args.sessions
        trace(args.root, args.page, args.document, args.source, args.output, args.worker, sessions, key,
              args.alignment_file)


def serve_v6(key):
    global CURRENT_REQUEST_ID
    release_memory()
    for line in sys.stdin:
        request = {}
        start = time.perf_counter()
        try:
            request = json.loads(line)
            CURRENT_REQUEST_ID = request['id']
            budget = int(os.environ.get('V6_MEMORY_BYTES', '0'))
            if budget:
                rss = int(Path('/proc/self/statm').read_text().split()[1]) * os.sysconf('SC_PAGE_SIZE')
                if rss >= budget * .8:
                    PAGE_CACHE.clear()
                    release_memory()
            args = parser().parse_args(request['args'])
            if args.action in ('serve', 'serve-v6'):
                raise ValueError('Recursive worker command')
            with contextlib.redirect_stdout(sys.stderr):
                execute(args, key)
            reply = dict(id=request['id'], ok=True)
        except Exception as error:
            traceback.print_exc(file=sys.stderr)
            reply = dict(id=request.get('id'), ok=False, error=type(error).__name__)
        release_memory()
        reply.update(pid=os.getpid(), cacheBytes=PAGE_CACHE.bytes,
                     cacheHits=PAGE_CACHE.hits, cacheMisses=PAGE_CACHE.misses,
                     workerMs=(time.perf_counter() - start) * 1000)
        print(json.dumps(reply), flush=True)


def main():
    execute(parser().parse_args(), test_key())


if __name__ == "__main__":
    main()
