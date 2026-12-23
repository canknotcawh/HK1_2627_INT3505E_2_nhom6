#!/usr/bin/env python3
"""Kiem tra ma tran truy cap va cac kiem tra bao mat tren backend test local.

Chi dung DB test rieng (DB_NAME) va tai khoan/du lieu test do script nay tao.
Khong cham DB dev `lms`, backend 8080, staging hay production.
Ghi bang chung JSONL vao OUT; in tong hop PASS/FAIL o cuoi.
"""
import base64
import hashlib
import hmac
import json
import os
import struct
import subprocess
import sys
import time
import urllib.error
import urllib.parse
import urllib.request
import uuid
import zlib
from datetime import datetime, timezone

BASE = os.environ.get("BASE_URL", "http://127.0.0.1:8184")
OUT = os.environ.get("OUT", "/tmp/security-evidence.jsonl")
PGHOST = os.environ.get("DB_HOST", "127.0.0.1")
PGPORT = os.environ.get("DB_PORT", "5432")
PGDB = os.environ.get("DB_NAME", "lms_sec_d2287ef")
PGUSER = os.environ.get("DB_USER", "lms_test")
PGPASSWORD = os.environ.get("DB_PASSWORD", "lms_test")
JWT_SECRET = os.environ.get("JWT_SECRET", "ci-only-jwt-secret-at-least-thirty-two-bytes")
PASSWORD = "Secret123!"
TAG = uuid.uuid4().hex[:8]
PASS = 0
FAIL = 0
FINDINGS = []
ERROR_BODIES = []


def record(entry):
    with open(OUT, "a", encoding="utf-8") as f:
        f.write(json.dumps(entry, ensure_ascii=False) + "\n")
    print(json.dumps(entry, ensure_ascii=False)[:600])


def check(cid, category, desc, cond, expected=None, actual=None, severity="info"):
    global PASS, FAIL
    status = "PASS" if cond else "FAIL"
    entry = {"id": cid, "category": category, "desc": desc, "status": status}
    if expected is not None:
        entry["expected"] = expected
    if actual is not None:
        entry["actual"] = actual
    if not cond:
        entry["severity_if_bug"] = severity
        FAIL += 1
    else:
        PASS += 1
    record(entry)
    return cond


def finding(fid, title, severity, evidence, remediation):
    FINDINGS.append({"id": fid, "title": title, "severity": severity,
                     "evidence": evidence, "remediation": remediation})
    record({"id": fid, "category": "finding", "title": title, "severity": severity,
            "evidence": evidence, "remediation": remediation})


def observe(oid, desc, data):
    record({"id": oid, "category": "observation", "desc": desc, "data": data})


def http(method, path, payload=None, headers=None, raw=None, timeout=20, form=False):
    url = path if path.startswith("http") else BASE + path
    hdrs = dict(headers or {})
    data = None
    if raw is not None:
        data = raw
    elif payload is not None:
        if form:
            data = urllib.parse.urlencode(payload).encode("utf-8")
            hdrs.setdefault("Content-Type", "application/x-www-form-urlencoded")
        else:
            data = json.dumps(payload).encode("utf-8")
            hdrs.setdefault("Content-Type", "application/json")
    req = urllib.request.Request(url, data=data, method=method, headers=hdrs)
    try:
        with urllib.request.urlopen(req, timeout=timeout) as resp:
            body = resp.read()
            return resp.status, dict(resp.headers.items()), parse(body), resp.headers
    except urllib.error.HTTPError as e:
        body = e.read()
        return e.code, dict(e.headers.items()), parse(body), e.headers


def parse(body):
    if not body:
        return None
    try:
        return json.loads(body.decode("utf-8"))
    except Exception:
        return body.decode("utf-8", "replace")[:2000]


def hget(headers, name):
    for k, v in (headers or {}).items():
        if k.lower() == name.lower():
            return v
    return None


def sql(query):
    env = dict(os.environ, PGPASSWORD=PGPASSWORD)
    return subprocess.run(["psql", "-h", PGHOST, "-p", PGPORT, "-U", PGUSER, "-d", PGDB,
                           "-v", "ON_ERROR_STOP=1", "-At", "-c", query],
                          env=env, check=True, capture_output=True, text=True).stdout.strip()


def esc(v):
    return v.replace("'", "''")


def auth(token):
    return {"Authorization": "Bearer " + token}


def login(email, password):
    return http("POST", "/api/v1/public/auth/login", {"email": email, "password": password})


def register_and_verify(email, full_name):
    st, _, body, _ = http("POST", "/api/v1/public/auth/register",
                          {"email": email, "password": PASSWORD, "fullName": full_name})
    if st != 200:
        raise RuntimeError("register %s -> %s %s" % (email, st, body))
    sql("update app_user set email_verified = true where email = '%s'" % esc(email))


def token_for(email):
    st, _, body, _ = login(email, PASSWORD)
    if st != 200:
        raise RuntimeError("login %s -> %s %s" % (email, st, body))
    return body["accessToken"], body["refreshToken"], body["user"]


def b64url(data):
    return base64.urlsafe_b64encode(data).rstrip(b"=").decode("ascii")


def mint_jwt(secret, payload, header=None):
    h = b64url(json.dumps(header or {"alg": "HS256", "typ": "JWT"}, separators=(",", ":")).encode())
    p = b64url(json.dumps(payload, separators=(",", ":")).encode())
    sig = hmac.new(secret.encode(), (h + "." + p).encode(), hashlib.sha256).digest()
    return h + "." + p + "." + b64url(sig)


def make_pdf():
    content = b"BT /F1 12 Tf 20 100 Td (Security test) Tj ET"
    objects = [
        b"<< /Type /Catalog /Pages 2 0 R >>",
        b"<< /Type /Pages /Kids [3 0 R] /Count 1 >>",
        b"<< /Type /Page /Parent 2 0 R /MediaBox [0 0 200 200] /Contents 4 0 R /Resources << /Font << /F1 5 0 R >> >> >>",
        b"<< /Length " + str(len(content)).encode() + b" >>\nstream\n" + content + b"\nendstream",
        b"<< /Type /Font /Subtype /Type1 /BaseFont /Helvetica >>",
    ]
    out = b"%PDF-1.4\n"
    offsets = []
    for i, obj in enumerate(objects, 1):
        offsets.append(len(out))
        out += ("%d 0 obj\n" % i).encode() + obj + b"\nendobj\n"
    xref_pos = len(out)
    out += ("xref\n0 %d\n" % (len(objects) + 1)).encode()
    out += b"0000000000 65535 f \n"
    for off in offsets:
        out += ("%010d 00000 n \n" % off).encode()
    out += ("trailer\n<< /Size %d /Root 1 0 R >>\nstartxref\n%d\n%%%%EOF\n"
            % (len(objects) + 1, xref_pos)).encode()
    return out


def make_png():
    sig = b"\x89PNG\r\n\x1a\n"

    def chunk(kind, data):
        return struct.pack(">I", len(data)) + kind + data + struct.pack(">I", zlib.crc32(kind + data) & 0xffffffff)

    ihdr = struct.pack(">IIBBBBB", 1, 1, 8, 2, 0, 0, 0)
    raw = b"\x00\xff\x00\x00"
    return sig + chunk(b"IHDR", ihdr) + chunk(b"IDAT", zlib.compress(raw)) + chunk(b"IEND", b"")


