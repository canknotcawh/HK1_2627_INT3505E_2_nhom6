#!/usr/bin/env python3
"""Kiem tra luong email xac minh tren backend that + PostgreSQL test + Mailpit.

Chi dung DB test rieng (DB_NAME) va SMTP gia/Mailpit. Khong cham DB dev hay production.
Ghi bang chung JSONL vao bien OUT; tra exit 0 khi tat ca kich ban va bat bien dat.
"""
import hashlib
import json
import os
import re
import subprocess
import sys
import time
import urllib.error
import urllib.request
from datetime import datetime
from uuid import uuid4

BASE_GOOD = os.environ.get("BASE_GOOD", "http://127.0.0.1:8182")
BASE_DOWN = os.environ.get("BASE_DOWN", "http://127.0.0.1:8183")
MAILPIT = os.environ.get("MAILPIT", "http://127.0.0.1:8025")
OUT = os.environ.get("OUT", "/tmp/email-flow-evidence.jsonl")
PGHOST = os.environ.get("DB_HOST", "127.0.0.1")
PGPORT = os.environ.get("DB_PORT", "5432")
PGDB = os.environ.get("DB_NAME", "lms_it_email_d2287ef")
PGUSER = os.environ.get("DB_USER", "lms_test")
PGPASSWORD = os.environ.get("DB_PASSWORD", "lms_test")
PASSWORD = "Secret123!"
PASS_COUNT = 0


def check(condition, message):
    global PASS_COUNT
    if not condition:
        raise AssertionError(message)
    PASS_COUNT += 1


def http(method, url, payload=None):
    data = None if payload is None else json.dumps(payload).encode("utf-8")
    req = urllib.request.Request(url, data=data, method=method)
    if payload is not None:
        req.add_header("Content-Type", "application/json")
    try:
        with urllib.request.urlopen(req, timeout=15) as resp:
            body = resp.read().decode("utf-8", "replace")
            return resp.status, parse_body(body)
    except urllib.error.HTTPError as e:
        body = e.read().decode("utf-8", "replace")
        return e.code, parse_body(body)


def parse_body(body):
    try:
        return json.loads(body)
    except Exception:
        return body


def post(base, path, payload):
    return http("POST", base + path, payload)


def sql(query):
    env = dict(os.environ, PGPASSWORD=PGPASSWORD)
    out = subprocess.run(
        ["psql", "-h", PGHOST, "-p", PGPORT, "-U", PGUSER, "-d", PGDB, "-v", "ON_ERROR_STOP=1",
         "-At", "-c", query],
        env=env, check=True, capture_output=True, text=True).stdout.strip()
    return out


def sql_json(query):
    line = sql(query)
    return json.loads(line) if line else None


def sql_rows(query):
    return [json.loads(line) for line in sql(query).splitlines() if line]


def esc(value):
    return value.replace("'", "''")


def user_state(email):
    return sql_json(
        "select row_to_json(t) from (select id, email, full_name, role, status, email_verified,"
        " password_hash is not null as has_password from app_user where email = '%s') t"
        % esc(email))


def user_count(email):
    return int(sql("select count(*) from app_user where email = '%s'" % esc(email)))


def challenge_state(email):
    return sql_json(
        "select row_to_json(t) from (select c.id, c.user_id, c.otp_hash, c.token_hash,"
        " c.failed_attempts, c.consumed_at, c.last_sent_at, c.created_at, c.updated_at, c.expires_at"
        " from email_verification_challenge c join app_user u on u.id = c.user_id"
        " where u.email = '%s') t" % esc(email))


def challenge_count(email):
    return int(sql(
        "select count(*) from email_verification_challenge c join app_user u on u.id = c.user_id"
        " where u.email = '%s'" % esc(email)))


def sha256(value):
    return hashlib.sha256(value.encode("utf-8")).hexdigest()


def reset_mail():
    http("DELETE", MAILPIT + "/api/v1/messages")
    check(mail_count() == 0, "Mailpit phai rong sau khi xoa")


def mail_count():
    status, body = http("GET", MAILPIT + "/api/v1/messages")
    check(status == 200, "Mailpit API messages tra 200")
    return body["total"]


