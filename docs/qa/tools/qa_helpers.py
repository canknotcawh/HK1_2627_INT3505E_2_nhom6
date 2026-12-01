#!/usr/bin/env python3
"""Helper cho bộ kiểm thử API LMS (docs/qa/tools/api_qa.sh).

  qa_helpers.py pdf <file> [pages]   tạo PDF hợp lệ để upload
  qa_helpers.py otp                  mã OTP mới nhất trong mail đã bắt
  qa_helpers.py reset                token đặt lại mật khẩu mới nhất
  qa_helpers.py verify               token xác thực email mới nhất
  qa_helpers.py count                số message đã bắt

Mail đọc từ $QA_MAIL_LOG (mặc định /tmp/lms-mail.log) do fake_smtp.py ghi.
"""
import email
import os
import re
import sys

MAIL_LOG = os.environ.get("QA_MAIL_LOG", "/tmp/lms-mail.log")


def make_pdf(path, pages):
    font_id = 3 + pages
    kids = " ".join(f"{3 + i} 0 R" for i in range(pages))
    objects = [
        "<< /Type /Catalog /Pages 2 0 R >>",
        f"<< /Type /Pages /Kids [{kids}] /Count {pages} >>",
    ]
    for i in range(pages):
        objects.append(
            f"<< /Type /Page /Parent 2 0 R /MediaBox [0 0 300 300] "
            f"/Resources << /Font << /F1 {font_id} 0 R >> >> /Contents {4 + pages + i} 0 R >>"
        )
    objects.append("<< /Type /Font /Subtype /Type1 /BaseFont /Helvetica >>")

    out = bytearray(b"%PDF-1.4\n")
    offsets = {}
    for idx, body in enumerate(objects, start=1):
        offsets[idx] = len(out)
        out += f"{idx} 0 obj\n{body}\nendobj\n".encode()
    for i in range(pages):
        idx = 4 + pages + i
        data = f"BT /F1 18 Tf 40 250 Td (LMS QA fixture - page {i + 1}) Tj ET".encode()
        offsets[idx] = len(out)
        out += f"{idx} 0 obj\n<< /Length {len(data)} >>\nstream\n".encode() + data + b"\nendstream\nendobj\n"

    xref_at = len(out)
    total = len(offsets) + 1
    out += f"xref\n0 {total}\n".encode() + b"0000000000 65535 f \n"
    for idx in range(1, total):
        out += f"{offsets[idx]:010d} 00000 n \n".encode()
    out += f"trailer\n<< /Size {total} /Root 1 0 R >>\nstartxref\n{xref_at}\n%%EOF\n".encode()
    with open(path, "wb") as fh:
        fh.write(out)
    print(f"wrote {path} ({len(out)} bytes, {pages} pages)")


def mail_text():
    with open(MAIL_LOG, encoding="utf-8", errors="replace") as fh:
        raw = fh.read()
    blocks = re.findall(r"===== MESSAGE =====\n(.*?)\n===== END =====", raw, re.S)
    texts = []
    for block in blocks:
        msg = email.message_from_string(block)
        for part in msg.walk():
            if part.get_content_maintype() == "multipart":
                continue
            payload = part.get_payload(decode=True)
            if payload:
                texts.append(payload.decode(part.get_content_charset() or "utf-8", "replace"))
    return blocks, "\n".join(texts)


if __name__ == "__main__":
    what = sys.argv[1] if len(sys.argv) > 1 else "help"
    if what == "pdf":
        make_pdf(sys.argv[2], int(sys.argv[3]) if len(sys.argv) > 3 else 2)
    elif what == "count":
        print(len(mail_text()[0]))
    elif what in ("otp", "reset", "verify"):
        pattern = {
            "otp": r"Mã xác minh của bạn là (\d{6})",
            "reset": r"reset-password\?token=([A-Za-z0-9_\-]+)",
            "verify": r"verify-email\?token=([A-Za-z0-9_\-]+)",
        }[what]
        hits = re.findall(pattern, mail_text()[1])
        print(hits[-1] if hits else "")
    else:
        print(__doc__)
