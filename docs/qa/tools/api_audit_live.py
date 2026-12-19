#!/usr/bin/env python3
"""Live API audit for LMS test environment.

Runs real HTTP requests against a test backend only (BASE_URL must be local/test),
saves sanitized request/response evidence and a result matrix.

Usage:
  BASE_URL=http://127.0.0.1:8180 \
  DB_HOST=127.0.0.1 DB_PORT=5432 DB_NAME=lms_test DB_USER=lms_test DB_PASSWORD=lms_test \
  MAIL_LOG=/tmp/lms-mail.log OUT_DIR=docs/qa/api-audit-d2287ef \
  python3 docs/qa/tools/api_audit_live.py
"""
import json
import os
import re
import subprocess
import time
import urllib.error
import urllib.request
import uuid
from pathlib import Path

BASE = os.environ.get("BASE_URL", "http://127.0.0.1:8180").rstrip("/")
OUT = Path(os.environ.get("OUT_DIR", "docs/qa/api-audit-d2287ef"))
MAIL_LOG = Path(os.environ.get("MAIL_LOG", "/tmp/lms-mail.log"))
DB_ENV = {
    "PGPASSWORD": os.environ.get("DB_PASSWORD", "lms_test"),
    "PGHOST": os.environ.get("DB_HOST", "127.0.0.1"),
    "PGPORT": os.environ.get("DB_PORT", "5432"),
    "PGDATABASE": os.environ.get("DB_NAME", "lms_test"),
    "PGUSER": os.environ.get("DB_USER", "lms_test"),
}
RUN = uuid.uuid4().hex[:8]
PASSWORD = "Str0ng!Passw0rd#2026"

results = []
records = []


def sanitize(value):
    if isinstance(value, dict):
        out = {}
        for k, v in value.items():
            lk = k.lower()
            if lk in {"password", "newpassword", "currentpassword", "accesstoken", "refreshtoken", "token", "authorization"}:
                out[k] = "[REDACTED]"
            elif lk == "code" and isinstance(v, str) and re.fullmatch(r"[0-9]{6}", v):
                out[k] = "[REDACTED]"
            elif lk == "email" and isinstance(v, str):
                name, _, domain = v.partition("@")
                out[k] = (name[:2] + "***@" + domain) if domain else "[REDACTED]"
            else:
                out[k] = sanitize(v)
    elif isinstance(value, list):
        out = [sanitize(v) for v in value]
    else:
        if isinstance(value, str):
            value = re.sub(r"Bearer\s+[A-Za-z0-9._\-]+", "Bearer [REDACTED]", value)
            value = re.sub(r"[\w.+\-]+@[\w.\-]+\.[A-Za-z]{2,}", lambda m: m.group(0)[:2] + "***@" + m.group(0).split("@", 1)[1], value)
        return value
    return out


def request(method, path, token=None, body=None, multipart=None, content_type=None):
    url = BASE + path
    headers = {}
    data = None
    if token:
        headers["Authorization"] = "Bearer " + token
    if body is not None:
        data = json.dumps(body).encode()
        headers["Content-Type"] = content_type or "application/json"
    elif multipart is not None:
        boundary = "----audit" + uuid.uuid4().hex
        chunks = []
        for name, value in multipart.items():
            if isinstance(value, tuple):
                filename, mime, content = value
                chunks.append(f"--{boundary}\r\nContent-Disposition: form-data; name=\"{name}\"; filename=\"{filename}\"\r\nContent-Type: {mime}\r\n\r\n".encode() + content + b"\r\n")
            else:
                chunks.append(f"--{boundary}\r\nContent-Disposition: form-data; name=\"{name}\"\r\n\r\n{value}\r\n".encode())
        chunks.append(f"--{boundary}--\r\n".encode())
        data = b"".join(chunks)
        headers["Content-Type"] = "multipart/form-data; boundary=" + boundary
    req = urllib.request.Request(url, data=data, method=method, headers=headers)
    try:
        with urllib.request.urlopen(req, timeout=30) as resp:
            raw = resp.read()
            status = resp.status
            ctype = resp.headers.get("Content-Type", "")
    except urllib.error.HTTPError as e:
        raw = e.read()
        status = e.code
        ctype = e.headers.get("Content-Type", "")
    parsed = None
    if raw and "json" in (ctype or ""):
        try:
            parsed = json.loads(raw.decode())
        except Exception:
            parsed = None
    elif raw and len(raw) < 2000:
        try:
            parsed = raw.decode()
        except Exception:
            parsed = None
    return status, parsed, raw


