"""Replay a local fixture directory and emit one JSON row per request."""
import argparse
import json
import mimetypes
import os
import time
import urllib.error
import urllib.parse
import urllib.request
from pathlib import Path
from uuid import uuid4


def request(url, headers, data=None):
    req = urllib.request.Request(url, data=data, headers=headers)
    with urllib.request.urlopen(req, timeout=195) as response:
        return response.status, json.load(response)


def run_one(endpoint, path, mode, labels):
    started = time.monotonic()
    analysis_id = str(uuid4())
    sample = {"file": path.name, "analysisId": analysis_id, "mode": mode}
    headers = {"Content-Type": mimetypes.guess_type(path)[0], "X-Analysis-Id": analysis_id}
    if mode in ("worker", "worker-manual"):
        headers["X-Page-Matching-Token"] = os.environ["PAGE_MATCHING_TOKEN"]
    else:
        headers["Authorization"] = "Bearer " + os.environ["ANALYSIS_BENCHMARK_BEARER"]
        headers["Idempotency-Key"] = analysis_id
    target = labels.get(path.name)
    if target:
        sample["expected"] = target
    if mode in ("manual", "worker-manual"):
        if not target:
            return None
        if mode == "worker-manual":
            query = {"documentId": target["pdfVersion"], "pageNumber": target["pageNumber"]}
        else:
            query = {field: target[field] for field in ("bookId", "pdfVersion", "pageNumber")}
        endpoint += "?" + urllib.parse.urlencode(query)
    try:
        status, payload = request(endpoint, headers, path.read_bytes())
        sample["httpStatus"] = status
        if status == 202:
            sample["postMs"] = round((time.monotonic() - started) * 1000)
            sample["analysisId"] = payload["jobId"]
            while payload["state"] in ("QUEUED", "RUNNING"):
                time.sleep(1.5)
                _, payload = request(endpoint.split("?")[0] + "/" + payload["jobId"], headers)
            sample.update({key: payload.get(key) for key in ("state", "stage", "queueMs", "timingsMs", "errorCode", "cause")})
            payload = payload.get("result") or {}
        sample.update({key: payload.get(key) for key in ("status", "method", "reasonCodes", "matchedSessionId")})
        page = payload.get("pageMatch")
        if mode in ("worker", "worker-manual") and payload.get("documentId"):
            page = {"pdfVersion": payload["documentId"], "pageNumber": payload["pageNumber"],
                    "visibleFraction": (payload.get("alignment") or {}).get("validFraction")}
        if page:
            sample["pageMatch"] = page
        if payload.get("method") == "QR":
            sample["qrPages"] = sorted({item["pageNumber"] for item in payload.get("qrEvidence", [])
                                        if item.get("pageNumber") is not None})
        sample["rankings"] = [{
            "top1": (ranking["candidates"] or [None])[0],
            "top1ZScore": ranking.get("top1ZScore"),
            "nullStatistics": ranking.get("nullStatistics"),
        } for ranking in payload.get("rankings", [])]
    except urllib.error.HTTPError as error:
        sample["httpStatus"] = error.code
        try:
            body = json.load(error)
            sample.update({key: body.get(key) for key in ("code", "stage", "cause")})
        except ValueError:
            pass
    except (OSError, ValueError) as error:
        sample["error"] = type(error).__name__
    sample["elapsedMs"] = round((time.monotonic() - started) * 1000)
    return sample


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("endpoint")
    parser.add_argument("fixtures", type=Path)
    parser.add_argument("--mode", choices=("worker", "worker-manual", "sync", "auto", "manual"), required=True)
    parser.add_argument("--labels", type=Path)
    parser.add_argument("--glob", default="*")
    args = parser.parse_args()
    labels = json.loads(args.labels.read_text(encoding="utf-8")) if args.labels else {}
    for photo in sorted(args.fixtures.glob(args.glob)):
        if photo.suffix.lower() in {".png", ".jpg", ".jpeg"}:
            row = run_one(args.endpoint, photo, args.mode, labels)
            if row is not None:
                print(json.dumps(row), flush=True)
