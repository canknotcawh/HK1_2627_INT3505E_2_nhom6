"""Gọi thật từng API (thành công và lỗi) rồi lưu minh chứng vào docs/api/examples.json.

CHỈ CHẠY VỚI DATABASE TẠM: script tạo dữ liệu, nâng quyền admin, sửa thẳng bảng và xóa tệp PDF.

Chuẩn bị:
  1. Postgres tạm trong một container riêng, rỗng.
  2. Backend (profile dev) trỏ vào DB đó, chạy với:
       MAIL_PORT=<cổng trống>  BOOK_FILE_MAX_SIZE=1MB
       STORAGE_ROOT=<thư mục tạm>  CANARY_GEOIP_ENABLED=false
  3. Sinh spec một lần:  python .tools/enrich_openapi.py <base>/v3/api-docs
  4. Chạy:
       LMS_BASE=http://127.0.0.1:8080 LMS_DB_CONTAINER=<tên container tạm> \\
       LMS_MAIL_PORT=<cổng trống> LMS_STORAGE_ROOT=<thư mục tạm> \\
       python .tools/capture_api_examples.py
     (script tự mở SMTP giả ở LMS_MAIL_PORT; không cần mail server)
  5. Sinh lại spec để nhúng ví dụ.

Cần: pip install jsonschema
"""
import email
import json
import os
import re
import secrets
import socketserver
import subprocess
import sys
import threading
import time
import urllib.error
import urllib.parse
import urllib.request
import uuid
from datetime import datetime, timezone
from email import policy
from pathlib import Path

from jsonschema import Draft202012Validator

BASE = os.environ.get("LMS_BASE", "http://127.0.0.1:8080")
if urllib.parse.urlparse(BASE).hostname not in ("127.0.0.1", "localhost", "::1"):
    sys.exit("Chỉ được chạy với backend trên máy cục bộ.")
try:
    DB_CONTAINER = os.environ["LMS_DB_CONTAINER"]
    MAIL_PORT = int(os.environ["LMS_MAIL_PORT"])
    STORAGE_ROOT = Path(os.environ["LMS_STORAGE_ROOT"])
except KeyError as missing:
    sys.exit(f"Thiếu biến môi trường {missing}. Xem hướng dẫn ở đầu file.")

DOCS = Path(__file__).resolve().parent.parent / "docs" / "api"
SPEC = json.loads((DOCS / "openapi.json").read_text(encoding="utf-8"))
METHODS = ("get", "post", "put", "patch", "delete")
ALL = [(m, p) for p, item in SPEC["paths"].items() for m in item if m in METHODS]
PASSWORD = "Aa1!" + secrets.token_urlsafe(12)
NIL = "00000000-0000-0000-0000-000000000000"

records, problems, auth_labels, canary_tokens, mails = {}, [], {}, set(), []
calls = 0


# --------------------------------------------------------------------------- hạ tầng
class SmtpSink(socketserver.StreamRequestHandler):
    def handle(self):
        self.wfile.write(b"220 sink\r\n")
        while True:
            line = self.rfile.readline()
            if not line:
                return
            command = line[:4].upper()
            if command == b"DATA":
                self.wfile.write(b"354 go\r\n")
                data = b""
                while True:
                    chunk = self.rfile.readline()
                    if not chunk or chunk == b".\r\n":
                        break
                    data += chunk[1:] if chunk.startswith(b"..") else chunk
                mails.append(email.message_from_bytes(data, policy=policy.default))
                self.wfile.write(b"250 ok\r\n")
            elif command == b"QUIT":
                self.wfile.write(b"221 bye\r\n")
                return
            else:
                self.wfile.write(b"250 ok\r\n")


def start_mail_sink():
    server = socketserver.ThreadingTCPServer(("127.0.0.1", MAIL_PORT), SmtpSink)
    server.daemon_threads = True
    threading.Thread(target=server.serve_forever, daemon=True).start()


def mail_text(address, containing=""):
    for _ in range(50):
        for message in reversed(mails):
            if address in str(message["To"]):
                content = message.get_body(preferencelist=("plain",)).get_content()
                if containing in content:
                    return content
        time.sleep(0.1)
    sys.exit(f"Không nhận được mail gửi tới {address}")


def sql(statement):
    return subprocess.run(
        ["docker", "exec", DB_CONTAINER, "psql", "-U", "lms", "-d", "lms", "-v", "ON_ERROR_STOP=1", "-Atc", statement],
        check=True, capture_output=True, text=True).stdout.strip()


def strict(node):
    """Cấm field ngoài schema để phát hiện spec thiếu field."""
    if isinstance(node, dict):
        out = {k: strict(v) for k, v in node.items() if k not in ("example", "examples")}
        if out.get("type") == "object" and "properties" in out:
            out.setdefault("additionalProperties", False)
        return out
    return [strict(v) for v in node] if isinstance(node, list) else node


COMPONENTS = strict(SPEC["components"])
REDACT = {"accessToken": "<access-token>", "refreshToken": "<refresh-token>", "idToken": "<google-id-token>",
          "password": "<mật khẩu>", "currentPassword": "<mật khẩu cũ>", "newPassword": "<mật khẩu mới>"}