def wait_mail(expected, timeout=8.0):
    deadline = time.time() + timeout
    while time.time() < deadline:
        if mail_count() == expected:
            return
        time.sleep(0.2)
    raise AssertionError("Mailpit co %d message, mong doi %d" % (mail_count(), expected))


def mail_details():
    status, body = http("GET", MAILPIT + "/api/v1/messages")
    check(status == 200, "Mailpit API messages tra 200")
    details = []
    for item in body["messages"]:
        st, detail = http("GET", MAILPIT + "/api/v1/message/" + item["ID"])
        check(st == 200, "Mailpit API message detail tra 200")
        details.append(detail)
    return details


def decode_mail_text(detail):
    text = detail.get("Text") or ""
    if not text:
        text = detail.get("HTML") or ""
        text = text.replace("=\r\n", "").replace("=\n", "").replace("=3D", "=")
    return text


def parse_code_token(detail):
    text = decode_mail_text(detail)
    code_match = re.search(r"Mã xác minh của bạn là (\d{6})", text)
    if not code_match:
        code_match = re.search(r"\b(\d{6})\b", text)
    token_match = re.search(r"token=([A-Za-z0-9_\-]+)", text)
    if not code_match or not token_match:
        raise AssertionError("Khong doc duoc OTP/token tu mail: %r" % text[:500])
    return code_match.group(1), token_match.group(1)


def find_mail_for(email, token):
    for detail in mail_details():
        tos = detail.get("To") or []
        if not any((t.get("Address") or "").lower() == email.lower() for t in tos):
            continue
        text = decode_mail_text(detail)
        if ("token=" + token) in text:
            return detail
    return None


def record(scenario, step, **data):
    entry = {"scenario": scenario, "step": step, **data}
    with open(OUT, "a", encoding="utf-8") as f:
        f.write(json.dumps(entry, ensure_ascii=False) + "\n")
    print("[%s] %s -> %s" % (scenario, step, json.dumps(data, ensure_ascii=False)[:400]))


def confirm(base, payload):
    return post(base, "/api/v1/public/auth/email-verification/confirm", payload)


def resend(base, email):
    return post(base, "/api/v1/public/auth/email-verification/resend", {"email": email})


def register(base, email, full_name="QA Reader"):
    return post(base, "/api/v1/public/auth/register",
                {"email": email, "password": PASSWORD, "fullName": full_name})


def unique(tag):
    return "qa-%s-%s@lms.local" % (tag, uuid4().hex[:8])