def record(check_id, area, method, path, token, body, multipart, status, parsed):
    part_repr = None
    if multipart is not None:
        part_repr = {}
        for k, v in multipart.items():
            part_repr[k] = ({"filename": v[0], "contentType": v[1], "bytes": len(v[2])} if isinstance(v, tuple) else v)
    req_repr = {"method": method, "path": path, "auth": bool(token), "body": body if body is not None else part_repr}
    resp_repr = parsed
    if isinstance(resp_repr, str) and len(resp_repr) > 500:
        resp_repr = resp_repr[:500] + "...[truncated]"
    if isinstance(resp_repr, (dict, list)):
        text = json.dumps(resp_repr, ensure_ascii=False)
        if len(text) > 1500:
            resp_repr = {"_truncated": text[:1500] + "...[truncated]"}
    records.append({
        "id": check_id, "area": area,
        "request": sanitize(req_repr),
        "status": status,
        "response": sanitize(resp_repr),
    })


def check(check_id, area, method, path, expected_status, token=None, body=None, multipart=None, code=None, extra=None):
    status, parsed, _ = request(method, path, token, body, multipart)
    record(check_id, area, method, path, token, body, multipart, status, parsed)
    ok = status == expected_status
    note = ""
    if ok and code is not None:
        actual_code = parsed.get("code") if isinstance(parsed, dict) else None
        if actual_code != code:
            ok = False
            note = f"expected error code {code}, got {actual_code}"
    if ok and extra is not None:
        try:
            if not extra(parsed):
                ok = False
                note = "extra assertion failed"
        except Exception as e:
            ok = False
            note = f"extra assertion error: {e}"
    results.append({"id": check_id, "area": area, "method": method, "path": path, "expectedStatus": expected_status,
                    "actualStatus": status, "expectedCode": code,
                    "actualCode": parsed.get("code") if isinstance(parsed, dict) else None,
                    "result": "PASS" if ok else "FAIL", "note": note})
    print(f"{'PASS' if ok else 'FAIL'} {check_id} {method} {path} -> {status} {note}")
    return status, parsed


def psql(sql):
    return subprocess.run(["psql", "-tA", "-c", sql], env=dict(os.environ, **DB_ENV), capture_output=True, text=True, check=True).stdout.strip()


def otp_for(email):
    for _ in range(20):
        if MAIL_LOG.exists():
            text = MAIL_LOG.read_text(encoding="utf-8", errors="replace")
            messages = text.split("===== MESSAGE =====")
            for msg in reversed(messages):
                if email in msg:
                    codes = re.findall(r"(?<![0-9])([0-9]{6})(?![0-9])", msg)
                    if codes:
                        return codes[0]
        time.sleep(0.5)
    raise RuntimeError("OTP not found for " + email)