def redact(value, request=False):
    if isinstance(value, dict):
        out = {}
        for key, item in value.items():
            if key == "fieldErrors":  # thông điệp lỗi, không phải giá trị bí mật
                out[key] = item
            elif key in REDACT and isinstance(item, str) and item:
                out[key] = REDACT[key]
            elif request and key == "token" and len(str(item)) > 10:
                out[key] = "<token trong email>"
            elif request and key == "code":
                out[key] = "123456" if item != "000000" else item
            else:
                out[key] = redact(item, request)
        return out
    if isinstance(value, list):
        return [redact(v, request) for v in value]
    if isinstance(value, str):
        for token in canary_tokens:
            value = value.replace(token, "<canary-token>")
        return re.sub(r"eyJ[\w-]+\.[\w-]+\.[\w-]+", "<jwt>", value)
    return value


def shorten(value):
    if isinstance(value, dict):
        return {k: shorten(v) for k, v in value.items()}
    if isinstance(value, list):
        return [shorten(v) for v in value[:2]]
    return value


def is_empty(body):
    return body in ([], None) or (isinstance(body, dict) and (body.get("content") == [] or body.get("matched") is False))


def call(method, template, expect, note, token=None, body=None, raw_body=None, form=None, files=None,
         query=None, headers=None, **path):
    """Gọi API, đối chiếu với spec và giữ lại mẫu đầu tiên cho mỗi (status, mã lỗi)."""
    global calls
    calls += 1
    url = template
    for key, value in path.items():
        url = url.replace("{%s}" % key, str(value))
    if "{" in url:
        sys.exit(f"Thiếu tham số đường dẫn: {url}")
    if query:
        url += "?" + urllib.parse.urlencode(query)
    hdrs, data, request_type = dict(headers or {}), None, None
    if token:
        hdrs["Authorization"] = "Bearer " + token
    if body is not None:
        data, request_type = json.dumps(body).encode(), "application/json"
    if raw_body is not None:
        data, request_type = raw_body.encode(), "application/json"
    if form is not None:
        data, request_type = urllib.parse.urlencode(form).encode(), "application/x-www-form-urlencoded"
    if request_type:
        hdrs["Content-Type"] = request_type
    if files is not None:
        boundary = uuid.uuid4().hex
        chunks = []
        for name, (filename, content, ctype) in files.items():
            disposition = f'form-data; name="{name}"' + (f'; filename="{filename}"' if filename else "")
            chunks.append(f"--{boundary}\r\nContent-Disposition: {disposition}\r\n".encode()
                          + (f"Content-Type: {ctype}\r\n".encode() if ctype else b"") + b"\r\n" + content + b"\r\n")
        data = b"".join(chunks) + f"--{boundary}--\r\n".encode()
        request_type = "multipart/form-data"
        hdrs["Content-Type"] = f"{request_type}; boundary={boundary}"
    request = urllib.request.Request(BASE + url, data=data, method=method.upper(), headers=hdrs)
    try:
        with urllib.request.urlopen(request, timeout=30) as r:
            status, reply_headers, raw = r.status, r.headers, r.read()
    except urllib.error.HTTPError as e:
        status, reply_headers, raw = e.code, e.headers, e.read()
    except OSError as e:
        problems.append(f"{method.upper()} {template}: lỗi kết nối {e}")
        return None
    ctype = reply_headers.get("Content-Type", "")
    payload = json.loads(raw) if raw and "json" in ctype else None
    label = f"{method.upper()} {template} -> {status} [{note}]"
    if status != expect:
        problems.append(f"{label}: mong đợi {expect}; body={raw[:200]!r}")

    code = ""
    if status >= 400 and isinstance(payload, dict):
        code = payload.get("code", "SpringError")
    response = SPEC["paths"][template][method]["responses"].get(str(status))
    if response is None:
        problems.append(f"{label}: status không khai báo (code={code})")
    elif not response.get("content"):
        if raw:
            problems.append(f"{label}: spec nói không có body")
    else:
        media = next((m for m in response["content"] if m in ctype), None)
        if not media:
            problems.append(f"{label}: content-type {ctype!r} khác spec")
        elif "json" in media:
            schema = {**response["content"][media]["schema"], "components": COMPONENTS}
            for error in list(Draft202012Validator(schema).iter_errors(payload))[:3]:
                problems.append(f"{label}: schema {list(error.path)} {error.message[:160]}")
            if code and code != "SpringError" and code not in response["description"]:
                problems.append(f"{label}: mã {code} chưa liệt kê")

    if status in (206,) or status < 300 and "pdf" in ctype:
        keep = ("Content-Type", "Content-Range", "Content-Length", "Content-Disposition", "Cache-Control")
        reply = {"binary": True, "headers": {h: reply_headers[h] for h in keep if reply_headers.get(h)}}
    else:
        reply = payload

    key = f"{method} {template} {status} {code}".strip()
    old = records.get(key)
    if old is None or (status < 300 and is_empty(old["response"]) and not is_empty(reply)):
        request_body = body if body is not None else (form if form is not None else None)
        if raw_body is not None:
            request_body = raw_body
        if files is not None:
            request_body = {n: (f"<{f[0]}, {len(f[1])} byte, {f[2]}>" if f[0] else f[1].decode())
                            for n, f in files.items()}
        shown = redact(url)
        records[key] = {
            "method": method, "path": template, "status": status, "code": code, "note": note,
            "request": {"url": shown, "auth": auth_labels.get(token, "không gửi token" if not token else "token"),
                        "contentType": request_type, "range": hdrs.get("Range"),
                        "body": redact(request_body, request=True)},
            "response": shorten(redact(reply)),
        }
    return payload if payload is not None else raw


