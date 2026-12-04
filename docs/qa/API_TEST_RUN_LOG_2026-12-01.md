# Nhật ký chạy QA API — 01/12/2026

- **Commit:** `8590be9` (+ sửa F-07 và tinh gọn harness, chưa commit)
- **Backend:** Spring Boot 4.1.1, Java 25.0.5.1, profile `dev`, Tomcat `:8080`
- **DB:** PostgreSQL 18.6 `127.0.0.1:5432/lms`, schema trống trước khi chạy
- **Mail:** SMTP giả `127.0.0.1:1025` → `/tmp/lms-mail.log`
- **Harness:** `bash docs/qa/tools/api_qa.sh` → `/tmp/qa-results.tsv`
- **Tổng:** **183 dòng assertion — 181 PASS, 0 FAIL, 2 INFO**

## 1. Chuẩn bị

```bash
cd backend/src/lms
SPRING_PROFILES_ACTIVE=dev DB_HOST=127.0.0.1 DB_PORT=5432 DB_NAME=lms \
  DB_USER=lms DB_PASSWORD=lms ./mvnw spring-boot:run

python3 docs/qa/tools/fake_smtp.py 1025
bash docs/qa/tools/api_qa.sh
```

Trích log khởi động:

```text
Flyway: Database: jdbc:postgresql://127.0.0.1:5432/lms (PostgreSQL 18.6)
Current version of schema "public": << Empty Schema >>
Migrating schema "public" to version "4 - complete schema after v4"   (SQL_BASELINE)
... V5 ... V15 (create security event log)
Successfully applied 12 migrations to schema "public", now at version v15
Started LmsApplication in 5.021 seconds
```

Hibernate `ddl-auto: validate` không báo lỗi ⇒ entity khớp schema do migration tạo.

## 2. Kịch bản theo phase

| Phase | Nội dung | Assertion |
|---|---|---:|
| P1 | Catalog công khai, OpenAPI/Swagger, auth guard (401), CORS | 13 |
| P2 | Đăng ký, OTP qua email, đăng nhập, refresh/logout, reset mật khẩu, Google token rác | 30 |
| P3 | Cấp quyền ADMIN + kiểm tra 403 cho token USER | 4 |
| P4 | Sách, thể loại, file PDF (upload/list/content/archive) | 34 |
| P5 | Mượn/trả/gia hạn, từ chối trả, mất, thu hồi, mark-overdue | 23 |
| P6 | Đánh giá sách (user + admin: tạo/sửa/ẩn/khôi phục/xoá) | 21 |
| P7 | Reading access, canary token, stream PDF + Range, sự kiện đọc, audit, thu hồi, rate limit | 33 |
| P8 | Sự kiện bảo mật (beacon + tra cứu admin) | 6 |
| P9 | Quản trị người dùng (khoá/mở, cấp/hạ quyền, tự bảo vệ) | 13 |
| P10 | Hồ sơ, đổi mật khẩu | 6 |
| P11 | Đo độ trễ 3 GET công khai (không tính assertion) | — |
| **Tổng** | | **183** |

Mỗi dòng trong `qa-results.tsv` là `kết quả<TAB>request/biến thể<TAB>kỳ vọng<TAB>thực tế<TAB>
ghi chú`; dòng `#` đánh dấu phase. Assertion "biến thể" dùng `jq` trên body (ví dụ
`.code=VALIDATION_FAILED`) và so cả mã HTTP.

## 3. Bằng chứng theo mã HTTP

| Mã | Số assertion | Ví dụ |
|---|---:|---|
| 200 | 90 | login, list/detail, cấp link đọc, stream, lookup |
| 201 | 16 | tạo sách, thể loại, file PDF, khoản mượn, đánh giá |
| 204 | 7 | `DELETE` review/category/file, logout, `POST .../events` |
| 206 | 1 | `GET /reader/files/{token}` với `Range: bytes=0-9` |
| 302 | 1 | `/swagger-ui.html` |
| 400 | 23 | validate body, enum sai, `?status=BOGUS`, OTP dùng lại, token reset dùng lại |
| 401 | 7 | thiếu/sai token, sai mật khẩu, refresh đã xoay, Google token rác |
| 403 | 7 | USER gọi `/admin/**`, `ACCOUNT_DISABLED`, `LOAN_REQUIRED`, `REVIEW_FORBIDDEN` |
| 404 | 14 | sách/khoản mượn/đánh giá/thể loại/token/người dùng không tồn tại |
| 409 | 7 | email trùng, thể loại trùng, mượn trùng, trả lần hai, đánh giá trùng, không có file |
| 410 | 2 | token canary đã thu hồi (theo token và theo user) |
| 415 | 1 | upload `text/plain` |
| 422 | 3 | PDF hỏng, tự khoá, tự hạ quyền |
| 429 | 1 | rate limit cấp link |

