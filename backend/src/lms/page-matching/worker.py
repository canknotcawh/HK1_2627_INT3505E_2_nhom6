import ctypes
import io
import json
import multiprocessing
import os
import resource
import signal
from threading import Condition
from time import monotonic, process_time

import cv2
import numpy as np
from PIL import Image, ImageOps, UnidentifiedImageError

from alignment import encode_png
from index_pdf import connect
from matching import MatchTimeout, Models, identify
from preprocessing import preprocess

MAX_PIXELS = 25_000_000
SEARCH_SIZE = max(32, int(os.getenv("PAGE_MATCHING_SEARCH_SIZE", "1920")))
Image.MAX_IMAGE_PIXELS = MAX_PIXELS


def align_image(args, models, report, deadline):
    endpoint, media_type, data, selection = args
    started = monotonic()
    report("IMAGE_DECODE")
    try:
        with Image.open(io.BytesIO(data)) as uploaded:
            if (uploaded.format != {"image/jpeg": "JPEG", "image/png": "PNG"}[media_type]
                    or uploaded.width * uploaded.height > MAX_PIXELS or min(uploaded.size) < 32
                    or getattr(uploaded, "is_animated", False)):
                raise ValueError("Invalid image")
            source = ImageOps.exif_transpose(uploaded)
            image = source.convert("RGB")
            image.thumbnail((SEARCH_SIZE, SEARCH_SIZE), Image.Resampling.LANCZOS)
    except OSError as error:
        raise ValueError("Invalid image") from error
    report("IMAGE_DECODE", started, originalSize=source.size, searchSize=image.size)
    with connect() as db:
        db.execute("SELECT set_config('statement_timeout', %s, true)",
                   (str(max(1, int((deadline - monotonic()) * 1000))),))
        return identify(db, image, models, alignment_source=source if endpoint != "/identify" else None,
                        preview=endpoint == "/align-preview", selection=selection, report=report, deadline=deadline)


def preview_filter(args, _models, report, _deadline):
    method, suspect_bytes, reference_bytes = args
    report("PREPROCESSING")

    def raster(data):
        with Image.open(io.BytesIO(data)) as image:
            if (image.format != "PNG" or image.mode != "RGBA" or image.width * image.height > 6_000_000
                    or getattr(image, "is_animated", False)):
                raise ValueError("Invalid preview raster")
            return cv2.cvtColor(np.asarray(image), cv2.COLOR_RGBA2BGRA)

    suspect, reference = raster(suspect_bytes), raster(reference_bytes)
    if suspect.shape != reference.shape or not np.array_equal(suspect[:, :, 3], reference[:, :, 3]):
        raise ValueError("Mismatched raster masks")
    mask = suspect[:, :, 3]
    x, y, w, h = cv2.boundingRect(mask)
    if not w or not h:
        raise ValueError("Empty raster")
    if method in ("notch", "wiener") and not np.all(mask[y:y+h, x:x+w] == 255):
        return {"usable": False}
    baseline = reference[:, :, :3].copy()
    return {
        "usable": True,
        "suspectPng": encode_png(preprocess(suspect, baseline, method)),
        "referencePng": encode_png(preprocess(reference, baseline, method, guide=suspect)),
    }


def execute(pipe, supervisor_pid):
    from psycopg.errors import QueryCanceled

    # This worker is deployed in Linux. Tie its lifetime to the Gunicorn worker.
    if ctypes.CDLL(None).prctl(1, signal.SIGKILL, 0, 0, 0) != 0 or os.getppid() != supervisor_pid:
        return
    models = Models()
    try:
        while True:
            operation, args, deadline = pipe.recv()

            def report(stage, started=None, **metrics):
                if started is not None:
                    metrics["durationMs"] = round((monotonic() - started) * 1000)
                pipe.send(("stage", stage, metrics))

            started, cpu = monotonic(), process_time()
            try:
                result = operation(args, models, report, deadline)
                status = 200
            except (MatchTimeout, QueryCanceled):
                status, result = 504, {"code": "TIMEOUT", "cause": "stage_deadline"}
            except (Image.DecompressionBombError, UnidentifiedImageError, ValueError):
                status, result = 422, {"code": "INVALID_IMAGE"}
            except Exception as error:
                status, result = 500, {"code": "PROCESSING_ERROR", "cause": type(error).__name__}
            report("WORKER_TOTAL", started, status=status, cpuMs=round((process_time() - cpu) * 1000),
                   peakRssKiB=resource.getrusage(resource.RUSAGE_SELF).ru_maxrss)
            pipe.send(("result", status, result))
    except (EOFError, BrokenPipeError):
        pass