def make_pdf():
    objects = [b"<</Type/Catalog/Pages 2 0 R>>", b"<</Type/Pages/Kids[3 0 R]/Count 1>>",
               b"<</Type/Page/Parent 2 0 R/MediaBox[0 0 200 200]>>"]
    out, offsets = b"%PDF-1.4\n", []
    for i, obj in enumerate(objects, 1):
        offsets.append(len(out))
        out += b"%d 0 obj\n" % i + obj + b"\nendobj\n"
    xref = len(out)
    out += b"xref\n0 4\n0000000000 65535 f \n" + b"".join(b"%010d 00000 n \n" % o for o in offsets)
    return out + b"trailer\n<</Size 4/Root 1 0 R>>\nstartxref\n%d\n%%%%EOF\n" % xref


# --------------------------------------------------------------------------- kịch bản
AU, PB, ME, AD = "/api/v1/public/auth", "/api/v1/public/books", "/api/v1/users/me", "/api/v1/admin"
RF = "/api/v1/reader/files/{token}"
RV = f"{ME}/reviews"
R1 = f"{ME}/reviews/{{reviewId}}"
T = f"{AD}/canary-tokens"
F = f"{AD}/books/{{bookId}}/files"
L = f"{AD}/loans/{{loanId}}"
U = f"{AD}/users/{{userId}}"
CAT = f"{AD}/categories"
run = secrets.token_hex(3)


def address(who):
    return f"{who}-{run}@example.com"


def register(who, expect=200, note="Đăng ký tài khoản mới"):
    return call("post", f"{AU}/register", expect, note,
                body={"email": address(who), "password": PASSWORD, "fullName": f"Người dùng {who}"})


def sign_in(who, label, password=PASSWORD):
    result = call("post", f"{AU}/login", 200, "Đăng nhập đúng email và mật khẩu",
                  body={"email": address(who), "password": password})
    auth_labels[result["accessToken"]] = label
    return result


# 1. Xác thực -----------------------------------------------------------------
register("nomail", 503, "Mail server không hoạt động")
start_mail_sink()
register("admin")
register("admin", 409, "Email đã đăng ký")
for who in ("reader", "other", "banned", "googler", "second"):
    register(who)
call("post", f"{AU}/login", 403, "Email chưa xác thực", body={"email": address("reader"), "password": PASSWORD})
call("post", f"{AU}/email-verification/confirm", 400, "Mã OTP sai",
     body={"email": address("reader"), "code": "000000"})
otp = re.search(r"\b(\d{6})\b", mail_text(address("reader"))).group(1)
if otp == "000000":
    sys.exit("OTP trùng giá trị dùng để thử sai; chạy lại.")
call("post", f"{AU}/email-verification/confirm", 200, "Mã OTP lấy từ email",
     body={"email": address("reader"), "code": otp})
call("post", f"{AU}/email-verification/resend", 200, "Yêu cầu gửi lại", body={"email": address("other")})
sql(f"update app_user set email_verified=true where email like '%-{run}@example.com'")
sql(f"update app_user set role='ADMIN' where email='{address('admin')}'")

login = {w: sign_in(w, label) for w, label in (
    ("admin", "token ADMIN"), ("reader", "token bạn đọc"), ("other", "token bạn đọc khác"),
    ("banned", "token tài khoản bị khóa"), ("googler", "token tài khoản Google"), ("second", "token bạn đọc thứ hai"))}
A, R, O, B, G, S = (login[w]["accessToken"] for w in ("admin", "reader", "other", "banned", "googler", "second"))
ids = {w: v["user"]["id"] for w, v in login.items()}

call("post", f"{AU}/login", 401, "Sai mật khẩu", body={"email": address("reader"), "password": "sai-mat-khau"})
call("post", f"{AU}/google", 401, "ID token không hợp lệ", body={"idToken": "token-khong-hop-le"})
rotated = call("post", f"{AU}/refresh", 200, "Refresh token còn hạn",
               body={"refreshToken": login["second"]["refreshToken"]})
call("post", f"{AU}/refresh", 401, "Refresh token sai", body={"refreshToken": "token-sai"})
call("post", f"{AU}/logout", 204, "Đăng xuất", body={"refreshToken": rotated["refreshToken"]})
call("post", f"{AU}/password-reset/request", 200, "Email đã đăng ký", body={"email": address("second")})
reset = re.search(r"token=([\w.~-]+)", mail_text(address("second"), "reset-password")).group(1)
call("post", f"{AU}/password-reset/confirm", 400, "Token đặt lại sai hoặc đã dùng",
     body={"token": "token-sai-hoan-toan", "newPassword": PASSWORD})
call("post", f"{AU}/password-reset/confirm", 200, "Token lấy từ email",
     body={"token": reset, "newPassword": PASSWORD + "3"})

# Tài khoản chỉ đăng nhập bằng Google (mô phỏng bằng cách xóa mật khẩu trong DB tạm).
sql(f"update app_user set password_hash=null, google_subject='gg-{run}' where email='{address('googler')}'")
call("post", f"{AU}/login", 409, "Tài khoản chỉ đăng nhập bằng Google",
     body={"email": address("googler"), "password": PASSWORD})