def scenario_a_happy_path():
    name = "A-dang-ky-xac-minh-dang-nhap"
    email = unique("happy")
    reset_mail()
    st, body = register(BASE_GOOD, email)
    record(name, "register", request={"email": email}, status=st, response=body)
    check(st == 200, "register tra 200")
    user = user_state(email)
    chal = challenge_state(email)
    check(user is not None and user["email_verified"] is False and user["status"] == "ACTIVE"
          and user["has_password"] is True, "user moi: chua xac minh, ACTIVE, co mat khau")
    check(challenge_count(email) == 1 and chal is not None, "co dung 1 challenge")
    check(len(chal["otp_hash"]) == 64 and len(chal["token_hash"]) == 64, "hash dai 64 ky tu")
    check(chal["failed_attempts"] == 0 and chal["consumed_at"] is None, "challenge chua dung, 0 loi")
    created = datetime.fromisoformat(chal["created_at"])
    expires = datetime.fromisoformat(chal["expires_at"])
    ttl = (expires - created).total_seconds()
    check(540 <= ttl <= 660, "TTL challenge ~10 phut (thuc te %ss)" % ttl)
    record(name, "db-after-register", user=user, challenge=chal,
           challenge_count=challenge_count(email))

    wait_mail(1)
    details = mail_details()
    detail = details[0]
    code, token = parse_code_token(detail)
    tos = [t.get("Address") for t in detail.get("To") or []]
    record(name, "mail", count=1, subject=detail.get("Subject"), to=tos,
           otp_detected=bool(re.fullmatch(r"\d{6}", code)), token_length=len(token))
    check(tos == [email], "mail gui dung dia chi")
    check("Xác minh email LMS" in (detail.get("Subject") or ""), "dung tieu de mail")
    check(sha256(code) == chal["otp_hash"], "otp_hash khop SHA-256 cua ma trong mail")
    check(sha256(token) == chal["token_hash"], "token_hash khop SHA-256 cua token trong mail")

    st, body = confirm(BASE_GOOD, {"token": token})
    record(name, "confirm-token", status=st, response=body)
    check(st == 200, "confirm token tra 200")
    user2 = user_state(email)
    chal2 = challenge_state(email)
    check(user2["email_verified"] is True and chal2["consumed_at"] is not None,
          "sau confirm: user da xac minh, challenge da dung")
    check(challenge_count(email) == 1, "khong tao them challenge")
    check(chal2["failed_attempts"] == 0, "failed_attempts van 0")
    record(name, "db-after-confirm", user=user2, challenge=chal2)

    st, body = confirm(BASE_GOOD, {"token": token})
    record(name, "confirm-replay", status=st, response=body)
    check(st == 400 and body.get("code") == "EMAIL_VERIFICATION_INVALID", "token da dung bi tu choi 400")
    check(challenge_state(email)["consumed_at"] == chal2["consumed_at"], "consumed_at khong doi khi replay")

    st, body = post(BASE_GOOD, "/api/v1/public/auth/login",
                    {"email": email, "password": PASSWORD})
    record(name, "login", status=st, response={k: (v if k != "accessToken" and k != "refreshToken" else "<redacted>")
                                               for k, v in body.items()} if isinstance(body, dict) else body)
    check(st == 200 and body.get("accessToken") and body.get("user", {}).get("email") == email,
          "dang nhap sau xac minh tra 200 kem token")
    return email


def scenario_b_resend_cooldown_and_retry():
    name = "B-resend-cooldown-va-retry"
    email = unique("resend")
    reset_mail()
    st, body = register(BASE_GOOD, email)
    check(st == 200, "register tra 200")
    wait_mail(1)
    detail1 = mail_details()[0]
    code1, token1 = parse_code_token(detail1)
    state1 = challenge_state(email)
    record(name, "register", status=st, challenge=state1, mail_count=1)

    st, body = resend(BASE_GOOD, email)
    record(name, "resend-trong-cooldown", status=st, response=body, mail_count=mail_count())
    check(st == 200, "resend trong cooldown tra 200 chung")
    time.sleep(0.4)
    state2 = challenge_state(email)
    check(mail_count() == 1, "trong cooldown khong gui them mail")
    check(challenge_count(email) == 1, "khong tao challenge thu 2")
    check(state2["otp_hash"] == state1["otp_hash"] and state2["token_hash"] == state1["token_hash"]
          and state2["last_sent_at"] == state1["last_sent_at"],
          "trong cooldown challenge khong doi")
    record(name, "db-sau-resend-trong-cooldown", challenge=state2, mail_count=mail_count())

    time.sleep(2.4)
    st, body = resend(BASE_GOOD, email)
    check(st == 200, "resend sau cooldown tra 200")
    wait_mail(2)
    state3 = challenge_state(email)
    details = mail_details()
    new_mail = None
    for detail in details:
        text = decode_mail_text(detail)
        if "token=" in text and ("token=" + token1) not in text:
            new_mail = detail
            break
    check(new_mail is not None, "tim thay mail moi sau resend")
    code3, token3 = parse_code_token(new_mail)
    record(name, "resend-sau-cooldown", status=st, response=body, mail_count=2,
           old_token_hash=state1["token_hash"], new_token_hash=state3["token_hash"])
    check(challenge_count(email) == 1, "resend cap nhat cung 1 challenge")
    check(state3["token_hash"] != state1["token_hash"] and state3["otp_hash"] != state1["otp_hash"],
          "resend xoay OTP va token")
    check(state3["last_sent_at"] > state1["last_sent_at"], "last_sent_at tang")
    check(state3["failed_attempts"] == 0 and state3["consumed_at"] is None, "challenge moi sach")
    check(sha256(code3) == state3["otp_hash"] and sha256(token3) == state3["token_hash"],
          "hash trong DB khop mail moi")
    record(name, "db-sau-resend-thanh-cong", challenge=state3, mail_count=mail_count())

    st, body = confirm(BASE_GOOD, {"token": token1})
    record(name, "confirm-token-cu", status=st, response=body)
    check(st == 400 and body.get("code") == "EMAIL_VERIFICATION_INVALID", "token cu bi tu choi")
    after_old = challenge_state(email)
    check(user_state(email)["email_verified"] is False and after_old["consumed_at"] is None,
          "token cu khong lam doi trang thai")
    check(after_old["otp_hash"] == state3["otp_hash"] and after_old["token_hash"] == state3["token_hash"]
          and after_old["failed_attempts"] == 0, "challenge giu nguyen sau token cu")

    st, body = confirm(BASE_GOOD, {"token": token3})
    record(name, "confirm-token-moi", status=st, response=body)
    check(st == 200, "token moi tra 200")
    user = user_state(email)
    chal = challenge_state(email)
    check(user["email_verified"] is True and chal["consumed_at"] is not None,
          "sau retry thanh cong: user da xac minh")
    record(name, "db-sau-confirm", user=user, challenge=chal)
    return email