def multipart(fields, files):
    boundary = "----sec" + uuid.uuid4().hex
    parts = []
    for k, v in fields.items():
        parts.append(("--%s\r\nContent-Disposition: form-data; name=\"%s\"\r\n\r\n%s\r\n"
                      % (boundary, k, v)).encode("utf-8"))
    for field, (filename, ctype, data) in files.items():
        parts.append(("--%s\r\nContent-Disposition: form-data; name=\"%s\"; filename=\"%s\"\r\n"
                      "Content-Type: %s\r\n\r\n" % (boundary, field, filename, ctype)).encode("utf-8"))
        parts.append(data)
        parts.append(b"\r\n")
    parts.append(("--%s--\r\n" % boundary).encode("utf-8"))
    return b"".join(parts), "multipart/form-data; boundary=" + boundary


def redact(body):
    if isinstance(body, dict):
        return {k: ("<redacted>" if k in ("accessToken", "refreshToken", "token", "password") else v)
                for k, v in body.items()}
    return body


def main():
    global FAIL
    if os.path.exists(OUT):
        os.remove(OUT)
    record({"event": "start", "at": datetime.now(timezone.utc).isoformat(), "base": BASE,
            "db": PGDB, "tag": TAG})

    # ---------- accounts ----------
    admin_email = "sec-admin-%s@lms.local" % TAG
    owner_email = "sec-owner-%s@lms.local" % TAG
    other_email = "sec-other-%s@lms.local" % TAG
    locked_email = "sec-locked-%s@lms.local" % TAG
    temp_email = "sec-temp-%s@lms.local" % TAG
    for email, name in ((admin_email, "Sec Admin"), (owner_email, "Sec Owner"),
                        (other_email, "Sec Other"), (locked_email, "Sec Locked"),
                        (temp_email, "Sec Temp")):
        register_and_verify(email, name)
    sql("update app_user set role = 'ADMIN' where email = '%s'" % esc(admin_email))
    # Google-only account (no password) for enumeration check
    google_email = "sec-google-%s@lms.local" % TAG
    sql("insert into app_user (id, google_subject, email, full_name, role, status, created_at, updated_at,"
        " bootstrap_admin_granted, email_verified, profile_name_managed)"
        " values ('%s', 'sub-%s', '%s', 'Sec Google', 'USER', 'ACTIVE', now(), now(), false, true, false)"
        % (uuid.uuid4(), TAG, esc(google_email)))
    record({"event": "accounts-created", "emails": [admin_email, owner_email, other_email, locked_email, temp_email]})

    admin_a, admin_r, admin_u = token_for(admin_email)
    owner_a, owner_r, owner_u = token_for(owner_email)
    other_a, other_r, other_u = token_for(other_email)
    locked_a, locked_r, locked_u = token_for(locked_email)
    temp_a, temp_r, temp_u = token_for(temp_email)
    ids = {"admin": admin_u["id"], "owner": owner_u["id"], "other": other_u["id"],
           "locked": locked_u["id"], "temp": temp_u["id"]}

    # ---------- seed book A (loan/return/review) and book B (reading link/stream) ----------
    st, _, book, _ = http("POST", "/api/v1/admin/books", {"title": "Sec Book A %s" % TAG, "totalCopies": 3},
                          auth(admin_a))
    check("M-SETUP-BOOK", "setup", "admin tao sach A", st == 201, 201, st, "high")
    book_a = book["id"]
    st, _, book_b, _ = http("POST", "/api/v1/admin/books", {"title": "Sec Book B %s" % TAG, "totalCopies": 3},
                            auth(admin_a))
    check("M-SETUP-BOOK-B", "setup", "admin tao sach B", st == 201, 201, st, "high")
    book_b = book_b["id"]
    pdf = make_pdf()
    for bid, label in ((book_a, "A"), (book_b, "B")):
        body, ctype = multipart({"kind": "FULL"}, {"file": ("book-%s.pdf" % label, "application/pdf", pdf)})
        st, _, resp, _ = http("POST", "/api/v1/admin/books/%s/files" % bid, raw=body,
                              headers={"Content-Type": ctype, **auth(admin_a)})
        check("M-SETUP-PDF-" + label, "setup", "admin upload PDF hop le cho sach " + label, st == 201, 201,
              {"status": st, "body": resp}, "high")
    # borrow book A by owner
    st, _, loan, _ = http("POST", "/api/v1/users/me/loans", {"bookId": book_a}, auth(owner_a))
    check("M-SETUP-LOAN", "setup", "owner muon sach A", st == 201, 201, st, "high")
    loan_owner = loan["id"]

    # ---------- token checks ----------
    st, _, body, _ = http("GET", "/api/v1/users/me", headers=auth(owner_a))
    check("T-VALID", "token", "access token hop le truy cap /users/me", st == 200 and body["email"] == owner_email,
          200, st)
    for cid, bad, desc in (
            ("T-NONE", None, "khong co token"),
            ("T-MALFORMED", "abc.def.ghi", "token sai dinh dang"),
            ("T-TAMPERED", owner_a[:-2] + ("AA" if owner_a[-2:] != "AA" else "BB"), "token bi sua chu ky"),
            ("T-REFRESH-AS-ACCESS", owner_r, "refresh token dung nhu access token")):
        hdr = {} if bad is None else auth(bad)
        st, _, body, _ = http("GET", "/api/v1/users/me", headers=hdr)
        check(cid, "token", desc + " -> 401", st == 401 and isinstance(body, dict) and body.get("code") == "UNAUTHORIZED",
              401, {"status": st, "code": body.get("code") if isinstance(body, dict) else body})
    now = int(time.time())
    expired = mint_jwt(JWT_SECRET, {"sub": ids["owner"], "email": owner_email, "role": "USER", "typ": "access",
                                    "iat": now - 3600, "exp": now - 60})
    st, _, body, _ = http("GET", "/api/v1/users/me", headers=auth(expired))
    check("T-EXPIRED", "token", "access token het han -> 401", st == 401, 401, st)
    wrong_key = mint_jwt("wrong-secret-key-at-least-32-bytes-long!!",
                         {"sub": ids["owner"], "email": owner_email, "role": "USER", "typ": "access",
                          "iat": now, "exp": now + 600})
    st, _, body, _ = http("GET", "/api/v1/users/me", headers=auth(wrong_key))
    check("T-WRONG-SIGNATURE", "token", "token ky bang khoa khac -> 401", st == 401, 401, st)
    none_token = b64url(b'{"alg":"none","typ":"JWT"}') + "." + b64url(json.dumps(
        {"sub": ids["owner"], "role": "ADMIN", "typ": "access", "exp": now + 600}).encode()) + "."
    st, _, body, _ = http("GET", "/api/v1/users/me", headers=auth(none_token))
    check("T-ALG-NONE", "token", "JWT alg=none -> 401", st == 401, 401, st)
    refresh_as_access = mint_jwt(JWT_SECRET, {"sub": ids["owner"], "email": owner_email, "role": "ADMIN",
                                              "typ": "refresh", "iat": now, "exp": now + 600})
    st, _, body, _ = http("GET", "/api/v1/users/me", headers=auth(refresh_as_access))
    check("T-TYP-WRONG", "token", "JWT typ=refresh ky hop le dung o endpoint access -> 401", st == 401, 401, st)
    st, _, body, _ = http("POST", "/api/v1/public/auth/refresh", {"refreshToken": owner_a})
    check("T-ACCESS-AS-REFRESH", "token", "access token dung o /auth/refresh -> 401", st == 401, 401, st)
    # forged admin claim with valid signature but non-existent subject
    ghost_user = mint_jwt(JWT_SECRET, {"sub": str(uuid.uuid4()), "email": "ghost@lms.local", "role": "ADMIN",
                                       "typ": "access", "iat": now, "exp": now + 600})
    st, _, body, _ = http("GET", "/api/v1/admin/users", headers=auth(ghost_user))
    check("T-GHOST-USER", "token", "token ky hop le nhung sub khong ton tai -> 401", st == 401, 401, st)

    # refresh rotation + reuse detection
    st, _, l1, _ = login(owner_email, PASSWORD)
    r1, a1 = l1["refreshToken"], l1["accessToken"]
    st, _, rot, _ = http("POST", "/api/v1/public/auth/refresh", {"refreshToken": r1})
    check("T-REFRESH-ROTATE", "token", "refresh token hop le duoc xoay cap moi", st == 200 and rot.get("refreshToken") != r1,
          200, st)
    r2 = rot.get("refreshToken")
    a2 = rot.get("accessToken")
    st, _, _, _ = http("GET", "/api/v1/users/me", headers=auth(a2))
    check("T-REFRESH-NEW-ACCESS", "token", "access token moi sau refresh dung duoc", st == 200, 200, st)
    st, _, body, _ = http("POST", "/api/v1/public/auth/refresh", {"refreshToken": r1})
    check("T-REFRESH-REUSE", "token", "dung lai refresh token cu -> 401", st == 401, 401, st)
    st, _, body, _ = http("POST", "/api/v1/public/auth/refresh", {"refreshToken": r2})
    check("T-REFRESH-REUSE-REVOKES-FAMILY", "token",
          "sau khi phat hien reuse, refresh token ke nhiem (ca ho) bi thu hoi -> 401", st == 401, 401, st)
    # logout
    st, _, l2, _ = login(owner_email, PASSWORD)
    r3 = l2["refreshToken"]
    st, _, _, _ = http("POST", "/api/v1/public/auth/logout", {"refreshToken": r3})
    check("T-LOGOUT", "token", "logout tra 204", st == 204, 204, st)
    st, _, body, _ = http("POST", "/api/v1/public/auth/refresh", {"refreshToken": r3})
    check("T-LOGOUT-REVOKED", "token", "refresh sau logout -> 401", st == 401, 401, st)
    st, _, _, _ = http("POST", "/api/v1/public/auth/logout", {"refreshToken": "garbage"})
    check("T-LOGOUT-IDEMPOTENT", "token", "logout token rac tra 204 (khong lo thong tin)", st == 204, 204, st)

    # ---------- locked account ----------
    st, _, _, _ = http("PATCH", "/api/v1/admin/users/%s" % ids["locked"], {"status": "SUSPENDED"}, auth(admin_a))
    check("L-SUSPEND", "locked", "admin khoa tai khoan locked", st == 200, 200, st)
    st, _, body, _ = http("GET", "/api/v1/users/me", headers=auth(locked_a))
    check("L-ACCESS-TOKEN", "locked", "access token con han cua tai khoan bi khoa -> 403 ACCOUNT_DISABLED",
          st in (401, 403) and isinstance(body, dict) and body.get("code") == "ACCOUNT_DISABLED",
          "403 ACCOUNT_DISABLED", {"status": st, "code": body.get("code") if isinstance(body, dict) else None})
    st, _, body, _ = http("POST", "/api/v1/public/auth/refresh", {"refreshToken": locked_r})
    check("L-REFRESH", "locked", "refresh token cua tai khoan bi khoa -> 401", st == 401, 401, st)
    st, _, body, _ = login(locked_email, PASSWORD)
    check("L-LOGIN-CORRECT", "locked", "dang nhap dung mat khau tai khoan bi khoa -> 403 ACCOUNT_DISABLED",
          st == 403 and body.get("code") == "ACCOUNT_DISABLED", "403 ACCOUNT_DISABLED", {"status": st, "code": body.get("code")})
    st, _, body, _ = login(locked_email, "WrongPass1!")
    check("L-LOGIN-WRONG", "locked", "dang nhap sai mat khau tai khoan bi khoa -> 401", st == 401, 401, st)
    # reactivate -> tokens unusable before (revoked), login works again
    http("PATCH", "/api/v1/admin/users/%s" % ids["locked"], {"status": "ACTIVE"}, auth(admin_a))
    st, _, body, _ = http("GET", "/api/v1/users/me", headers=auth(locked_a))
    observe("L-OLD-ACCESS-AFTER-REACTIVATE", "access token cu sau khi mo khoa lai", {"status": st})
    st, _, _, _ = login(locked_email, PASSWORD)
    check("L-REACTIVATE-LOGIN", "locked", "sau mo khoa dang nhap lai duoc", st == 200, 200, st)
    # khoa lai de dung cho ma tran truy cap ben duoi
    http("PATCH", "/api/v1/admin/users/%s" % ids["locked"], {"status": "SUSPENDED"}, auth(admin_a))

    # ---------- role change applies immediately (DB role is source of truth) ----------
    st, _, _, _ = http("PATCH", "/api/v1/admin/users/%s" % ids["other"], {"role": "ADMIN"}, auth(admin_a))
    check("R-PROMOTE", "role", "admin nang other thanh ADMIN", st == 200, 200, st)
    st, _, _, _ = http("GET", "/api/v1/admin/users", headers=auth(other_a))
    observe("R-PROMOTED-OLD-TOKEN", "token cu cua other sau khi duoc nang ADMIN", {"status": st})
    st, _, _, _ = http("PATCH", "/api/v1/admin/users/%s" % ids["other"], {"role": "USER"}, auth(admin_a))
    check("R-DEMOTE", "role", "admin ha other ve USER", st == 200, 200, st)
    st, _, body, _ = http("GET", "/api/v1/admin/users", headers=auth(other_a))
    check("R-DEMOTED-OLD-TOKEN", "role", "token cu bi tu choi quyen admin ngay sau khi ha quyen -> 403",
          st == 403 and body.get("code") == "FORBIDDEN", 403, {"status": st, "code": body.get("code") if isinstance(body, dict) else body})

    # ---------- access matrix: /users/me etc ----------
    # guest / owner / other / admin / locked on /users/me
    st, _, _, _ = http("GET", "/api/v1/users/me")
    check("AC-ME-GUEST", "matrix", "/users/me khach -> 401", st == 401, 401, st)
    st, _, body, _ = http("GET", "/api/v1/users/me", headers=auth(owner_a))
    check("AC-ME-OWNER", "matrix", "/users/me owner -> 200 dung email cua minh",
          st == 200 and body["email"] == owner_email, 200, st)
    st, _, body, _ = http("GET", "/api/v1/users/me", headers=auth(other_a))
    check("AC-ME-OTHER", "matrix", "/users/me other -> 200 chi thay chinh minh",
          st == 200 and body["email"] == other_email and body["id"] == ids["other"], 200, st)
    st, _, body, _ = http("GET", "/api/v1/users/me", headers=auth(admin_a))
    check("AC-ME-ADMIN", "matrix", "/users/me admin -> 200 dung email admin", st == 200 and body["email"] == admin_email, 200, st)
    # PATCH /users/me cannot change role/email/id
    st, _, body, _ = http("PATCH", "/api/v1/users/me",
                          {"fullName": "Owner Renamed", "role": "ADMIN", "email": "pwn@lms.local", "id": ids["admin"]},
                          auth(owner_a))
    check("AC-ME-PATCH-FIELDS", "matrix", "PATCH /users/me chi doi fullName, bo qua role/email/id",
          st == 200 and body["role"] == "USER" and body["email"] == owner_email and body["id"] == ids["owner"]
          and body["fullName"] == "Owner Renamed", "200, khong doi role/email/id", {"status": st, "body": body})
    # /users/me/loans
    st, _, _, _ = http("GET", "/api/v1/users/me/loans")
    check("AC-LOANS-GUEST", "matrix", "/users/me/loans khach -> 401", st == 401, 401, st)
    st, _, body, _ = http("GET", "/api/v1/users/me/loans", headers=auth(owner_a))
    ids_owner_loans = [x["id"] for x in body.get("content", [])] if isinstance(body, dict) else []
    check("AC-LOANS-OWNER", "matrix", "/users/me/loans owner thay khoan muon cua minh", st == 200 and loan_owner in ids_owner_loans, 200, st)
    st, _, body, _ = http("GET", "/api/v1/users/me/loans", headers=auth(other_a))
    ids_other_loans = [x["id"] for x in body.get("content", [])] if isinstance(body, dict) else []
    check("AC-LOANS-OTHER", "matrix", "/users/me/loans other khong thay khoan muon cua owner",
          st == 200 and loan_owner not in ids_other_loans, "200, khong co loan owner", st)
    st, _, _, _ = http("GET", "/api/v1/users/me/loans", headers=auth(admin_a))
    check("AC-LOANS-ADMIN", "matrix", "/users/me/loans admin -> 200 (chi cua minh)", st == 200, 200, st)
    # other touches owner's loan
    for cid, method, path, body_req in (
            ("AC-LOAN-RETURN-OTHER", "PUT", "/api/v1/users/me/loans/%s/return-request" % loan_owner, None),
            ("AC-LOAN-RENEW-OTHER", "POST", "/api/v1/users/me/loans/%s/renewals" % loan_owner, None)):
        st, _, body, _ = http(method, path, body_req, auth(other_a))
        check(cid, "matrix", "other thao tac khoan muon owner -> 404 LOAN_NOT_FOUND",
              st == 404 and isinstance(body, dict) and body.get("code") == "LOAN_NOT_FOUND", "404 LOAN_NOT_FOUND",
              {"status": st, "code": body.get("code") if isinstance(body, dict) else body})
    st, _, _, _ = http("PUT", "/api/v1/users/me/loans/%s/return-request" % loan_owner)
    check("AC-LOAN-RETURN-GUEST", "matrix", "khach goi return-request -> 401", st == 401, 401, st)

    # finish loan flow: owner returns, admin confirms; owner reviews
    st, _, _, _ = http("PUT", "/api/v1/users/me/loans/%s/return-request" % loan_owner, None, auth(owner_a))
    check("M-RETURN-REQUEST", "setup", "owner gui yeu cau tra", st == 200, 200, st)
    st, _, _, _ = http("PATCH", "/api/v1/admin/loans/%s" % loan_owner, {"status": "RETURNED"}, auth(admin_a))
    check("M-RETURN-CONFIRM", "setup", "admin xac nhan da tra", st == 200, 200, st)
    st, _, review, _ = http("POST", "/api/v1/users/me/reviews", {"bookId": book_a, "rating": 5, "comment": "good review text"},
                            auth(owner_a))
    check("M-REVIEW-CREATE", "setup", "owner tao danh gia sau khi tra sach", st == 201, 201,
          {"status": st, "body": review})
    review_id = review["id"] if isinstance(review, dict) and "id" in review else str(uuid.uuid4())

    st, _, body, _ = http("PUT", "/api/v1/users/me/reviews/%s" % review_id, {"rating": 1, "comment": "bad bad bad"}, auth(other_a))
    check("AC-REVIEW-UPDATE-OTHER", "matrix", "other sua danh gia cua owner -> 403",
          st == 403 and body.get("code") == "REVIEW_FORBIDDEN", "403 REVIEW_FORBIDDEN",
          {"status": st, "code": body.get("code") if isinstance(body, dict) else body})
    st, _, body, _ = http("DELETE", "/api/v1/users/me/reviews/%s" % review_id, None, auth(other_a))
    check("AC-REVIEW-DELETE-OTHER", "matrix", "other xoa danh gia cua owner -> 403",
          st == 403 and body.get("code") == "REVIEW_FORBIDDEN", "403 REVIEW_FORBIDDEN",
          {"status": st, "code": body.get("code") if isinstance(body, dict) else body})
    st, _, body, _ = http("PUT", "/api/v1/users/me/reviews/%s" % review_id, {"rating": 4, "comment": "updated review text"}, auth(owner_a))
    check("AC-REVIEW-UPDATE-OWNER", "matrix", "owner sua danh gia cua minh -> 200", st == 200 and body["rating"] == 4, 200, st)
    st, _, body, _ = http("PUT", "/api/v1/users/me/reviews/%s" % review_id, {"rating": 4, "comment": "updated review text"}, None)
    check("AC-REVIEW-UPDATE-GUEST", "matrix", "khach sua danh gia -> 401", st == 401, 401, st)
    st, _, body, _ = http("GET", "/api/v1/users/me/reviews", headers=auth(other_a))
    other_review_ids = [r["id"] for r in body.get("content", [])] if isinstance(body, dict) else []
    check("AC-REVIEW-LIST-OTHER", "matrix", "/users/me/reviews other khong thay danh gia owner",
          st == 200 and review_id not in other_review_ids, "200 khong co review owner", st)
    st, _, body, _ = http("PATCH", "/api/v1/admin/reviews/%s" % review_id, {"status": "HIDDEN_BY_ADMIN"}, auth(admin_a))
    check("AC-ADMIN-REVIEW-HIDE", "matrix", "admin an danh gia qua /admin/reviews -> 204", st == 204, 204, st)
    st, _, body, _ = http("GET", "/api/v1/public/books/%s/reviews" % book_a)
    pub_ids = [r["id"] for r in body.get("content", [])] if isinstance(body, dict) else []
    check("AC-PUBLIC-REVIEW-HIDDEN", "matrix", "danh gia bi an khong xuat hien cong khai",
          st == 200 and review_id not in pub_ids, "khong co review", st)
    st, _, body, _ = http("PATCH", "/api/v1/admin/reviews/%s" % review_id, {"status": "VISIBLE"}, auth(admin_a))
    observe("AC-ADMIN-REVIEW-RESTORE", "admin phuc hoi danh gia", {"status": st})

    # ---------- complaints flow ----------
    png = make_png()
    body, ctype = multipart({"email": owner_email, "fullName": "Sec Owner", "reason": "FOUND_ONLINE",
                             "bookId": book_a, "description": "test complaint"}, {"image": ("evidence.png", "image/png", png)})
    st, _, comp, _ = http("POST", "/api/v1/public/complaints", raw=body, headers={"Content-Type": ctype})
    check("M-COMPLAINT-CREATE", "setup", "khach/owner gui khieu nai hop le -> 201", st == 201 and "code" in (comp or {}), 201, st)
    comp_code = comp["code"]
    st, _, comps, _ = http("GET", "/api/v1/admin/complaints", headers=auth(admin_a))
    comp_rows = comps.get("content", []) if isinstance(comps, dict) else []
    comp_row = next((c for c in comp_rows if c.get("code") == comp_code), None)
    check("M-COMPLAINT-LIST", "setup", "admin thay khieu nai vua tao", st == 200 and comp_row is not None, 200, st)
    comp_id = comp_row["id"] if comp_row else None

    st, _, body, _ = http("GET", "/api/v1/public/complaints/%s?email=%s" % (comp_code, owner_email))
    check("AC-COMPLAINT-PUBLIC-OWNER", "matrix", "tra cuu khieu nai dung email -> 200", st == 200, 200, st)
    st, _, body, _ = http("GET", "/api/v1/public/complaints/%s?email=%s" % (comp_code, other_email))
    check("AC-COMPLAINT-PUBLIC-WRONG", "matrix", "tra cuu khieu nai sai email -> 404, khong lo thong tin",
          st == 404 and body.get("code") == "COMPLAINT_NOT_FOUND", 404, st)
    st, _, body, _ = http("GET", "/api/v1/users/me/complaints", headers=auth(owner_a))
    owner_codes = [c["code"] for c in body] if isinstance(body, list) else []
    check("AC-COMPLAINT-MINE-OWNER", "matrix", "/users/me/complaints owner thay khieu nai cua minh", st == 200 and comp_code in owner_codes, 200, st)
    st, _, body, _ = http("GET", "/api/v1/users/me/complaints", headers=auth(other_a))
    other_codes = [c["code"] for c in body] if isinstance(body, list) else []
    check("AC-COMPLAINT-MINE-OTHER", "matrix", "/users/me/complaints other khong thay khieu nai cua owner",
          st == 200 and comp_code not in other_codes, "200 khong co khieu nai owner", st)
    st, _, body, _ = http("GET", "/api/v1/users/me/complaints", headers=auth(admin_a))
    admin_codes = [c["code"] for c in body] if isinstance(body, list) else []
    check("AC-COMPLAINT-MINE-ADMIN", "matrix", "/users/me/complaints admin khong thay khieu nai cua owner",
          st == 200 and comp_code not in admin_codes, "200 khong co khieu nai owner", st)
    st, _, _, _ = http("GET", "/api/v1/users/me/complaints")
    check("AC-COMPLAINT-MINE-GUEST", "matrix", "/users/me/complaints khach -> 401", st == 401, 401, st)
    st, _, _, _ = http("GET", "/api/v1/admin/complaints/%s/image" % comp_id, headers=auth(owner_a))
    check("AC-COMPLAINT-IMAGE-USER", "matrix", "user thu tai anh khieu nai admin -> 403", st == 403, 403, st)
    st, _, img, hdrs = http("GET", "/api/v1/admin/complaints/%s/image" % comp_id, headers=auth(admin_a))
    check("AC-COMPLAINT-IMAGE-ADMIN", "matrix", "admin tai anh khieu nai -> 200 image/png",
          st == 200 and hget(hdrs, "Content-Type") == "image/png" and isinstance(img, (bytes, str)), 200, st)

    # other PATCH mark-seen must not mark owner's complaint
    st, _, _, _ = http("PATCH", "/api/v1/users/me/complaints", {"unread": False}, auth(other_a))
    seen = sql("select coalesce(reporter_seen_at::text,'NULL') from complaint where code = '%s'" % esc(comp_code))
    check("AC-COMPLAINT-MARKSEEN-OTHER", "matrix", "other danh dau da xem khong anh huong khieu nai owner",
          st == 204 and seen == "NULL", "204 va reporter_seen_at NULL", {"status": st, "seen": seen})

    # ---------- admin endpoints matrix ----------
    admin_gets = [
        "/api/v1/admin/users", "/api/v1/admin/books", "/api/v1/admin/loans", "/api/v1/admin/complaints",
        "/api/v1/admin/security-events", "/api/v1/admin/canary-tokens", "/api/v1/admin/stats/overview",
        "/api/v1/admin/preview-sessions", "/api/v1/admin/categories",
    ]
    for path in admin_gets:
        slug = path.replace("/api/v1/admin/", "").replace("/", "-")
        st, _, body, _ = http("GET", path)
        check("AC-ADMIN-%s-GUEST" % slug, "matrix", "GET %s khach -> 401" % path, st == 401, 401, st)
        st, _, body, _ = http("GET", path, headers=auth(owner_a))
        check("AC-ADMIN-%s-USER" % slug, "matrix", "GET %s user -> 403" % path,
              st == 403 and isinstance(body, dict) and body.get("code") == "FORBIDDEN", 403, st)
        st, _, body, _ = http("GET", path, headers=auth(locked_a))
        check("AC-ADMIN-%s-LOCKED" % slug, "matrix", "GET %s tai khoan bi khoa -> 403/401 khong vao duoc" % path,
              st in (401, 403), "401/403", st)
        st, _, body, _ = http("GET", path, headers=auth(admin_a))
        check("AC-ADMIN-%s-ADMIN" % slug, "matrix", "GET %s admin -> 200" % path, st == 200, 200, st)
    # admin write denied to user
    st, _, body, _ = http("POST", "/api/v1/admin/books", {"title": "Pwn", "totalCopies": 1}, auth(owner_a))
    check("AC-ADMIN-WRITE-USER", "matrix", "user tao sach admin -> 403", st == 403, 403, st)
    st, _, body, _ = http("POST", "/api/v1/admin/books", {"title": "Pwn", "totalCopies": 1})
    check("AC-ADMIN-WRITE-GUEST", "matrix", "khach tao sach admin -> 401", st == 401, 401, st)
    st, _, body, _ = http("PATCH", "/api/v1/admin/users/%s" % ids["admin"], {"status": "SUSPENDED"}, auth(owner_a))
    check("AC-ADMIN-USERPATCH-USER", "matrix", "user goi PATCH /admin/users -> 403", st == 403, 403, st)
    # admin self-protection
    st, _, body, _ = http("PATCH", "/api/v1/admin/users/%s" % ids["admin"], {"status": "SUSPENDED"}, auth(admin_a))
    check("AC-ADMIN-SELF-SUSPEND", "matrix", "admin tu khoa minh -> 4xx CANNOT_SUSPEND_SELF",
          st in (400, 403, 409, 422) and isinstance(body, dict) and body.get("code") == "CANNOT_SUSPEND_SELF",
          "4xx CANNOT_SUSPEND_SELF", {"status": st, "code": body.get("code") if isinstance(body, dict) else body})

    # security events
    ev = {"eventType": "SHORTCUT_BLOCKED", "severity": "MEDIUM", "pageUrl": "/books/%s" % book_a,
          "bookId": book_a, "details": "sec audit"}
    st, _, body, _ = http("POST", "/api/v1/security-events", ev)
    check("AC-EVENT-GUEST", "matrix", "POST /security-events khach -> 401", st == 401, 401, st)
    st, _, body, _ = http("POST", "/api/v1/security-events", ev, auth(owner_a))
    check("AC-EVENT-OWNER", "matrix", "POST /security-events owner -> 202", st == 202, 202, st)
    st, _, body, _ = http("POST", "/api/v1/security-events", ev, auth(admin_a))
    check("AC-EVENT-ADMIN", "matrix", "POST /security-events admin -> 202", st == 202, 202, st)
    st, _, body, _ = http("POST", "/api/v1/security-events", ev, auth(locked_a))
    check("AC-EVENT-LOCKED", "matrix", "POST /security-events tai khoan bi khoa -> 401/403", st in (401, 403), "401/403", st)

    # reader files: token is credential
    st, _, body, _ = http("GET", "/api/v1/reader/files/cnr_doesnotexist0000000000")
    check("AC-READER-BAD-TOKEN", "matrix", "reader file token la -> 404 CANARY_TOKEN_NOT_FOUND",
          st == 404 and body.get("code") == "CANARY_TOKEN_NOT_FOUND", 404, st)

    # ---------- reading link issue + rate limit + stream + events ----------
    st, _, loan_b, _ = http("POST", "/api/v1/users/me/loans", {"bookId": book_b}, auth(owner_a))
    check("M-SETUP-LOAN-B", "setup", "owner muon sach B", st == 201, 201, st)
    link_resp = None
    issue_statuses = []
    token_raw = None
    for i in range(1, 12):
        st, _, body, _ = http("POST", "/api/v1/users/me/books/%s/reading-links" % book_b,
                              {"purpose": "READ"}, auth(owner_a))
        issue_statuses.append(st)
        if i == 1:
            link_resp = body
            token_raw = body.get("url", "").rsplit("/", 1)[-1]
        if i == 11:
            check("RL-ISSUE-11", "ratelimit", "reading-links lan 11 trong 1 phut -> 429 RATE_LIMITED",
                  st == 429 and isinstance(body, dict) and body.get("code") == "RATE_LIMITED", "429 RATE_LIMITED",
                  {"status": st, "code": body.get("code") if isinstance(body, dict) else body})
    check("RL-ISSUE-10", "ratelimit", "10 lan dau reading-links trong 1 phut -> 201",
          issue_statuses[:10] == [201] * 10, [201] * 10, issue_statuses[:10])
    # rate limit keyed per user+book: other book/user still allowed
    st, _, _, _ = http("POST", "/api/v1/users/me/books/%s/reading-links" % book_a,
                       {"purpose": "READ"}, auth(owner_a))
    check("RL-ISSUE-OTHER-BOOK", "ratelimit", "reading-links sach khac khong bi anh huong boi han muc sach B -> 403 LOAN_REQUIRED (khong phai 429)",
          st == 403, 403, st)
    # stream 120/min per token
    stream_statuses = []
    reader_path = "/api/v1/reader/files/" + token_raw
    for i in range(1, 122):
        st, _, body, _ = http("GET", reader_path)
        if i <= 120:
            stream_statuses.append(st)
        else:
            check("RL-STREAM-121", "ratelimit", "stream lan 121/phut/token -> 429 RATE_LIMITED",
                  st == 429 and isinstance(body, dict) and body.get("code") == "RATE_LIMITED", "429 RATE_LIMITED",
                  {"status": st, "code": body.get("code") if isinstance(body, dict) else body})
    check("RL-STREAM-120", "ratelimit", "stream 120 lan dau/phut/token -> 200",
          stream_statuses == [200] * 120, "120x200", {"ok": stream_statuses.count(200), "other": stream_statuses.count(429)})
    # events silent limit 120/min
    token_hash = hashlib.sha256(token_raw.encode()).hexdigest()
    token_id = sql("select id from canary_token where token_hash = '%s'" % token_hash)
    before = int(sql("select count(*) from canary_reading_event where token_id = '%s'" % token_id))
    ev_statuses = []
    for _ in range(126):
        st, _, _, _ = http("POST", reader_path + "/events?event=OPEN", raw=b"", headers={"Content-Type": "text/plain"})
        ev_statuses.append(st)
    after = int(sql("select count(*) from canary_reading_event where token_id = '%s'" % token_id))
    check("RL-EVENT-120", "ratelimit", "events: 126 lan gui lien tiep trong 1 phut, chi luu toi da 120",
          120 <= after - before <= 120 and set(ev_statuses) == {204}, "120 su kien, 204", {"stored": after - before})

    # ---------- CORS ----------
    st, hdrs, body, _ = http("OPTIONS", "/api/v1/public/books", headers={
        "Origin": "http://localhost:5173", "Access-Control-Request-Method": "GET",
        "Access-Control-Request-Headers": "Authorization, Content-Type"})
    check("CORS-ALLOWED", "cors", "preflight tu origin duoc phep http://localhost:5173 -> 200 + ACAO",
          st == 200 and hget(hdrs, "Access-Control-Allow-Origin") == "http://localhost:5173",
          "200 + ACAO", {"status": st, "acao": hget(hdrs, "Access-Control-Allow-Origin")})
    st, hdrs, body, _ = http("OPTIONS", "/api/v1/public/books", headers={
        "Origin": "http://evil.example.com", "Access-Control-Request-Method": "GET",
        "Access-Control-Request-Headers": "Authorization"})
    check("CORS-EVIL", "cors", "preflight tu origin la -> 403, khong co ACAO",
          st == 403 and hget(hdrs, "Access-Control-Allow-Origin") is None, "403, no ACAO",
          {"status": st, "acao": hget(hdrs, "Access-Control-Allow-Origin")})
    st, hdrs, body, _ = http("GET", "/api/v1/public/books", headers={"Origin": "http://evil.example.com"})
    check("CORS-SIMPLE-EVIL", "cors", "GET don gian tu origin la -> khong co ACAO",
          hget(hdrs, "Access-Control-Allow-Origin") is None, None, hget(hdrs, "Access-Control-Allow-Origin"))
    st, hdrs, body, _ = http("OPTIONS", "/api/v1/users/me", headers={
        "Origin": "http://localhost:5173", "Access-Control-Request-Method": "GET",
        "Access-Control-Request-Headers": "Authorization"})
    check("CORS-CREDENTIALS", "cors", "preflight khong bat Access-Control-Allow-Credentials",
          st == 200 and hget(hdrs, "Access-Control-Allow-Credentials") is None, "khong co ACA-Credentials",
          hget(hdrs, "Access-Control-Allow-Credentials"))
    st, hdrs, body, _ = http("OPTIONS", "/api/v1/public/books", headers={
        "Origin": "http://localhost:5173", "Access-Control-Request-Method": "DELETE",
        "Access-Control-Request-Headers": "Authorization"})
    observe("CORS-METHOD-DELETE", "preflight DELETE tu localhost:5173", {"status": st, "acao": hget(hdrs, "Access-Control-Allow-Origin")})
    st, hdrs, body, _ = http("OPTIONS", "/api/v1/public/books", headers={
        "Origin": "http://localhost:5173", "Access-Control-Request-Method": "GET",
        "Access-Control-Request-Headers": "X-Custom-Header"})
    observe("CORS-HEADER-CUSTOM", "preflight header la tu localhost:5173", {"status": st, "acao": hget(hdrs, "Access-Control-Allow-Origin")})
    st, hdrs, body, _ = http("OPTIONS", "/api/v1/public/books", headers={
        "Origin": "http://172.15.0.1:5173", "Access-Control-Request-Method": "GET"})
    observe("CORS-172-PUBLIC-RANGE", "preflight tu http://172.15.0.1:5173 (ngoai dai 172.16/12)", {"status": st, "acao": hget(hdrs, "Access-Control-Allow-Origin")})
    if st == 200 and hget(hdrs, "Access-Control-Allow-Origin") == "http://172.15.0.1:5173":
        finding("F-CORS-172", "CORS pattern http://172.*:[*] cho phep ca IP cong cong ngoai dai 172.16/12", "low",
                "OPTIONS /api/v1/public/books Origin: http://172.15.0.1:5173 -> 200 ACAO http://172.15.0.1:5173",
                "Thu hep allowed-origin-patterns ve dai rieng (172.16-31) hoac cau hinh origin cu the; xem lai http://10.* va http://192.168.* chi dung khi that su can LAN.")
    st, hdrs, body, _ = http("OPTIONS", "/api/v1/admin/users", headers={
        "Origin": "http://evil.example.com", "Access-Control-Request-Method": "PATCH",
        "Access-Control-Request-Headers": "Authorization, Content-Type"})
    check("CORS-EVIL-ADMIN", "cors", "preflight origin la vao endpoint admin -> 403", st == 403, 403, st)

    # ---------- upload MIME / size / filename ----------
    def upload(token, bid, filename, ctype, data, kind="FULL"):
        body, ct = multipart({"kind": kind}, {"file": (filename, ctype, data)})
        return http("POST", "/api/v1/admin/books/%s/files" % bid, raw=body,
                    headers={"Content-Type": ct, **auth(token)}, timeout=90)

    st, _, body, _ = upload(owner_a, book_a, "a.pdf", "application/pdf", pdf)
    check("UP-NONADMIN", "upload", "user thu upload file admin -> 403", st == 403, 403, st)
    st, _, body, _ = upload(admin_a, book_a, "fake.png", "image/png", png)
    check("UP-MIME-DECLARED", "upload", "upload MIME khai bao image/png -> 415 BOOK_FILE_TYPE_UNSUPPORTED",
          st == 415 and body.get("code") == "BOOK_FILE_TYPE_UNSUPPORTED", "415", {"status": st, "body": body})
    st, _, body, _ = upload(admin_a, book_a, "fake.pdf", "application/pdf", b"this is not a pdf")
    check("UP-FAKE-PDF", "upload", "file khai bao application/pdf nhung noi dung khong phai PDF -> 422 BOOK_FILE_INVALID",
          st == 422 and body.get("code") == "BOOK_FILE_INVALID", "422 BOOK_FILE_INVALID", {"status": st, "body": body})
    st, _, body, _ = upload(admin_a, book_a, "empty.pdf", "application/pdf", b"")
    check("UP-EMPTY", "upload", "file rong -> 422 BOOK_FILE_INVALID",
          st == 422 and body.get("code") == "BOOK_FILE_INVALID", "422 BOOK_FILE_INVALID", {"status": st, "body": body})
    st, _, body, _ = http("POST", "/api/v1/admin/books/%s/files" % book_a, raw=b"--x--", headers={
        "Content-Type": "multipart/form-data; boundary=x", **auth(admin_a)})
    observe("UP-MISSING-PART", "multipart thieu part file", {"status": st, "body": body})
    # upload file FULL moi khi da co file FULL ACTIVE: dong thoi kiem tra path traversal + thay the ban ghi cu
    st, _, body, _ = upload(admin_a, book_a, "../../evil.pdf", "application/pdf", pdf)
    check("UP-TRAVERSAL-REPLACE", "upload", "ten file chua path traversal bi lam sach va thay the file ACTIVE cu -> 201",
          st == 201 and body.get("originalName") == "evil.pdf" and "storageKey" not in body,
          "201 originalName=evil.pdf, khong lo storageKey", {"status": st, "body": body})
    active_count = int(sql("select count(*) from book_file where book_id = '%s' and kind = 'FULL' and status = 'ACTIVE'" % book_a))
    archived_count = int(sql("select count(*) from book_file where book_id = '%s' and kind = 'FULL' and status = 'ARCHIVED'" % book_a))
    check("UP-REPLACE-ARCHIVED", "upload", "file cu chuyen ARCHIVED, chi con dung 1 file FULL ACTIVE",
          active_count == 1 and archived_count >= 1, "active=1, archived>=1", [active_count, archived_count])
    st2, _, list_body, _ = http("GET", "/api/v1/admin/books/%s/files" % book_a, headers=auth(admin_a))
    observe("UP-LIST-NO-KEY", "danh sach file admin khong tra storageKey",
            {"status": st2, "keys": sorted(list_body[0].keys()) if isinstance(list_body, list) and list_body else None})
    # file > 50MB: dung curl de doc duoc status 413 (urllib bi broken pipe khi Tomcat cat request)
    big_path = "/tmp/sec-big-%s.pdf" % TAG
    with open(big_path, "wb") as bf:
        bf.truncate(52500000)
    try:
        proc = subprocess.run(["curl", "-s", "-m", "60", "-w", "\n%{http_code}", "-X", "POST",
                               "%s/api/v1/admin/books/%s/files?kind=FULL" % (BASE, book_a),
                               "-H", "Authorization: Bearer " + admin_a,
                               "-F", "file=@%s;type=application/pdf" % big_path],
                              capture_output=True, text=True)
        lines = proc.stdout.rsplit("\n", 1)
        big_body = parse(lines[0].encode())
        big_status = int(lines[1]) if len(lines) == 2 and lines[1].isdigit() else -1
        check("UP-OVER-50MB", "upload", "file > 50MB -> 413 BOOK_FILE_TOO_LARGE",
              big_status == 413 and isinstance(big_body, dict) and big_body.get("code") == "BOOK_FILE_TOO_LARGE",
              "413 BOOK_FILE_TOO_LARGE", {"status": big_status, "body": big_body})
    finally:
        if os.path.exists(big_path):
            os.remove(big_path)

    # complaint uploads
    def complaint(filename, ctype, data, email):
        body, ct = multipart({"email": email, "fullName": "Sec Upload", "reason": "OTHER"},
                             {"image": (filename, ctype, data)})
        return http("POST", "/api/v1/public/complaints", raw=body, headers={"Content-Type": ct}, timeout=60)

    st, _, body, _ = complaint("fake.png", "image/png", b"not an image at all but long enough", other_email)
    check("UP-COMPLAINT-FAKE-IMAGE", "upload", "khieu nai: text khai bao image/png -> 400 COMPLAINT_IMAGE_INVALID",
          st == 400 and body.get("code") == "COMPLAINT_IMAGE_INVALID", "400", {"status": st, "body": body})
    oversized_png = png[:16] + b"\x00" * (5 * 1024 * 1024)
    st, _, body, _ = complaint("big.png", "image/png", oversized_png, other_email)
    check("UP-COMPLAINT-OVER-5MB", "upload", "khieu nai: anh > 5MB -> 400 COMPLAINT_IMAGE_INVALID",
          st == 400 and body.get("code") == "COMPLAINT_IMAGE_INVALID", "400", {"status": st, "body": body})
    st, _, body, _ = complaint("ok.png", "image/png", png, other_email)
    check("UP-COMPLAINT-OK", "upload", "khieu nai: PNG hop le -> 201", st == 201 and "code" in (body or {}), 201, st)

    # ---------- error leakage / headers ----------
    st, hdrs, body, _ = http("GET", "/api/v1/public/books/not-a-uuid")
    ERROR_BODIES.append({"probe": "invalid-uuid", "status": st, "body": body})
    check("ERR-UUID", "error", "UUID sai -> 400 VALIDATION_FAILED", st == 400 and isinstance(body, dict) and body.get("code") == "VALIDATION_FAILED", 400, st)
    st, hdrs, body, _ = http("GET", "/api/v1/public/nope")
    ERROR_BODIES.append({"probe": "public-404", "status": st, "body": body})
    st, hdrs, body, _ = http("GET", "/api/v1/users/me/loans/not-a-uuid", headers=auth(owner_a))
    ERROR_BODIES.append({"probe": "bad-path-uuid-auth", "status": st, "body": body})
    st, hdrs, body, _ = http("POST", "/api/v1/public/auth/login", raw=b"{bad json",
                             headers={"Content-Type": "application/json"})
    ERROR_BODIES.append({"probe": "malformed-json", "status": st, "body": body})
    check("ERR-MALFORMED-JSON", "error", "JSON hong -> 400 VALIDATION_FAILED", st == 400 and body.get("code") == "VALIDATION_FAILED", 400, st)
    st, hdrs, body, _ = http("GET", "/api/v1/public/books?page=abc")
    ERROR_BODIES.append({"probe": "bad-page", "status": st, "body": body})
    # unknown email vs wrong password same
    st1, _, b1, _ = login("no-such-user-%s@lms.local" % TAG, "WrongPass1!")
    st2, _, b2, _ = login(owner_email, "WrongPass1!")
    check("ERR-LOGIN-SAME", "error", "sai mat khau va email khong ton tai tra cung 401 UNAUTHORIZED",
          st1 == 401 and st2 == 401 and b1.get("code") == "UNAUTHORIZED" and b2.get("code") == "UNAUTHORIZED",
          "401 UNAUTHORIZED", {"missing": [st1, b1.get("code")], "wrong": [st2, b2.get("code")]})
    # email enumeration via register
    st, _, bx, _ = http("POST", "/api/v1/public/auth/register",
                        {"email": owner_email, "password": PASSWORD, "fullName": "Enum Probe"})
    if st == 409:
        finding("F-ENUM-REGISTER", "Dang ky tiet lo email da ton tai qua 409 EMAIL_ALREADY_REGISTERED", "low",
                "POST /api/v1/public/auth/register voi email da ton tai -> 409 EMAIL_ALREADY_REGISTERED; email moi -> 200",
                "Tra cung mot thong diep/ma 200 cho moi email (gui mail huong dan dang nhap neu da ton tai) hoac them rate limit theo IP; neu nghiep vu can 409 thi ghi nhan chap nhan.")
    st, _, bg, _ = login(google_email, "WrongPass1!")
    if st == 409:
        finding("F-ENUM-GOOGLE", "Dang nhap mat khau tiet lo tai khoan chi Google qua 409 GOOGLE_ACCOUNT_ONLY", "low",
                "POST /api/v1/public/auth/login voi email chi-Google + mat khau sai -> 409 GOOGLE_ACCOUNT_ONLY; email khong ton tai -> 401",
                "Tra 401 UNAUTHORIZED chung cho moi truong hop khong xac thuc duoc bang mat khau; thong bao cach dang nhap Google co the hien o trang dang nhap, khong phu thuoc email ton tai.")
    # password reset generic
    st1, _, r1b, _ = http("POST", "/api/v1/public/auth/password-reset/request", {"email": owner_email})
    st2, _, r2b, _ = http("POST", "/api/v1/public/auth/password-reset/request", {"email": "no-such-%s@lms.local" % TAG})
    check("ERR-RESET-GENERIC", "error", "password-reset/request tra cung 200 thong diep chung",
          st1 == 200 and st2 == 200 and r1b.get("message") == r2b.get("message"), 200, [st1, st2])
    # header checks
    st, hdrs, body, _ = http("GET", "/api/v1/users/me", headers=auth(owner_a))
    sec_headers = {k: hget(hdrs, k) for k in ("Cache-Control", "X-Content-Type-Options", "X-Frame-Options",
                                              "Referrer-Policy", "Strict-Transport-Security", "Content-Security-Policy")}
    observe("SEC-HEADERS-ME", "header bao mat tren /users/me", {"status": st, "headers": sec_headers})
    check("SEC-HEADERS-NOSNIFF", "headers", "X-Content-Type-Options: nosniff", (hget(hdrs, "X-Content-Type-Options") or "").lower() == "nosniff", "nosniff", hget(hdrs, "X-Content-Type-Options"))
    check("SEC-HEADERS-CACHE", "headers", "/users/me co Cache-Control no-store", "no-store" in (hget(hdrs, "Cache-Control") or "").lower(), "no-store", hget(hdrs, "Cache-Control"))
    check("SEC-HEADERS-FRAME", "headers", "X-Frame-Options: DENY", (hget(hdrs, "X-Frame-Options") or "").upper() == "DENY", "DENY", hget(hdrs, "X-Frame-Options"))
    st, hdrs, _, _ = http("GET", "/v3/api-docs")
    observe("API-DOCS-PUBLIC", "tai lieu API mo cong khai", {"status": st})
    st, hdrs, _, _ = http("GET", "/actuator/health")
    observe("ACTUATOR", "actuator/health", {"status": st})
    # scan error bodies for leak strings
    leak_terms = ["Exception", "at com.", "at org.", "org.springframework", "java.lang", "jdbc:", "SQL",
                  "stackTrace", "trace"]
    leaks = []
    for eb in ERROR_BODIES:
        txt = json.dumps(eb["body"], ensure_ascii=False) if not isinstance(eb["body"], str) else eb["body"]
        for term in leak_terms:
            if term in txt:
                leaks.append({"probe": eb["probe"], "term": term, "body": txt[:300]})
    check("ERR-NO-LEAK", "error", "cac body loi mau khong chua stack trace/SQL/ten class noi bo",
          not leaks, "khong co", leaks or "khong co")
    # full error shape check
    st, _, eb, _ = http("GET", "/api/v1/users/me")
    allowed_keys = {"status", "code", "message", "timestamp", "fieldErrors"}
    check("ERR-SHAPE", "error", "body loi chuan chi gom status/code/message/timestamp (va fieldErrors)",
          isinstance(eb, dict) and set(eb.keys()) <= allowed_keys, sorted(allowed_keys), sorted(eb.keys()) if isinstance(eb, dict) else eb)

    # ---------- password change / access token lifetime ----------
    st, _, l3, _ = login(temp_email, PASSWORD)
    temp_access, temp_refresh = l3["accessToken"], l3["refreshToken"]
    new_pw = "NewSecret456!"
    st, _, body, _ = http("PUT", "/api/v1/users/me/password", {"currentPassword": PASSWORD, "newPassword": new_pw},
                          auth(temp_access))
    check("PW-CHANGE", "token", "doi mat khau -> 200", st == 200, 200, st)
    st, _, body, _ = http("POST", "/api/v1/public/auth/refresh", {"refreshToken": temp_refresh})
    check("PW-CHANGE-REFRESH-REVOKED", "token", "refresh token sau doi mat khau -> 401", st == 401, 401, st)
    st, _, body, _ = http("GET", "/api/v1/users/me", headers=auth(temp_access))
    if st == 200:
        finding("F-PW-ACCESS-STILL-VALID", "Access token cap truoc van dung duoc sau khi doi mat khau", "medium",
                "PUT /api/v1/users/me/password -> 200; refresh token cu -> 401; nhung GET /api/v1/users/me bang access token cu -> 200 (con han toi 15 phut)",
                "Them moc vo hieu hoa access token (vi du token_version/password_changed_at trong app_user va kiem tra trong AppJwtAuthenticationConverter), hoac ghi ro chinh sach chap nhan rui ro 15 phut va giam TTL access token.")
    st, _, _, _ = login(temp_email, PASSWORD)
    check("PW-OLD-LOGIN", "token", "dang nhap mat khau cu -> 401", st == 401, 401, st)
    st, _, _, _ = login(temp_email, new_pw)
    check("PW-NEW-LOGIN", "token", "dang nhap mat khau moi -> 200", st == 200, 200, st)

    # ---------- login brute force (rate limit) ----------
    statuses = []
    for _ in range(12):
        st, _, _, _ = login(other_email, "WrongPass1!")
        statuses.append(st)
    observe("RL-LOGIN-BRUTE", "12 lan dang nhap sai lien tiep", {"statuses": statuses})
    if 429 not in statuses:
        finding("F-LOGIN-NO-RATELIMIT", "Khong co gioi han tan suat cho dang nhap mat khau", "medium",
                "12 lan POST /api/v1/public/auth/login sai mat khau lien tiep deu tra 401, khong co 429",
                "Them RateLimiter theo IP+email cho /auth/login (vi du 10 lan/phut), tra 429 RATE_LIMITED; can nhac cooldown tam thoi va ghi log su kien.")
    # refresh / register / verify endpoints no rate limit observed (static note only)
    observe("RL-CONFIG", "gioi han hien co trong application.yaml",
            "canary issue 10/phut/user+book; stream 120/phut/token; event 120/phut/token; AI 5/phut/admin")

    # ---------- final summary ----------
    record({"event": "done", "pass": PASS, "fail": FAIL, "findings": len(FINDINGS)})
    print("TOTAL PASS=%d FAIL=%d FINDINGS=%d" % (PASS, FAIL, len(FINDINGS)))
    for f in FINDINGS:
        print("FINDING [%s] %s: %s" % (f["severity"], f["id"], f["title"]))
    return 0 if FAIL == 0 else 1


if __name__ == "__main__":
    try:
        sys.exit(main())
    except Exception as exc:
        import traceback
        traceback.print_exc()
        record({"event": "error", "error": str(exc)})
        sys.exit(2)