call("put", f"{ME}/password", 409, "Tài khoản chỉ đăng nhập bằng Google", G,
     body={"currentPassword": PASSWORD, "newPassword": PASSWORD + "4"})

# 2. Hồ sơ --------------------------------------------------------------------
call("get", ME, 200, "Xem hồ sơ", R)
call("patch", ME, 200, "Đổi họ tên", R, body={"fullName": "Nguyễn Văn Đọc"})
call("put", f"{ME}/password", 400, "Mật khẩu hiện tại sai", R,
     body={"currentPassword": "sai-mat-khau", "newPassword": PASSWORD})
call("put", f"{ME}/password", 200, "Đổi mật khẩu đúng", O,
     body={"currentPassword": PASSWORD, "newPassword": PASSWORD + "2"})
O = sign_in("other", "token bạn đọc khác", PASSWORD + "2")["accessToken"]

# 3. Danh mục và sách ---------------------------------------------------------
cat = call("post", CAT, 201, "Tên thể loại mới", A, body={"name": f"Công nghệ {run}"})
call("post", CAT, 409, "Tên đã tồn tại", A, body={"name": cat["name"]})
cat2 = call("post", CAT, 201, "Tên thể loại mới", A, body={"name": f"Tạm {run}"})
call("put", CAT + "/{id}", 200, "Đổi tên", A, body={"name": f"Tạm 2 {run}"}, id=cat2["id"])
call("put", CAT + "/{id}", 409, "Đổi sang tên đã tồn tại", A, body={"name": cat["name"]}, id=cat2["id"])
call("put", CAT + "/{id}", 404, "Thể loại không tồn tại", A, body={"name": f"X {run}"}, id=NIL)
MERGE = f"{AD}/category-merges"
call("post", MERGE, 422, "Gộp vào chính nó", A, body={"sourceId": cat2["id"], "targetId": cat2["id"]})
call("post", MERGE, 404, "Thể loại nguồn không tồn tại", A, body={"sourceId": NIL, "targetId": cat["id"]})
call("post", MERGE, 200, "Gộp hai thể loại", A, body={"sourceId": cat2["id"], "targetId": cat["id"]})
cat3 = call("post", CAT, 201, "Tên thể loại mới", A, body={"name": f"Xóa {run}"})
call("delete", CAT + "/{id}", 204, "Xóa thể loại rỗng", A, id=cat3["id"])
call("delete", CAT + "/{id}", 404, "Thể loại không tồn tại", A, id=NIL)

isbn = str(9780000000000 + int(run, 16))[:13]
isbn2 = str(int(isbn) + 1)


def book_body(title, **extra):
    return {"title": title, "totalCopies": 3, "categories": [cat["name"]], "language": "vi",
            "publishedYear": 2024, "pageCount": 120, **extra}


book = call("post", f"{AD}/books", 201, "Đủ thông tin hợp lệ", A, body=book_body(f"Kiến trúc SOA {run}", isbn13=isbn))
bid = book["id"]
book2 = call("post", f"{AD}/books", 201, "Đủ thông tin hợp lệ", A, body=book_body(f"REST API {run}", isbn13=isbn2))
bid2 = book2["id"]
call("delete", CAT + "/{id}", 409, "Thể loại còn sách", A, id=cat["id"])
for method, template, extra in (("post", f"{AD}/books", {}), ("put", f"{AD}/books/{{bookId}}", {"bookId": bid2})):
    call(method, template, 409, "ISBN-13 đã thuộc sách khác", A,
         body=book_body("Trùng ISBN", isbn13=isbn), **extra)
    call(method, template, 422, "ISBN-13 không phải 13 chữ số", A, body=book_body("Sai ISBN", isbn13="abc"), **extra)
    call(method, template, 422, "Năm xuất bản ngoài khoảng", A, body=book_body("Sai năm", publishedYear=1), **extra)
B1 = f"{AD}/books/{{bookId}}"
call("put", B1, 200, "Cập nhật thông tin", A, body=book_body(f"Kiến trúc SOA {run} (tái bản)", isbn13=isbn), bookId=bid)
call("put", B1, 404, "Sách không tồn tại", A, body=book_body("Không có"), bookId=NIL)
C = B1 + "/copies"
call("patch", C, 200, "Số bản hợp lệ", A, body={"totalCopies": 3, "availableCopies": 3}, bookId=bid)
call("patch", C, 422, "Số bản còn lớn hơn tổng số", A, body={"totalCopies": 1, "availableCopies": 2}, bookId=bid)
call("patch", C, 404, "Sách không tồn tại", A, body={"totalCopies": 1, "availableCopies": 1}, bookId=NIL)
RETIRED, ACTIVE = {"status": "RETIRED"}, {"status": "ACTIVE"}
call("patch", B1, 200, "Ngừng lưu hành", A, body=RETIRED, bookId=bid)
call("post", f"{ME}/loans", 422, "Sách đã ngừng lưu hành", R, body={"bookId": bid})
call("patch", B1, 200, "Kích hoạt lại", A, body=ACTIVE, bookId=bid)
call("patch", B1, 404, "Sách không tồn tại", A, body=RETIRED, bookId=NIL)
call("patch", C, 200, "Số bản hợp lệ", A, body={"totalCopies": 3, "availableCopies": 0}, bookId=bid2)
call("post", f"{ME}/loans", 422, "Sách đã hết bản", R, body={"bookId": bid2})
call("patch", C, 200, "Số bản hợp lệ", A, body={"totalCopies": 3, "availableCopies": 3}, bookId=bid2)
call("get", f"{AD}/books", 200, "Tìm theo tên", A, query={"q": run})
call("get", PB, 200, "Tìm theo từ khóa, còn sách", query={"q": run, "availability": "available", "sort": "title,asc"})
call("get", "/api/v1/public/categories", 200, "Danh sách thể loại")
call("get", CAT, 200, "Danh sách thể loại kèm số sách", A)
call("get", f"{PB}/{{bookId}}", 200, "Sách tồn tại", bookId=bid)
call("get", f"{PB}/{{bookId}}", 404, "Sách không tồn tại", bookId=NIL)