def scenario_c_wrong_otp_retry():
    name = "C-otp-sai-va-retry"
    email = unique("otp")
    reset_mail()
    st, _ = register(BASE_GOOD, email)
    check(st == 200, "register tra 200")
    wait_mail(1)
    detail = mail_details()[0]
    code, _token = parse_code_token(detail)
    wrong = "000000" if code != "000000" else "111111"
    record(name, "register", status=st, mail_count=1)

    st, body = confirm(BASE_GOOD, {"email": email, "code": wrong})
    record(name, "confirm-otp-sai-1", status=st, response=body)
    check(st == 400 and body.get("code") == "EMAIL_VERIFICATION_INVALID", "OTP sai lan 1 tra 400")
    chal1 = challenge_state(email)
    check(chal1["failed_attempts"] == 1 and chal1["consumed_at"] is None
          and user_state(email)["email_verified"] is False,
          "OTP sai lan 1: failed_attempts=1, chua consume, user chua xac minh")
    record(name, "db-sau-otp-sai-1", challenge=chal1, user=user_state(email))

    st, body = confirm(BASE_GOOD, {"email": email, "code": wrong})
    chal2 = challenge_state(email)
    record(name, "confirm-otp-sai-2", status=st, response=body)
    check(st == 400 and body.get("code") == "EMAIL_VERIFICATION_INVALID", "OTP sai lan 2 tra 400")
    check(chal2["failed_attempts"] == 2 and chal2["consumed_at"] is None,
          "OTP sai lan 2: failed_attempts=2, chua consume")
    record(name, "db-sau-otp-sai-2", challenge=chal2, user=user_state(email))

    st, body = confirm(BASE_GOOD, {"email": email, "code": code})
    record(name, "confirm-otp-dung", status=st, response=body)
    check(st == 200, "OTP dung tra 200")
    user = user_state(email)
    chal = challenge_state(email)
    check(user["email_verified"] is True and chal["consumed_at"] is not None
          and chal["failed_attempts"] == 2,
          "OTP dung: user xac minh, challenge consume, giu failed_attempts=2")
    record(name, "db-sau-otp-dung", challenge=chal, user=user)

    consumed_at = chal["consumed_at"]
    st, body = confirm(BASE_GOOD, {"email": email, "code": code})
    record(name, "confirm-otp-replay", status=st, response=body)
    check(st == 400 and body.get("code") == "EMAIL_VERIFICATION_INVALID", "replay OTP dung tra 400")
    check(challenge_state(email)["consumed_at"] == consumed_at, "replay khong doi consumed_at")
    return email


