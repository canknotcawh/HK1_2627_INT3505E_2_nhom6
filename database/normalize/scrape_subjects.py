#!/usr/bin/env python3
"""Fetch the Google Books "about" page for each book in targets.csv.

Slow on purpose: one request every 4-6 s, strictly serial, resumable from
subjects.csv. Aborts instead of hammering when Google starts refusing.

    python3 scrape_subjects.py            # all remaining targets
    python3 scrape_subjects.py --limit 20 # small batch first

Output rows: gg_id, isbn13, status, subject_l1, subject_l2, subjects, http_status, fetched_at
status ok        -> subjects parsed from the page
       no_subject-> page loaded, book simply has no Subjects row
       not_found -> book id no longer exists
       blocked   -> non-200 / not a book page (run aborted)
"""
import argparse
import csv
import html
import random
import re
import sys
import time
import urllib.error
import urllib.request
from datetime import datetime, timezone
from pathlib import Path

HERE = Path(__file__).resolve().parent
TARGETS = HERE / "targets.csv"
OUT = HERE / "subjects.csv"
FIELDS = ["gg_id", "isbn13", "status", "subject_l1", "subject_l2", "subjects", "http_status", "fetched_at"]

# Subject names are not ASCII and the Windows console defaults to cp1252;
# an unencodable print would kill a five-hour run.
for _stream in (sys.stdout, sys.stderr):
    _stream.reconfigure(encoding="utf-8", errors="replace")

URL = "https://books.google.com/books/about/?id={}&hl=en"
HEADERS = {
    "User-Agent": "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 "
                  "(KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36",
    "Accept": "text/html,application/xhtml+xml,application/xml;q=0.9,*/*;q=0.8",
    "Accept-Language": "en-US,en;q=0.9",
}
DELAY = (4.0, 6.0)          # seconds between requests
BACKOFF = [60, 120, 300]     # on a non-200, then give up
MAX_CONSECUTIVE_FAILS = 3

SUBJECT_ROW = re.compile(r'>Subjects</span></td><td class="metadata_value">(.*?)</td></tr>', re.S)
TITLE_SPAN = re.compile(r'<span itemprop="title">(.*?)</span>', re.S)


def parse_subjects(page):
    """Return list of subject paths, e.g. [['Fiction', 'Literary']]."""
    row = SUBJECT_ROW.search(page)
    if not row:
        return []
    paths = []
    for group in row.group(1).split("<br"):
        names = [html.unescape(t).strip() for t in TITLE_SPAN.findall(group)]
        names = [n for n in names if n]
        if names:
            paths.append(names)
    return paths


def fetch(gg_id):
    req = urllib.request.Request(URL.format(gg_id), headers=HEADERS)
    try:
        with urllib.request.urlopen(req, timeout=40) as resp:
            return resp.status, resp.read().decode("utf-8", "replace")
    except urllib.error.HTTPError as exc:
        return exc.code, ""
    except (urllib.error.URLError, TimeoutError, OSError) as exc:
        print(f"    network error: {exc}", file=sys.stderr)
        return 0, ""


def load_done():
    if not OUT.exists():
        return set()
    with OUT.open(newline="", encoding="utf-8") as fh:
        return {row["gg_id"] for row in csv.DictReader(fh)}


def load_targets():
    with TARGETS.open(newline="", encoding="utf-8") as fh:
        return list(csv.DictReader(fh))


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("--limit", type=int, default=0)
    ap.add_argument("--min-delay", type=float, default=DELAY[0])
    ap.add_argument("--max-delay", type=float, default=DELAY[1])
    args = ap.parse_args()

    done = load_done()
    todo = [t for t in load_targets() if t["gg_id"] not in done]
    if args.limit:
        todo = todo[: args.limit]
    print(f"{len(done)} already scraped, {len(todo)} to go", flush=True)
    if not todo:
        return

    new_file = not OUT.exists()
    out = OUT.open("a", newline="", encoding="utf-8")
    writer = csv.DictWriter(out, fieldnames=FIELDS)
    if new_file:
        writer.writeheader()
        out.flush()

    fails = 0
    try:
        for i, target in enumerate(todo, 1):
            gg_id = target["gg_id"]
            status, page = fetch(gg_id)

            ok = status == 200 and "metadata_label" in page
            paths = parse_subjects(page) if ok else []
            if status == 404:
                row_status = "not_found"
            elif not ok:
                row_status = "blocked"
            elif not paths:
                row_status = "no_subject"
            else:
                row_status = "ok"

            writer.writerow({
                "gg_id": gg_id,
                "isbn13": target["isbn13"],
                "status": row_status,
                "subject_l1": paths[0][0] if paths else "",
                "subject_l2": (paths[0][1] if paths and len(paths[0]) > 1 else ""),
                "subjects": " | ".join(" / ".join(p) for p in paths),
                "http_status": status,
                "fetched_at": datetime.now(timezone.utc).isoformat(timespec="seconds"),
            })
            out.flush()
            print(f"[{i}/{len(todo)}] {gg_id} {row_status} "
                  f"{' / '.join(paths[0]) if paths else '-'}", flush=True)

            if row_status == "blocked":
                fails += 1
                if fails >= MAX_CONSECUTIVE_FAILS:
                    print(f"aborting after {fails} bad responses - Google is refusing. "
                          f"Checkpoint kept; re-run later.", file=sys.stderr)
                    return 1
                pause = BACKOFF[min(fails - 1, len(BACKOFF) - 1)]
                print(f"    backing off {pause}s", file=sys.stderr, flush=True)
                time.sleep(pause)
            else:
                fails = 0
                time.sleep(random.uniform(args.min_delay, args.max_delay))
    finally:
        out.close()
    return 0


if __name__ == "__main__":
    sys.exit(main())