# 4. Tệp PDF ------------------------------------------------------------------
pdf = make_pdf()


def upload(book_id, kind, expect, note, content=pdf, filename="giao-trinh.pdf", ctype="application/pdf"):
    return call("post", F, expect, note, A, bookId=book_id,
                files={"kind": (None, kind.encode(), None), "file": (filename, content, ctype)})


ACCESS = f"{ME}/books/{{bookId}}/reading-links"
call("post", ACCESS, 409, "Sách chưa có tệp PREVIEW", R, body={"purpose": "PREVIEW"}, bookId=bid)
full = upload(bid, "FULL", 201, "PDF hợp lệ")
preview = upload(bid, "PREVIEW", 201, "PDF hợp lệ")
upload(bid, "FULL", 415, "Tệp không phải PDF", b"hello", "ghi-chu.txt", "text/plain")
upload(bid, "FULL", 422, "Nội dung không đọc được như PDF", b"hello")
upload(bid, "FULL", 413, "Tệp vượt giới hạn (lúc thử đặt 1 MB)", pdf + b"0" * (1024 * 1024 + 2048))
upload(NIL, "FULL", 404, "Sách không tồn tại")
call("get", F, 200, "Danh sách tệp", A, bookId=bid)
call("get", F, 404, "Sách không tồn tại", A, bookId=NIL)
call("get", F + "/{fileId}/content", 200, "Tải tệp đang hoạt động", A, bookId=bid, fileId=full["id"])
for method, template in (("get", F + "/{fileId}/content"), ("delete", F + "/{fileId}")):
    call(method, template, 404, "Tệp không tồn tại", A, bookId=bid, fileId=NIL)

# 5. Mượn sách và canary ------------------------------------------------------
RA = f"{ME}/books/{{bookId}}/reading-access"
call("post", ACCESS, 403, "Chưa mượn sách", R, body={"purpose": "READ"}, bookId=bid)
loan = call("post", f"{ME}/loans", 201, "Sách còn bản", R, body={"bookId": bid})
lid = loan["id"]
call("post", f"{ME}/loans", 409, "Đang mượn cuốn này", R, body={"bookId": bid})
call("post", f"{ME}/loans", 404, "Sách không tồn tại", R, body={"bookId": NIL})
call("get", f"{ME}/loans", 200, "Lọc lượt đang mượn", R, query={"status": "ACTIVE"})
RENEW = f"{ME}/loans/{{loanId}}/renewals"
call("post", RENEW, 201, "Gia hạn lần đầu", R, loanId=lid)
call("post", RENEW, 409, "Đã hết lượt gia hạn", R, loanId=lid)
call("get", RA, 200, "Đang mượn sách", R, bookId=bid)
call("get", RA, 404, "Sách không tồn tại", R, bookId=NIL)
call("post", ACCESS, 404, "Sách không tồn tại", R, body={"purpose": "PREVIEW"}, bookId=NIL)


def issue(book_id, purpose="READ", token=None, note="Đủ quyền đọc"):
    link = call("post", ACCESS, 201, note, token or R, body={"purpose": purpose}, bookId=book_id)
    value = link["url"].rsplit("/", 1)[-1]
    canary_tokens.add(value)
    return value


canary = issue(bid)
def read(value, expect, note, template=RF, method="get", **kw):
    """Gọi API reader. "token" ở đây là tham số đường dẫn (canary token), không phải header đăng nhập."""
    concrete = template.replace("{token}", value)
    SPEC["paths"][concrete] = SPEC["paths"][template]
    before = set(records)
    call(method, concrete, expect, note, **kw)
    del SPEC["paths"][concrete]
    for key in set(records) - before:
        record = records.pop(key)
        record["path"] = template
        record["request"]["url"] = template.replace("{token}", "<canary-token>")
        records.setdefault(f"{method} {template} {record['status']} {record['code']}".strip(), record)


EV = RF + "/events"
read(canary, 200, "Token còn hạn, tải toàn bộ")
read(canary, 206, "Tải 10 byte đầu", headers={"Range": "bytes=0-9"})
read("cnr-khong-ton-tai", 404, "Token không tồn tại")
read(canary, 204, "Sự kiện mở sách", template=EV, method="post", form={"event": "OPEN", "detail": "mở trình đọc"})
read(canary, 400, "Loại sự kiện không hợp lệ", template=EV, method="post", form={"event": "BAD"})
read(canary, 400, "Thiếu tham số event", template=EV, method="post", form={})