def scenario_d_smtp_failure_atomicity_and_retry():
    name = "D-smtp-loi-atomicity-va-retry"
    email = unique("smtpfail")
    reset_mail()
    st, body = register(BASE_DOWN, email)
    record(name, "register-smtp-down", backend=BASE_DOWN, status=st, response=body)
    check(st == 503 and body.get("code") == "EMAIL_VERIFICATION_DELIVERY_FAILED",
          "SMTP loi tra 503 EMAIL_VERIFICATION_DELIVERY_FAILED")
    time.sleep(0.5)
    check(user_count(email) == 0, "SMTP loi: khong con user nao (rollback)")
    check(challenge_count(email) == 0, "SMTP loi: khong con challenge nao (rollback)")
    check(mail_count() == 0, "SMTP loi: khong co mail")
    record(name, "db-sau-register-smtp-down", user_count=user_count(email),
           challenge_count=challenge_count(email), mail_count=mail_count())

    st, body = register(BASE_GOOD, email)
    record(name, "retry-register-sau-khi-smtp-hoi-phuc", backend=BASE_GOOD, status=st, response=body)
    check(st == 200, "retry register tren SMTP tot tra 200")
    wait_mail(1)
    user = user_state(email)
    chal = challenge_state(email)
    check(user_count(email) == 1 and challenge_count(email) == 1, "retry tao dung 1 user, 1 challenge")
    check(user["email_verified"] is False, "user retry chua xac minh")
    detail = mail_details()[0]
    code, token = parse_code_token(detail)
    record(name, "db-sau-retry-register", user=user, challenge=chal, mail_count=1)
    check(sha256(code) == chal["otp_hash"] and sha256(token) == chal["token_hash"],
          "hash challenge khop mail cua lan retry")

    # dat last_sent_at qua cooldown de buoc resend gui mail, nhung SMTP dang loi
    sql("update email_verification_challenge c set last_sent_at = now() - interval '1 hour'"
        " from app_user u where u.id = c.user_id and u.email = '%s'" % esc(email))
    shifted = challenge_state(email)
    st, body = resend(BASE_DOWN, email)
    record(name, "resend-smtp-down", backend=BASE_DOWN, status=st, response=body)
    time.sleep(0.5)
    after_fail = challenge_state(email)
    check(st == 200, "resend khi SMTP loi van tra 200 chung")
    check(mail_count() == 1, "resend khi SMTP loi khong gui them mail")
    for field in ("otp_hash", "token_hash", "last_sent_at", "expires_at", "updated_at",
                  "failed_attempts", "consumed_at"):
        check(after_fail[field] == shifted[field],
              "resend SMTP loi rollback giu nguyen %s" % field)
    check(user_state(email) == user, "resend SMTP loi khong doi user")
    record(name, "db-sau-resend-smtp-down", challenge=after_fail, mail_count=mail_count())

    st, body = resend(BASE_GOOD, email)
    record(name, "retry-resend-smtp-tot", backend=BASE_GOOD, status=st, response=body)
    check(st == 200, "resend tren SMTP tot tra 200")
    wait_mail(2)
    rotated = challenge_state(email)
    check(challenge_count(email) == 1, "resend van chi co 1 challenge")
    check(rotated["token_hash"] != shifted["token_hash"] and rotated["otp_hash"] != shifted["otp_hash"],
          "resend thanh cong xoay hash")
    check(rotated["last_sent_at"] > shifted["last_sent_at"], "last_sent_at tang sau resend")
    new_mail = None
    for detail in mail_details():
        text = decode_mail_text(detail)
        if "token=" in text and ("token=" + token) not in text:
            new_mail = detail
            break
    check(new_mail is not None, "co mail moi sau retry resend")
    code2, token2 = parse_code_token(new_mail)
    check(sha256(code2) == rotated["otp_hash"] and sha256(token2) == rotated["token_hash"],
          "hash challenge khop mail moi sau retry resend")
    record(name, "db-sau-retry-resend", challenge=rotated, mail_count=2)

    st, body = confirm(BASE_GOOD, {"token": token2})
    record(name, "confirm-sau-retry-resend", status=st, response=body)
    check(st == 200, "confirm token moi tra 200")
    user2 = user_state(email)
    chal2 = challenge_state(email)
    check(user2["email_verified"] is True and chal2["consumed_at"] is not None,
          "sau retry resend + confirm: user xac minh, challenge consume")
    record(name, "db-sau-confirm-cuoi", user=user2, challenge=chal2)
    return email