def main():
    OUT.mkdir(parents=True, exist_ok=True)
    reader_email = f"audit-reader-{RUN}@example.test"
    admin_email = f"audit-admin-{RUN}@example.test"

    check("A01", "public catalog", "GET", "/api/v1/public/categories", 200)
    check("A02", "public catalog", "GET", "/api/v1/public/books?page=0&size=2", 200, extra=lambda r: "content" in r and "totalElements" in r and r.get("size") == 2)
    check("A03", "pagination/validation", "GET", "/api/v1/public/books?page=-1&size=0", 400, code="VALIDATION_FAILED")
    check("A03b", "pagination", "GET", "/api/v1/public/books?size=5000", 200, extra=lambda r: r.get("size") == 2000)
    check("A04", "not found", "GET", "/api/v1/public/books/00000000-0000-0000-0000-000000000000", 404, code="BOOK_NOT_FOUND")
    check("A05", "input validation", "GET", "/api/v1/public/books/not-a-uuid", 400, code="VALIDATION_FAILED")

    check("B01", "auth validation", "POST", "/api/v1/public/auth/register", 400, body={"email": "bad", "password": PASSWORD, "fullName": "Audit"}, code="VALIDATION_FAILED")
    check("B02", "auth validation", "POST", "/api/v1/public/auth/register", 400, body={"email": reader_email, "password": "weak", "fullName": "Audit"}, code="VALIDATION_FAILED")
    check("B03", "auth flow", "POST", "/api/v1/public/auth/register", 200, body={"email": reader_email, "password": PASSWORD, "fullName": "Audit Reader"})
    check("B04", "auth flow", "POST", "/api/v1/public/auth/email-verification/confirm", 400, body={"email": reader_email, "code": "000000"}, code="EMAIL_VERIFICATION_INVALID")
    code = otp_for(reader_email)
    check("B05", "auth flow", "POST", "/api/v1/public/auth/email-verification/confirm", 200, body={"email": reader_email, "code": code})
    check("B06", "auth flow", "POST", "/api/v1/public/auth/login", 401, body={"email": reader_email, "password": "Wrong!Passw0rd#2026"}, code="UNAUTHORIZED")
    _, login = check("B07", "auth flow", "POST", "/api/v1/public/auth/login", 200, body={"email": reader_email, "password": PASSWORD}, extra=lambda r: "accessToken" in r and "refreshToken" in r)
    token = login["accessToken"]
    refresh = login["refreshToken"]

    check("C01", "access control", "GET", "/api/v1/users/me", 401, code="UNAUTHORIZED")
    check("C02", "profile", "GET", "/api/v1/users/me", 200, token=token)
    check("C03", "input validation", "PATCH", "/api/v1/users/me", 400, token=token, body={"fullName": "   "}, code="VALIDATION_FAILED")
    check("C04", "pagination/validation", "GET", "/api/v1/users/me/loans?status=BOGUS", 400, token=token, code="VALIDATION_FAILED", extra=lambda r: "fieldErrors" in r)
    check("C05", "pagination", "GET", "/api/v1/users/me/loans?page=0&size=5", 200, token=token, extra=lambda r: "content" in r)
    check("C06", "not found", "POST", "/api/v1/users/me/loans", 404, token=token, body={"bookId": "00000000-0000-0000-0000-000000000000"}, code="BOOK_NOT_FOUND")
    check("C07", "input validation", "POST", "/api/v1/users/me/loans", 400, token=token, body={"bookId": "not-a-uuid"}, code="VALIDATION_FAILED")
    check("C08", "not found", "DELETE", f"/api/v1/users/me/reviews/{uuid.uuid4()}", 404, token=token, code="REVIEW_NOT_FOUND")
    check("C09", "not found", "GET", "/api/v1/users/me/books/00000000-0000-0000-0000-000000000000/reading-access", 404, token=token, code="BOOK_NOT_FOUND")

    check("D01", "auth flow (admin)", "POST", "/api/v1/public/auth/register", 200, body={"email": admin_email, "password": PASSWORD, "fullName": "Audit Admin"})
    code = otp_for(admin_email)
    check("D02", "auth flow (admin)", "POST", "/api/v1/public/auth/email-verification/confirm", 200, body={"email": admin_email, "code": code})
    _, alogin = check("D03", "auth flow (admin)", "POST", "/api/v1/public/auth/login", 200, body={"email": admin_email, "password": PASSWORD})
    psql(f"UPDATE app_user SET role='ADMIN' WHERE email='{admin_email}';")
    atoken = alogin["accessToken"]

    check("E01", "access control", "GET", "/api/v1/admin/users", 403, token=token, code="FORBIDDEN")
    check("E02", "admin pagination", "GET", "/api/v1/admin/users?page=0&size=5", 200, token=atoken, extra=lambda r: "content" in r)
    check("E03", "not found", "GET", f"/api/v1/admin/users/{uuid.uuid4()}", 404, token=atoken, code="USER_NOT_FOUND")
    check("E04", "not found", "PATCH", f"/api/v1/admin/users/{uuid.uuid4()}", 404, token=atoken, body={"status": "SUSPENDED"}, code="USER_NOT_FOUND")
    check("E05", "input validation", "POST", "/api/v1/admin/categories", 400, token=atoken, body={"name": "   "}, code="VALIDATION_FAILED")
    cat_name = "Audit Cat " + RUN
    _, cat = check("E06", "business flow", "POST", "/api/v1/admin/categories", 201, token=atoken, body={"name": cat_name})
    check("E07", "business flow", "POST", "/api/v1/admin/categories", 409, token=atoken, body={"name": cat_name}, code="CATEGORY_ALREADY_EXISTS")
    check("E08", "input validation", "POST", "/api/v1/admin/books", 400, token=atoken, body={"title": "", "totalCopies": 1}, code="VALIDATION_FAILED")
    title = "Audit Book " + RUN
    _, book = check("E09", "business flow", "POST", "/api/v1/admin/books", 201, token=atoken, body={"title": title, "totalCopies": 1}, extra=lambda r: "id" in r)
    book_id = book["id"]
    check("E10", "pagination", "GET", "/api/v1/admin/books?page=0&size=1", 200, token=atoken, extra=lambda r: r.get("size") == 1)
    check("E11", "not found", "GET", f"/api/v1/admin/loans/{uuid.uuid4()}", 404, token=atoken, code="LOAN_NOT_FOUND")
    check("F00", "access control", "POST", f"/api/v1/users/me/books/{book_id}/reading-links", 403, token=token, body={"purpose": "READ"}, code="LOAN_REQUIRED")

    _, loan = check("F01", "business flow", "POST", "/api/v1/users/me/loans", 201, token=token, body={"bookId": book_id}, extra=lambda r: r.get("status") in {"ACTIVE", "BORROWED"})
    loan_id = loan["id"]
    check("F02", "business flow", "POST", "/api/v1/users/me/loans", 409, token=token, body={"bookId": book_id}, code="LOAN_ALREADY_OPEN")
    check("F02b", "business flow", "POST", f"/api/v1/users/me/books/{book_id}/reading-links", 409, token=token, body={"purpose": "READ"}, code="BOOK_FILE_NOT_AVAILABLE")
    check("F02c", "input validation", "POST", f"/api/v1/users/me/books/{book_id}/reading-links", 400, token=token, body={"purpose": "BOGUS"}, code="VALIDATION_FAILED")
    check("F03", "business flow", "PUT", f"/api/v1/users/me/loans/{loan_id}/return-request", 200, token=token, extra=lambda r: r.get("status") == "PENDING_RETURN")
    check("F04", "business flow", "DELETE", f"/api/v1/admin/loans/{loan_id}/return-request", 200, token=atoken, extra=lambda r: r.get("status") in {"ACTIVE", "BORROWED"})
    check("F05", "business flow", "PUT", f"/api/v1/users/me/loans/{loan_id}/return-request", 200, token=token)
    check("F06", "business flow", "PATCH", f"/api/v1/admin/loans/{loan_id}", 200, token=atoken, body={"status": "RETURNED"}, extra=lambda r: r.get("status") == "RETURNED")
    check("F07", "business flow", "PATCH", f"/api/v1/admin/loans/{loan_id}", 409, token=atoken, body={"status": "RETURNED"}, code="LOAN_ALREADY_CLOSED")
    check("F09", "business flow", "POST", "/api/v1/users/me/reviews", 201, token=token, body={"bookId": book_id, "rating": 5, "comment": "Audit review"}, extra=lambda r: "id" in r)
    check("F10", "validation", "POST", "/api/v1/users/me/reviews", 400, token=token, body={"bookId": book_id, "rating": 9, "comment": "bad"}, code="VALIDATION_FAILED")
    check("F11", "public reviews", "GET", f"/api/v1/public/books/{book_id}/reviews", 200, extra=lambda r: "content" in r)
    check("F12", "public reviews", "GET", f"/api/v1/public/books/{book_id}/reviews/stats", 200)

    check("G01", "not found", "GET", f"/api/v1/admin/complaints/{uuid.uuid4()}", 404, token=atoken)
    _, comp = check("G02", "public complaint", "POST", "/api/v1/public/complaints", 201, multipart={
        "email": reader_email, "fullName": "Audit Reader", "reason": "FOUND_ONLINE",
        "bookId": book_id, "description": "audit", "image": ("tiny.png", "image/png", b"\x89PNG\r\n\x1a\n" + b"0" * 32)},
        extra=lambda r: "code" in r)
    ccode = comp.get("code") if isinstance(comp, dict) else None
    if ccode:
        check("G03", "public complaint", "GET", f"/api/v1/public/complaints/{ccode}?email={reader_email}", 200)
        check("G04", "public complaint", "GET", f"/api/v1/public/complaints/{ccode}?email=other-{reader_email}", 404)
    check("G05", "public complaint validation", "POST", "/api/v1/public/complaints", 400, multipart={
        "email": "bad", "fullName": "Audit", "reason": "COPYRIGHT",
        "image": ("tiny.png", "image/png", b"\x89PNG\r\n\x1a\n" + b"0" * 32)})

    check("H01", "auth flow", "POST", "/api/v1/public/auth/logout", 204, body={"refreshToken": refresh})
    check("H02", "auth flow", "POST", "/api/v1/public/auth/refresh", 401, body={"refreshToken": refresh}, code="UNAUTHORIZED")

    OUT.joinpath("live-requests-responses.jsonl").write_text(
        "\n".join(json.dumps(r, ensure_ascii=False) for r in records) + "\n", encoding="utf-8")
    OUT.joinpath("matrix.json").write_text(json.dumps(results, ensure_ascii=False, indent=2), encoding="utf-8")
    passed = sum(1 for r in results if r["result"] == "PASS")
    failed = len(results) - passed
    print(f"TOTAL={len(results)} PASS={passed} FAIL={failed}")
    if failed:
        raise SystemExit(1)


if __name__ == "__main__":
    main()