Hai dòng INFO là quan sát có chủ đích: CORS preflight từ `http://evil.example` → **403**;
`GET /users/me` bằng access token của tài khoản vừa bị khoá → **403 `ACCOUNT_DISABLED`**.

## 4. Bằng chứng F-07 và F-02 (đã sửa)

Trước khi sửa, `?status=BOGUS` trả `{"timestamp","status":400,"error":"Bad Request","path":...}`
(body mặc định của Spring, không có `code`). Sau khi thêm handler
`MethodArgumentTypeMismatchException` + `MissingServletRequestParameterException`:

```json
GET /api/v1/users/me/loans?status=BOGUS
{"status":400,"code":"VALIDATION_FAILED","message":"invalid request data",
 "timestamp":"2026-12-01T05:48:32.038697520Z","fieldErrors":{"status":"invalid value"}}

POST /api/v1/reader/files/{token}/events            (thiếu event)
{"status":400,"code":"VALIDATION_FAILED","message":"invalid request data",
 "timestamp":"…","fieldErrors":{"event":"is required"}}

GET /api/v1/admin/canary-tokens/lookup              (thiếu value)
{"status":400,"code":"VALIDATION_FAILED","message":"invalid request data",
 "timestamp":"…","fieldErrors":{"value":"is required"}}
```

Assertion tương ứng trong harness (đều PASS): `.code=VALIDATION_FAILED` cho `status` sai và
`severity` sai; `.fieldErrors.status=invalid value`; `.fieldErrors.value=is required`. Test hồi
quy: `ControllersWebTest.invalidQueryParameterReturnsApiError` (enum sai trên `/admin/loans` và
`/admin/users`).

### F-02 — token một lần không hợp lệ (đã sửa)

Trước: reset 401, verify 400. Sau khi `confirmReset` dùng `EMAIL_VERIFICATION_INVALID`, cả hai
luồng trả cùng body trên server thật:

```json
POST /api/v1/public/auth/password-reset/confirm   {"token":"bogus-reset-token","newPassword":"Password123!"}
{"status":400,"code":"EMAIL_VERIFICATION_INVALID","message":"verification code or link is invalid or expired","timestamp":"…"}

POST /api/v1/public/auth/email-verification/confirm   {"email":"nobody@lms.local","code":"000000"}
{"status":400,"code":"EMAIL_VERIFICATION_INVALID","message":"verification code or link is invalid or expired","timestamp":"…"}
```

Assertion harness: token reset dùng lại → 400 + `.code=EMAIL_VERIFICATION_INVALID`; OTP dùng lại →
400 + `.code=EMAIL_VERIFICATION_INVALID` (đối chiếu trực tiếp hai luồng). Unit test:
`PasswordManagementServiceTest.unknownResetTokenUsesTheEmailVerificationErrorCode`.

## 5. Thí nghiệm lỗi SMTP (F-01 — trước và sau khi sửa)

Kịch bản: tắt SMTP, đăng ký `probe.atomic@lms.local`, đếm dòng trong DB, bật SMTP, đăng ký lại
**cùng email**.

| Bước | Hành động | Trước khi sửa | Sau khi sửa |
|---|---|---|---|
| 1 | Tắt SMTP trên 1025 | `ss -ltn` không còn 1025 | như cũ |
| 2 | `POST /public/auth/register` | **503** `EMAIL_VERIFICATION_DELIVERY_FAILED` | **503** cùng mã |
| 3 | `SELECT app_user` | **1 dòng** (`email_verified=false`) — user đã commit | **0 dòng** |
| 4 | `SELECT email_verification_challenge` | 0 dòng (challenge rollback) | **0 dòng** |
| 5 | Bật lại SMTP | — | — |
| 6 | Đăng ký lại cùng email | **409** `EMAIL_ALREADY_REGISTERED` | **200** `Registration received…` |
| 7 | `confirm` với OTP trong mail | 200 (phải `resend` trước) | **200** |
| 8 | `login` | **200**, `role=USER` | **200** |