class Supervisor:
    def __init__(self, inference):
        self.inference = inference
        self.guard = Condition()
        self.active = None
        self.stage = None
        self.cancelled = {}
        self.process = self.pipe = None
        self.context = multiprocessing.get_context("spawn")

    def status(self, analysis_id):
        with self.guard:
            return {"stage": self.stage if self.active == analysis_id else None}

    def cancel(self, analysis_id):
        with self.guard:
            now = monotonic()
            self.cancelled = {key: expiry for key, expiry in self.cancelled.items() if expiry > now}
            self.cancelled[analysis_id] = now + 180
            self.guard.wait_for(lambda: self.active != analysis_id, timeout=1)

    def stop(self):
        if self.process is not None:
            if self.process.is_alive():
                self.process.kill()
            self.process.join()
            self.process.close()
            self.pipe.close()
            self.process = self.pipe = None

    def run(self, analysis_id, budget, operation, args):
        started = monotonic()
        deadline = started + budget
        if not self.inference.acquire(blocking=False):
            return 503, {"code": "PROCESSING_ERROR", "cause": "worker_busy"}
        try:
            with self.guard:
                self.active = analysis_id
                self.stage = "WORKER_START"
                if self.cancelled.get(analysis_id, 0) > started:
                    return 409, {"code": "CANCELLED", "stage": self.stage, "cause": "cancel_requested", "elapsedMs": 0}
            cold = self.process is None
            if self.process is None:
                self.pipe, child = self.context.Pipe()
                self.process = self.context.Process(target=execute, args=(child, os.getpid()), daemon=True)
                self.process.start()
                child.close()
            self.pipe.send((operation, args, deadline))
            while True:
                with self.guard:
                    cancelled = self.cancelled.get(analysis_id, 0) > monotonic()
                    stage = self.stage
                if cancelled or monotonic() >= deadline:
                    code = "CANCELLED" if cancelled else "TIMEOUT"
                    result = {"code": code, "stage": stage, "cause": "cancel_requested" if cancelled else "worker_deadline",
                              "elapsedMs": round((monotonic() - started) * 1000)}
                    self.stop()
                    self.log(analysis_id, stage, result)
                    return (409 if cancelled else 504), result
                if not self.pipe.poll(min(0.05, max(0, deadline - monotonic()))):
                    continue
                kind, value, data = self.pipe.recv()
                if kind == "result":
                    self.log(analysis_id, "WORKER_REQUEST", {"durationMs": round((monotonic() - started) * 1000),
                                                            "status": value, "cold": cold})
                    if value != 200:
                        data.update(stage=stage, elapsedMs=round((monotonic() - started) * 1000))
                        self.log(analysis_id, stage, data)
                    return value, data
                if value != "WORKER_TOTAL" and "durationMs" not in data:
                    if stage == "WORKER_START":
                        self.log(analysis_id, stage, {"durationMs": round((monotonic() - started) * 1000), "cold": cold})
                    with self.guard:
                        self.stage = value
                else:
                    self.log(analysis_id, value, data)
        except (EOFError, BrokenPipeError, OSError):
            self.stop()
            result = {"code": "PROCESSING_ERROR", "cause": "worker_exited", "stage": self.stage,
                      "elapsedMs": round((monotonic() - started) * 1000)}
            self.log(analysis_id, self.stage, result)
            return 502, result
        finally:
            with self.guard:
                self.active = self.stage = None
                self.inference.release()
                self.guard.notify_all()

    @staticmethod
    def log(analysis_id, stage, details):
        print(json.dumps({"analysisId": analysis_id, "stage": stage, **details}), flush=True)