page = call("get", T, 200, "Lọc token còn hạn của sách", A, query={"status": "ACTIVE", "bookId": bid})
tid = page["content"][0]["id"]
call("get", T + "/groups", 200, "Gom theo người đọc và sách", A)
call("get", T + "/{tokenId}", 200, "Token tồn tại", A, tokenId=tid)
call("get", T + "/{tokenId}/accesses", 200, "Token đã được đọc", A, tokenId=tid)
call("get", T + "/{tokenId}/events", 200, "Token có sự kiện", A, tokenId=tid)
call("get", T + "/matches", 200, "Tra theo token đầy đủ", A, query={"value": canary})
call("get", T + "/matches", 400, "Tiền tố ngắn hơn 6 ký tự", A, query={"value": "ab"})
call("get", T + "/matches", 400, "Thiếu tham số value", A)
for suffix in ("", "/accesses", "/events"):
    call("get", T + "/{tokenId}" + suffix, 404, "Token không tồn tại", A, tokenId=NIL)
call("patch", T + "/{tokenId}", 404, "Token không tồn tại", A, body={"status": "REVOKED"}, tokenId=NIL)
call("patch", T + "/{tokenId}", 400, "Trạng thái khác REVOKED", A, body={"status": "ACTIVE"}, tokenId=tid)
call("patch", T + "/{tokenId}", 200, "Thu hồi token", A, body={"status": "REVOKED", "reason": "ADMIN"}, tokenId=tid)
read(canary, 410, "Token đã bị thu hồi")

expired = issue(bid)
sql("update canary_token set issued_at=now()-interval '2 hours', expires_at=now()-interval '1 hour' "
    "where id=(select id from canary_token order by issued_at desc limit 1)")
read(expired, 410, "Token đã hết hạn")

blocked = issue(bid)
call("patch", B1, 200, "Ngừng lưu hành", A, body=RETIRED, bookId=bid)
read(blocked, 403, "Sách đã ngừng lưu hành")
call("patch", B1, 200, "Kích hoạt lại", A, body=ACTIVE, bookId=bid)

upload(bid2, "PREVIEW", 201, "PDF hợp lệ")
lost_file = issue(bid2, "PREVIEW")
for stored in (STORAGE_ROOT / "books" / bid2).glob("*.pdf"):
    stored.unlink()
read(lost_file, 410, "Tệp PDF không còn trên đĩa")

limited = issue(bid)
for _ in range(121):
    status_expected = 200 if _ < 120 else 429
    read(limited, status_expected, "Quá 120 request/phút" if _ >= 120 else "Token còn hạn")
call("post", f"{AD}/canary-token-revocations", 200, "Thu hồi mọi token của bạn đọc", A, body={"userId": ids["reader"]})
for attempt in range(11):
    call("post", ACCESS, 201 if attempt < 10 else 429,
         "Đủ quyền đọc" if attempt < 10 else "Quá 10 lần/phút", O, body={"purpose": "PREVIEW"}, bookId=bid)
call("delete", F + "/{fileId}", 204, "Lưu trữ tệp", A, bookId=bid, fileId=preview["id"])

# 6. Trả sách, quá hạn, mất sách ----------------------------------------------
RET = f"{ME}/loans/{{loanId}}/return-request"
REJECT = L + "/return-request"
RETURNED, LOST = {"status": "RETURNED"}, {"status": "LOST"}
call("put", RET, 404, "Lượt mượn của người khác", O, loanId=lid)
call("put", RET, 200, "Gửi yêu cầu trả", R, loanId=lid)
call("delete", REJECT, 200, "Từ chối yêu cầu trả", A, loanId=lid)
call("delete", REJECT, 409, "Lượt mượn không chờ trả", A, loanId=lid)
call("patch", C, 200, "Số bản hợp lệ", A, body={"totalCopies": 3, "availableCopies": 3}, bookId=bid)
call("patch", L, 422, "Số bản còn đã bằng tổng số", A, body=RETURNED, loanId=lid)
call("patch", L, 422, "Không còn bản đang mượn để trừ", A, body=LOST, loanId=lid)
call("patch", C, 200, "Số bản hợp lệ", A, body={"totalCopies": 3, "availableCopies": 2}, bookId=bid)
call("patch", L, 400, "Trạng thái do hệ thống tự chuyển", A, body={"status": "OVERDUE"}, loanId=lid)
call("patch", L, 200, "Xác nhận đã trả", A, body=RETURNED, loanId=lid)
call("patch", L, 409, "Lượt mượn đã đóng", A, body=RETURNED, loanId=lid)
call("put", RET, 409, "Lượt mượn đã đóng", R, loanId=lid)
call("post", RENEW, 409, "Lượt mượn đã đóng", R, loanId=lid)
call("put", RET, 404, "Lượt mượn không tồn tại", R, loanId=NIL)
call("post", RENEW, 404, "Lượt mượn không tồn tại", R, loanId=NIL)
second_loan = call("post", f"{ME}/loans", 201, "Sách còn bản", O, body={"bookId": bid})
call("patch", L, 200, "Báo mất sách", A, body=LOST, loanId=second_loan["id"])
call("patch", L, 200, "Tìm lại được sách đã báo mất", A, body=RETURNED, loanId=second_loan["id"])
call("patch", L, 404, "Lượt mượn không tồn tại", A, body=RETURNED, loanId=NIL)
call("delete", REJECT, 404, "Lượt mượn không tồn tại", A, loanId=NIL)
call("get", L, 404, "Lượt mượn không tồn tại", A, loanId=NIL)
call("get", f"{AD}/loans", 200, "Danh sách lượt mượn", A)
call("get", L, 200, "Lượt mượn tồn tại", A, loanId=lid)
call("get", f"{AD}/users/{{userId}}/loans", 200, "Lịch sử mượn", A, userId=ids["reader"])
overdue = call("post", f"{ME}/loans", 201, "Sách còn bản", O, body={"bookId": bid2})
sql("update loan set borrowed_at=now()-interval '30 days', due_at=now()-interval '10 days' "
    f"where id='{overdue['id']}'")
