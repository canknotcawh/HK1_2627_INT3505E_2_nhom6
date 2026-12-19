#!/usr/bin/env python3
"""Build an endpoint coverage matrix from runtime OpenAPI, live audit records and test sources."""
import json
import re
from pathlib import Path

ROOT = Path(__file__).resolve().parents[3]
OUT = ROOT / "docs/qa/api-audit-d2287ef"
SPEC = json.loads((OUT / "runtime-openapi.json").read_text(encoding="utf-8"))


def operations(spec):
    ops = []
    for path, item in spec["paths"].items():
        for method in ("get", "post", "put", "patch", "delete"):
            if method in item:
                ops.append((method.upper(), path, item[method].get("operationId", "")))
    return sorted(ops, key=lambda x: (x[1], x[0]))


def template_regex(path):
    parts = re.split(r"(\{[^}]+\})", path)
    pattern = ""
    for part in parts:
        if not part:
            continue
        if part.startswith("{"):
            pattern += r"[^/]+"
        else:
            pattern += re.escape(part)
    return re.compile("^" + pattern + "/?$")


OPS = operations(SPEC)
COMPILED = [(m, p, o, template_regex(p)) for m, p, o in OPS]

# Live evidence from sanitized request log
live = {}
for line in (OUT / "live-requests-responses.jsonl").read_text(encoding="utf-8").splitlines():
    if not line.strip():
        continue
    rec = json.loads(line)
    method = rec["request"]["method"].upper()
    path = rec["request"]["path"].split("?", 1)[0]
    for m, p, o, rx in COMPILED:
        if m == method and rx.match(path):
            live.setdefault((m, p), []).append(rec["id"])
            break

# Static references in existing test code (not proof of execution)
sources = []
for pat in ("docs/qa/tools/api_qa.sh", "automation_test/tests/*.ts", "e2e/tests/*.ts",
            "backend/src/lms/src/test/java/**/*.java"):
    sources.extend(ROOT.glob(pat))
string_re = re.compile(r"(/api/v1/[A-Za-z0-9_\-{}$./:]+)")
refs = {}
for src in sources:
    if not src.is_file():
        continue
    text = src.read_text(encoding="utf-8", errors="replace")
    rel = str(src.relative_to(ROOT))
    for raw in string_re.findall(text):
        path = raw.rstrip(".,;')`\"")
        # Drop query fragments if any
        path = path.split("?", 1)[0]
        for m, p, o, rx in COMPILED:
            if rx.match(path):
                refs.setdefault((m, p), set()).add(rel)

rows = []
counts = {"LIVE": 0, "TEST_REF_ONLY": 0, "NOT_COVERED": 0}
for m, p, o in OPS:
    live_ids = sorted(set(live.get((m, p), [])))
    test_refs = sorted(refs.get((m, p), set()))
    if live_ids:
        status = "COVERED_LIVE"
    elif test_refs:
        status = "TEST_REF_ONLY"
    else:
        status = "NOT_COVERED"
    if live_ids:
        counts["LIVE"] += 1
    elif test_refs:
        counts["TEST_REF_ONLY"] += 1
    else:
        counts["NOT_COVERED"] += 1
    rows.append({"method": m, "path": p, "operationId": o, "status": status,
                 "liveChecks": live_ids, "testReferences": test_refs})

(OUT / "matrix-endpoints.json").write_text(json.dumps({
    "source": "runtime /v3/api-docs vs docs/api/openapi.json (103 operations matched)",
    "counts": counts, "operations": rows}, ensure_ascii=False, indent=2), encoding="utf-8")

with (OUT / "matrix-endpoints.md").open("w", encoding="utf-8") as f:
    f.write("# Ma trận coverage endpoint — commit d2287ef\n\n")
    f.write(f"- Tổng operation OpenAPI: {len(rows)}\n")
    f.write(f"- Có request thực tế trong lần audit này (COVERED_LIVE): {counts['LIVE']}\n")
    f.write(f"- Chỉ có tham chiếu trong mã kiểm thử, chưa chạy lại (TEST_REF_ONLY): {counts['TEST_REF_ONLY']}\n")
    f.write(f"- Không có bằng chứng request hoặc test (NOT_COVERED): {counts['NOT_COVERED']}\n\n")
    f.write("Ghi chú: `TEST_REF_ONLY` chỉ là tham chiếu tĩnh trong mã kiểm thử hiện có; không được tính là đã kiểm thử trong lần chạy này. `COVERED_LIVE` là các request thật đã chạy và lưu trong `live-requests-responses.jsonl`.\n\n")
    f.write("| Method | Path | Operation | Trạng thái | Check live | Tham chiếu test |\n|---|---|---|---|---|---|\n")
    for r in rows:
        refs_text = "<br>".join(f"`{x}`" for x in r["testReferences"][:3])
        if len(r["testReferences"]) > 3:
            refs_text += f" (+{len(r['testReferences']) - 3})"
        f.write(f"| {r['method']} | `{r['path']}` | `{r['operationId']}` | {r['status']} | {', '.join(r['liveChecks'])} | {refs_text} |\n")

print(counts)