def scenario_e_duplicate_pending():
    name = "E-dang-ky-trung-khi-dang-cho"
    email = unique("dup")
    reset_mail()
    st, body = register(BASE_GOOD, email)
    check(st == 200, "register lan dau tra 200")
    wait_mail(1)
    state1 = challenge_state(email)
    record(name, "register-lan-dau", status=st, challenge=state1, mail_count=1)

    st, body = register(BASE_GOOD, email)
    record(name, "register-lan-2", status=st, response=body)
    check(st == 409 and body.get("code") == "EMAIL_ALREADY_REGISTERED", "trung email tra 409")
    time.sleep(0.4)
    state2 = challenge_state(email)
    check(user_count(email) == 1 and challenge_count(email) == 1, "khong tao ban ghi trung")
    check(state2 == state1, "challenge khong doi khi dang ky trung")
    check(mail_count() == 1, "khong gui them mail khi dang ky trung")
    record(name, "db-sau-dang-ky-trung", user=user_state(email), challenge=state2, mail_count=mail_count())
    return email


def global_invariants():
    record("G-bat-bien-cuoi", "sql",
           orphan_challenges=int(sql(
               "select count(*) from email_verification_challenge c"
               " left join app_user u on u.id = c.user_id where u.id is null")),
           duplicate_emails=int(sql(
               "select count(*) from (select email from app_user group by email having count(*) > 1) d")),
           unverified_without_challenge=int(sql(
               "select count(*) from app_user u where u.email_verified = false"
               " and not exists (select 1 from email_verification_challenge c where c.user_id = u.id)")),
           consumed_but_unverified=int(sql(
               "select count(*) from email_verification_challenge c join app_user u on u.id = c.user_id"
               " where c.consumed_at is not null and u.email_verified = false")),
           verified_but_unconsumed=int(sql(
               "select count(*) from email_verification_challenge c join app_user u on u.id = c.user_id"
               " where c.consumed_at is null and u.email_verified = true")),
           bad_hash_lengths=int(sql(
               "select count(*) from email_verification_challenge"
               " where length(otp_hash) <> 64 or length(token_hash) <> 64")),
           total_users=int(sql("select count(*) from app_user")),
           total_challenges=int(sql("select count(*) from email_verification_challenge")),
           total_mail=mail_count())
    check(int(sql("select count(*) from email_verification_challenge c left join app_user u on u.id = c.user_id where u.id is null")) == 0, "khong co challenge mo coi")
    check(int(sql("select count(*) from (select email from app_user group by email having count(*) > 1) d")) == 0, "khong co email trung")
    check(int(sql("select count(*) from app_user u where u.email_verified = false and not exists (select 1 from email_verification_challenge c where c.user_id = u.id)")) == 0, "moi user chua xac minh deu co challenge")
    check(int(sql("select count(*) from email_verification_challenge c join app_user u on u.id = c.user_id where c.consumed_at is not null and u.email_verified = false")) == 0, "challenge da consume thi user phai xac minh")
    check(int(sql("select count(*) from email_verification_challenge c join app_user u on u.id = c.user_id where c.consumed_at is null and u.email_verified = true")) == 0, "user da xac minh thi challenge phai consume")
    check(int(sql("select count(*) from email_verification_challenge where length(otp_hash) <> 64 or length(token_hash) <> 64")) == 0, "hash luon dai 64")


def main():
    if os.path.exists(OUT):
        os.remove(OUT)
    for scenario in (scenario_a_happy_path, scenario_b_resend_cooldown_and_retry,
                     scenario_c_wrong_otp_retry, scenario_d_smtp_failure_atomicity_and_retry,
                     scenario_e_duplicate_pending):
        scenario()
    global_invariants()
    print("TOTAL_CHECKS_PASS=%d" % PASS_COUNT)


if __name__ == "__main__":
    try:
        main()
    except Exception as exc:
        print("FAILED: %s" % exc, file=sys.stderr)
        raise