call("post", f"{AD}/loans/overdue-scans", 200, "Có một lượt quá hạn", A)

# 7. Đánh giá -----------------------------------------------------------------
ELIG = f"{ME}/books/{{bookId}}/review-eligibility"
call("get", ELIG, 200, "Đã mượn và đã trả", R, bookId=bid)
call("get", ELIG, 404, "Sách không tồn tại", R, bookId=NIL)
call("post", RV, 422, "Bình luận ngắn hơn 10 ký tự", R, body={"bookId": bid, "rating": 5, "comment": "ngắn"})
call("post", RV, 403, "Chưa từng trả cuốn sách", R, body={"bookId": bid2, "rating": 5})
call("post", RV, 404, "Sách không tồn tại", R, body={"bookId": NIL, "rating": 5})
review = call("post", RV, 201, "Đủ điều kiện", R,
              body={"bookId": bid, "rating": 5, "comment": "Sách trình bày rõ ràng, dễ theo dõi."})
rid = review["id"]
call("post", RV, 409, "Đã đánh giá cuốn này", R, body={"bookId": bid, "rating": 5})
call("get", RV, 200, "Đánh giá của tôi cho một cuốn sách", R, query={"bookId": bid})
call("get", RV, 200, "Có đánh giá", R)
call("put", R1, 200, "Chủ đánh giá sửa", R, body={"rating": 4, "comment": "Nội dung đủ mười ký tự"}, reviewId=rid)
call("put", R1, 422, "Bình luận ngắn hơn 10 ký tự", R, body={"rating": 4, "comment": "ngắn"}, reviewId=rid)
call("put", R1, 403, "Sửa đánh giá của người khác", O, body={"rating": 1}, reviewId=rid)
call("delete", R1, 403, "Xóa đánh giá của người khác", O, reviewId=rid)
call("put", R1, 404, "Đánh giá không tồn tại", R, body={"rating": 1}, reviewId=NIL)
call("delete", R1, 404, "Đánh giá không tồn tại", R, reviewId=NIL)
call("get", f"{PB}/{{bookId}}/reviews", 200, "Sách có đánh giá", bookId=bid)
call("get", f"{PB}/{{bookId}}/reviews/stats", 200, "Sách có đánh giá", bookId=bid)
for suffix in ("", "/stats"):
    call("get", f"{PB}/{{bookId}}/reviews{suffix}", 404, "Sách không tồn tại", bookId=NIL)
AR = f"{AD}/reviews/{{reviewId}}"
call("get", f"{AD}/reviews", 200, "Danh sách đánh giá", A)
HIDDEN, VISIBLE = {"status": "HIDDEN_BY_ADMIN"}, {"status": "VISIBLE"}
call("patch", AR, 204, "Ẩn đánh giá", A, body=HIDDEN, reviewId=rid)
call("put", R1, 422, "Đánh giá đang bị ẩn", R, body={"rating": 4}, reviewId=rid)
call("patch", AR, 204, "Khôi phục", A, body=VISIBLE, reviewId=rid)
call("patch", AR, 400, "Trạng thái không đổi được bằng tay", A, body={"status": "DELETED"}, reviewId=rid)
call("delete", R1, 204, "Chủ đánh giá xóa", R, reviewId=rid)
rid2 = call("post", RV, 201, "Đủ điều kiện", R, body={"bookId": bid, "rating": 3})["id"]
call("delete", AR, 204, "Admin xóa", A, reviewId=rid2)
call("patch", AR, 404, "Đánh giá không tồn tại", A, body=HIDDEN, reviewId=NIL)
call("delete", AR, 404, "Đánh giá không tồn tại", A, reviewId=NIL)

# 8. Sự kiện bảo mật, thống kê, người dùng ------------------------------------
SE = "/api/v1/security-events"
call("post", SE, 202, "Trình duyệt báo thao tác in", R,
     body={"eventType": "PRINT_ATTEMPT", "severity": "MEDIUM", "pageUrl": f"/books/{bid}", "bookId": bid})
call("get", f"{AD}/security-events", 200, "Lọc theo mức độ và người dùng", A,
     query={"severity": "MEDIUM", "userId": ids["reader"]})