Nguyên nhân cũ: `register` không có transaction, `saveAndFlush` commit user trước khi
`issueForUser` gửi mail trong transaction riêng. Nay `AuthService.register` là `@Transactional`
nên user + challenge + mail cùng một đơn vị công việc.

Test hồi quy: `RegistrationAtomicityTest` (`LMS_IT=true`, `@SpringBootTest` + `@MockitoBean
JavaMailSender` ném `MailSendException`) — pass; **kiểm chứng ngược**: bỏ `@Transactional` thì test
fail vì `userRepository.findByEmail(...)` còn dòng.

## 6. Snapshot DB sau khi chạy

| Chỉ số | Giá trị |
|---|---:|
| `app_user` | 4 (1 ADMIN) |
| `book` / `category` | 3 / 3 |
| `book_file` (tổng / ACTIVE) | 5 / 4 |
| `loan` (ACTIVE / RETURNED) | 3 (1 / 2) |
| `book_review` | 0 (đã xoá qua API) |
| `canary_token` (READ; đã thu hồi) | 10 (1; 2) |
| `canary_access` / `canary_reading_event` | 3 / 2 |
| `security_event_log` | 1 |
| `auth_refresh_session` | 8 |

Bất biến tồn kho:

| Sách | total | available | Khoản mượn mở | rating_avg / count |
|---|---:|---:|---:|---|
| QA Clean Code (sửa) | 4 | 3 | 1 | 0.00 / 0 |
| QA Design Patterns | 1 | 1 | 0 | 0.00 / 0 |
| QA Sách Không Thể Loại | 2 | 2 | 0 | 0.00 / 0 |

## 7. Đo độ trễ (smoke, 10 request tuần tự/endpoint)

```text
p50=6.70 p95=12.94 max=12.94 mean=7.37  /api/v1/public/books?page=0&size=20
p50=2.09 p95=2.60 max=2.60 mean=2.12  /api/v1/public/books/categories
p50=6.22 p95=7.77 max=7.77 mean=6.62  /api/v1/public/books?q=QA&page=0&size=20
```

DB chỉ có 3 sách, một client tuần tự; không dùng để kết luận hiệu năng.

## 8. Quan sát thêm

- Audit canary được đối chiếu trên token vừa stream: `accesses` `totalElements ≥ 1`, `events`
  `≥ 2` — lượt đọc và sự kiện OPEN/SUSPICIOUS ghi nhận qua API, không chỉ trong DB.
- `POST /public/auth/password-reset/confirm` với token đã dùng nay trả **400
  `EMAIL_VERIFICATION_INVALID`**, cùng mã với `email-verification/confirm` ⇒ F-02 đã sửa (mục 4).
- `POST /admin/loans/{loanId}/recover` trả `RETURNED` (đúng domain, tên endpoint dễ hiểu nhầm) ⇒ F-04.
- Rate limit cấp link: lần thứ 9 trong 14 lần gọi liên tiếp đã trả 429 (cửa sổ 10/phút).

## 9. Maven test suite

```text
./mvnw test   →  BUILD SUCCESS
279 test / 38 class, 0 failure, 0 error, 7 skipped

LMS_IT=true ./mvnw test -Dtest=RegistrationAtomicityTest
1 test, 0 failure, 0 error   (PostgreSQL thật + JavaMailSender mock ném MailSendException)
```

Skip trong lần `./mvnw test` mặc định: `LmsApplicationTests` (1), `MigrationIntegrityTest` (2 —
cần role `CREATEDB`), `CanaryGroupQueryTest` (3 — cần DB test riêng), `RegistrationAtomicityTest`
(1 — chỉ chạy khi `LMS_IT=true`, đã chạy riêng và pass). Mockito vẫn cảnh báo "dynamic agent
loading" trên Java 25.