call("get", f"{AD}/stats/overview", 200, "Số liệu tổng quan", A)
call("get", f"{AD}/users", 200, "Tìm bạn đọc", A, query={"q": run, "role": "USER"})
call("get", U, 200, "Người dùng tồn tại", A, userId=ids["reader"])
call("get", U, 404, "Người dùng không tồn tại", A, userId=NIL)
SUSPENDED = {"status": "SUSPENDED"}
call("patch", U, 422, "Tự khóa chính mình", A, body=SUSPENDED, userId=ids["admin"])
call("patch", U, 422, "Tự hạ quyền chính mình", A, body={"role": "USER"}, userId=ids["admin"])
call("patch", U, 400, "Không gửi trường nào", A, body={}, userId=ids["second"])
call("patch", U, 200, "Khóa tài khoản", A, body=SUSPENDED, userId=ids["banned"])
call("post", f"{AU}/login", 403, "Tài khoản bị khóa", body={"email": address("banned"), "password": PASSWORD})
call("patch", U, 200, "Mở khóa", A, body={"status": "ACTIVE"}, userId=ids["second"])
call("patch", U, 200, "Cấp quyền admin", A, body={"role": "ADMIN"}, userId=ids["second"])
call("patch", U, 200, "Hạ quyền admin", A, body={"role": "USER"}, userId=ids["second"])
call("patch", U, 404, "Người dùng không tồn tại", A, body={"status": "ACTIVE"}, userId=NIL)

# 9. Quét lỗi chung: 400, 401, 403 --------------------------------------------
BAD_BEARER = "token-khong-hop-le"
auth_labels[BAD_BEARER] = "token không hợp lệ"
SAMPLE = {"bookId": bid, "fileId": full["id"], "loanId": lid, "userId": ids["reader"], "reviewId": NIL,
          "tokenId": tid, "id": cat["id"]}
for method, template in ALL:
    operation = SPEC["paths"][template][method]
    if not operation["security"]:
        user = None
    else:
        user = A if template.startswith(AD + "/") else R
    path_names = re.findall(r"{(\w+)}", template)
    good = {name: SAMPLE.get(name, "x") for name in path_names}
    if template.startswith("/api/v1/reader/"):
        # Đường dẫn reader có tham số {token}, gọi qua read() để không đụng token đăng nhập.
        read("cnr-khong-ton-tai", 401, "Gửi kèm Bearer token không hợp lệ", template=template, method=method,
             token=BAD_BEARER)
    elif not operation["security"]:
        call(method, template, 401, "Gửi kèm Bearer token không hợp lệ", BAD_BEARER, **good)
    if operation["security"]:
        call(method, template, 401, "Không gửi token", **good)
        call(method, template, 403, "Tài khoản đã bị khóa", B, **good)
        if template.startswith(AD + "/"):
            call(method, template, 403, "Token không có quyền ADMIN", R, **good)
    bad_request = operation["responses"].get("400")
    if not bad_request or template.startswith("/api/v1/reader/") or template.endswith("/matches"):
        continue
    schema = json.dumps(bad_request["content"]["application/json"]["schema"])
    raw_types = [t for t in operation.get("requestBody", {}).get("content", {})
                 if t.startswith("image/") or t == "text/plain"]
    if ("SpringError" in schema or "VALIDATION_FAILED" in bad_request["description"]) and not raw_types:
        parameters = operation.get("parameters", [])
        uuid_path = next((p["name"] for p in parameters if p["in"] == "path" and p["schema"].get("format") == "uuid"), None)
        bad_query = next((p["name"] for p in parameters if p["in"] == "query"
                          and (p["schema"].get("format") == "uuid" or "enum" in p["schema"])
                          and p["name"] != "availability"), None)
        if "multipart/form-data" in operation.get("requestBody", {}).get("content", {}):
            call(method, template, 400, "Thiếu phần kind", user, files={"file": ("a.pdf", pdf, "application/pdf")}, **good)
        elif uuid_path:
            call(method, template, 400, f"{uuid_path} không phải UUID", user, **{**good, uuid_path: "abc"})
        elif bad_query:
            call(method, template, 400, f"{bad_query} không hợp lệ", user, query={bad_query: "abc"}, **good)
    content = operation.get("requestBody", {}).get("content", {})
    if "ApiError" in schema and "application/json" in content:
        name = content["application/json"]["schema"]["$ref"].rsplit("/", 1)[-1]
        if SPEC["components"]["schemas"][name].get("required"):
            call(method, template, 400, "Thiếu trường bắt buộc", user, body={}, **good)
        else:
            call(method, template, 400, "JSON sai cú pháp", user, raw_body="{", **good)

# --------------------------------------------------------------------------- kết quả
for record in records.values():
    record["response"] = redact(record["response"])
    record["request"]["url"] = redact(record["request"]["url"])
output = {
    "capturedAt": datetime.now(timezone.utc).strftime("%Y-%m-%dT%H:%M:%SZ"),
    "note": "Request/response thật từ backend chạy với database tạm. Token và mật khẩu đã được che; danh sách rút còn 2 phần tử.",
    "records": [records[k] for k in sorted(records)],
}
leaked = [t for t in canary_tokens if t in json.dumps(output)]
if leaked or re.search(r"eyJ[\w-]{10,}\.", json.dumps(output)) or PASSWORD in json.dumps(output):
    sys.exit("Còn token hoặc mật khẩu chưa che, không ghi file.")
if not problems:
    (DOCS / "examples.json").write_text(json.dumps(output, ensure_ascii=False, indent=1) + "\n",
                                        encoding="utf-8", newline="\n")
success = {(r["method"], r["path"]) for r in records.values() if r["status"] < 300}
print(f"calls={calls} cases={len(records)} success={len(success)}/{len(ALL)} problems={len(problems)}")
print("chưa có ca thành công:", [x for x in ALL if x not in success])
for problem in problems:
    print(" -", problem)
sys.exit(1 if problems else 0)
