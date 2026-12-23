# Báo cáo kiểm tra ma trận truy cập và bảo mật — commit `d2287ef`

- **Ngày chạy:** 19/12/2026
- **Commit gốc:** `d2287ef0909f73ebef638858483922dd90729da4`; cây làm việc có thay đổi chưa commit của F-03/F-A03 và bản sửa lỗi upload dưới đây (chưa commit gì thêm).
- **Môi trường:** chỉ local. Backend JAR test cổng `127.0.0.1:8184`, profile `dev`, DB test mới `lms_sec_d2287ef` (PostgreSQL 18.7 local), Mailpit v1.21.8 (SMTP `127.0.0.1:1025`, API `127.0.0.1:8025`), storage tạm `/tmp/lms-sec-storage`. Đã dừng backend test sau khi chạy, cổng 8184 đã đóng, Mailpit về 0 message.
- **Không chạm** DB dev `lms`, backend dev cổng 8080, staging/Neon, production. Không quét mạng, không thử xâm nhập ngoài môi trường local này.
- **Dữ liệu test:** chỉ tài khoản tổng hợp do script tạo (`sec-*@lms.local`), sách `Sec Book A/B`, PDF/PNG tổng hợp. Không dùng tài khoản hay dữ liệu người dùng thật.
- **Công cụ tái lập:** `docs/qa/tools/security_access_audit.py` (mới thêm; không sửa mã nguồn ứng dụng ngoài bản sửa lỗi upload).
- **Nguyên tắc:** các báo cáo/bằng chứng cũ giữ nguyên, không sửa.

## 1. Tổng hợp kết quả

| Lần chạy | Kết quả | Log / bằng chứng |
|---|---|---|
| Trước khi sửa lỗi upload | Phát hiện 500 khi upload thay thế file PDF cùng loại; các check khác đang PASS tới thời điểm dừng | `prefix-run.log`, `prefix-evidence.jsonl` |
| Sau khi sửa lỗi upload (JAR build lại) | **145 PASS, 0 FAIL**, exit 0; ghi nhận 5 phát hiện bảo mật (không phải check FAIL) | `security-run.log`, `security-evidence.jsonl` |
| Regression test upload | `BookFileServiceImplTest`: **13 test, 0 failures, 0 errors, 0 skipped**, BUILD SUCCESS | `regression-bookfile-test.log` |
| Build JAR | `./mvnw -B -DskipTests package` BUILD SUCCESS | `backend-package.log` |

Chạy lại:

```bash
# 1) DB test mới + backend test (ví dụ)
psql -h 127.0.0.1 -U lms_test -d postgres -c "DROP DATABASE IF EXISTS lms_sec_d2287ef;" -c "CREATE DATABASE lms_sec_d2287ef OWNER lms_test;"
SPRING_PROFILES_ACTIVE=dev SERVER_PORT=8184 DB_HOST=127.0.0.1 DB_PORT=5432 DB_NAME=lms_sec_d2287ef \
DB_USER=lms_test DB_PASSWORD=lms_test JWT_SECRET=ci-only-jwt-secret-at-least-thirty-two-bytes \
CANARY_IP_PEPPER=ci-only-pepper-0123456789abcdef0 AI_LEAK_INTERNAL_API_KEY=ci-only-internal-key \
MAIL_HOST=127.0.0.1 MAIL_PORT=1025 EMAIL_VERIFICATION_RESEND_COOLDOWN=2s CANARY_GEOIP_ENABLED=false \
STORAGE_ROOT=/tmp/lms-sec-storage APP_BOOK_PREVIEW_STORAGE_DIRECTORY=/tmp/lms-sec-preview \
java -jar backend/src/lms/target/lms-0.0.1-SNAPSHOT.jar

# 2) Chạy audit
OUT=docs/qa/security-audit-d2287ef/security-evidence.jsonl python3 docs/qa/tools/security_access_audit.py
```

## 2. Ma trận truy cập

Ký hiệu: **PASS** = đúng kỳ vọng; số trong ngoặc là HTTP thực tế. Vai trò: khách (không token), user (owner/other), admin, chủ sở hữu (owner), người khác (other), tài khoản bị khóa.

### 2.1 Tài nguyên người dùng và sở hữu

| Endpoint / hành vi | Khách | User (owner) | Người khác (other) | Admin | Tài khoản bị khóa |
|---|---|---|---|---|---|
| `GET /api/v1/users/me` | 401 | 200, đúng email mình | 200, chỉ thấy chính mình | 200, đúng email admin | 403 `ACCOUNT_DISABLED` |
| `PATCH /api/v1/users/me` (gửi kèm `role`, `email`, `id`) | 401 | 200; chỉ `fullName` đổi, `role/email/id` bị bỏ qua | 200 cho chính mình | 200 cho chính mình | 403 |
| `GET /api/v1/users/me/loans` | 401 | 200, thấy khoản mượn của mình | 200, không thấy khoản mượn của owner | 200 (của riêng admin) | 403 |
| `PUT /api/v1/users/me/loans/{id}/return-request` của owner | 401 | 200 | **404 `LOAN_NOT_FOUND`** | không áp dụng (admin dùng endpoint admin) | 403 |
| `POST /api/v1/users/me/loans/{id}/renewals` của owner | 401 | — | **404 `LOAN_NOT_FOUND`** | — | 403 |
| `PUT /api/v1/users/me/reviews/{id}` của owner | 401 | 200 | **403 `REVIEW_FORBIDDEN`** | dùng endpoint admin | 403 |
| `DELETE /api/v1/users/me/reviews/{id}` của owner | 401 | (chủ sở hữu được phép) | **403 `REVIEW_FORBIDDEN`** | dùng endpoint admin | 403 |
| `GET /api/v1/users/me/reviews` | 401 | 200 | 200, không thấy review của owner | 200 | 403 |
| `PATCH /api/v1/admin/reviews/{id}` (`HIDDEN_BY_ADMIN` / `VISIBLE`) | 401 | 403 | 403 | 204; review bị ẩn khỏi danh sách công khai | 403 |
| `GET /api/v1/users/me/complaints` | 401 | 200, thấy khiếu nại của mình | 200, không thấy khiếu nại của owner | 200, không thấy khiếu nại của owner | 403 |
| `PATCH /api/v1/users/me/complaints` (`{"unread":false}`) | 401 | 204, đánh dấu của mình | 204, **không** đánh dấu khiếu nại của owner | 204 cho mình | 403 |
| `GET /api/v1/public/complaints/{code}?email=` | đúng email: 200; sai email: 404 `COMPLAINT_NOT_FOUND` | 200 | 404 | 404 nếu sai email | — |
| `GET /api/v1/admin/complaints/{id}/image` | 401 | 403 | 403 | 200 `image/png` | 403 |
| `POST /api/v1/security-events` | 401 | 202 | 202 (gắn với user) | 202 | 403 |
| `GET /api/v1/reader/files/{token}` | token hợp lệ: 200; token sai: 404 `CANARY_TOKEN_NOT_FOUND` (token là credential, theo thiết kế) | 200 | — | — | — |

### 2.2 Endpoint admin (mẫu 9 endpoint GET)

Các endpoint đã thử: `/api/v1/admin/users`, `/books`, `/loans`, `/complaints`, `/security-events`, `/canary-tokens`, `/stats/overview`, `/preview-sessions`, `/categories`.

| Vai trò | Kết quả |
|---|---|
| Khách | **401** cho cả 9 endpoint |
| User | **403 `FORBIDDEN`** cho cả 9 endpoint |
| Tài khoản bị khóa | **403** cho cả 9 endpoint |
| Admin | **200** cho cả 9 endpoint |

Ghi thêm: `POST /api/v1/admin/books` khách 401, user 403; `PATCH /api/v1/admin/users/{id}` user 403; admin tự khóa mình trả 422 `CANNOT_SUSPEND_SELF` (không thành công).

### 2.3 Tài khoản bị khóa và thay đổi vai trò

- Admin khóa tài khoản → `PATCH /api/v1/admin/users/{id}` `{"status":"SUSPENDED"}`: 200.
- Access token còn hạn của tài khoản bị khóa → **403 `ACCOUNT_DISABLED`** (kiểm tra trạng thái DB mỗi request).
- Refresh token của tài khoản bị khóa → **401** (đã bị thu hồi khi khóa).
- Đăng nhập đúng mật khẩu khi bị khóa → **403 `ACCOUNT_DISABLED`**; sai mật khẩu → 401 `UNAUTHORIZED`.
- Sau khi mở khóa, đăng nhập lại 200. Access token cũ dùng lại được khi tài khoản ACTIVE trở lại (200) — quan sát, phù hợp cơ chế kiểm tra trạng thái động; refresh token cũ vẫn bị thu hồi.
- Nâng `other` lên ADMIN: token cũ của `other` gọi được `/admin/users` (200) vì vai trò lấy từ DB, không tin claim trong token. Hạ `other` về USER: token cũ bị **403** ngay lập tức.

## 3. Token, refresh, thu hồi, đổi mật khẩu

| Kiểm tra | Kết quả |
|---|---|
| Access token hợp lệ | PASS (200) |
| Không token / token sai định dạng / sửa chữ ký / ký khóa khác / `alg=none` / `typ=refresh` ở endpoint access / `sub` không tồn tại | PASS, tất cả **401 `UNAUTHORIZED`** |
| Access token hết hạn (ký đúng secret test, `exp` quá khứ) | PASS (401) |
| Refresh token dùng như access token | PASS (401) |
| Access token dùng ở `/auth/refresh` | PASS (401) |
| Refresh xoay token: token mới dùng được | PASS (200) |
| Dùng lại refresh token cũ | PASS (401) |
| Sau khi phát hiện reuse, refresh token kế nhiệm (cả họ) bị thu hồi | PASS (401) |
| Logout | PASS (204); refresh sau logout 401; logout token rác 204 (idempotent) |
| Đổi mật khẩu | PASS (200); refresh cũ 401; mật khẩu cũ 401, mật khẩu mới 200 |
| Access token cũ sau đổi mật khẩu | **Vẫn 200** — xem phát hiện F-03 |

## 4. Rate limit

| Kịch bản | Kết quả |
|---|---|
| `POST /api/v1/users/me/books/{bookId}/reading-links` (READ, user+book) | 10 lần đầu **201**, lần 11 **429 `RATE_LIMITED`** |
| Cùng user, sách khác | Không bị 429 (403 `LOAN_REQUIRED` do chưa mượn sách đó) |
| `GET /api/v1/reader/files/{token}` | 120 lần đầu **200**, lần 121 **429 `RATE_LIMITED`** |
| `POST /api/v1/reader/files/{token}/events?event=OPEN` | 126 lần gửi: tất cả 204, DB chỉ lưu **120** sự kiện (chặn im lặng) |
| Đăng nhập sai mật khẩu 12 lần liên tiếp | Tất cả 401, **không có 429** — xem F-02 |
| Cấu hình hiện có | canary issue 10/phút/user+book; stream 120/phút/token; event 120/phút/token; AI leak 5/phút/admin. RateLimiter lưu trong bộ nhớ (1 instance). |

## 5. CORS

| Kiểm tra | Kết quả |
|---|---|
| Preflight `Origin: http://localhost:5173` (GET, header Authorization/Content-Type) | 200, `Access-Control-Allow-Origin: http://localhost:5173` |
| Preflight `Origin: http://evil.example.com` | 403, không có ACAO |
| GET đơn giản với `Origin: http://evil.example.com` | Không có ACAO |
| ACAO vào endpoint admin với origin lạ | 403 |
| `Access-Control-Allow-Credentials` | Không có (không bật credentials) |
| Preflight header lạ `X-Custom-Header` từ origin hợp lệ | 403 |
| Preflight DELETE từ `http://localhost:5173` | 200 (method DELETE nằm trong danh sách cho phép) |
| Preflight `Origin: http://172.15.0.1:5173` | **200, ACAO được phản hồi** — xem F-04 |

## 6. Upload MIME, kích thước, tên tệp

| Kiểm tra | Kết quả |
|---|---|
| User thường upload file admin | 403 |
| Khai báo `image/png` | 415 `BOOK_FILE_TYPE_UNSUPPORTED` |
| Khai báo `application/pdf`, nội dung không phải PDF | 422 `BOOK_FILE_INVALID` |
| File rỗng | 422 `BOOK_FILE_INVALID` |
| Thiếu part `file` (multipart) | 400 `VALIDATION_FAILED` |
| File > 50 MB | 413 `BOOK_FILE_TOO_LARGE` |
| Tên tệp `../../evil.pdf` | 201, `originalName` = `evil.pdf`; không trả `storageKey`; danh sách file admin cũng không có `storageKey` |
| Upload thay thế file FULL khi đã có file ACTIVE | **Trước sửa: 500** (F-01). Sau sửa: 201, file cũ ARCHIVED, đúng 1 ACTIVE |
| Khiếu nại: text khai báo `image/png` | 400 `COMPLAINT_IMAGE_INVALID` |
| Khiếu nại: ảnh > 5 MB | 400 `COMPLAINT_IMAGE_INVALID` |
| Khiếu nại: PNG hợp lệ | 201 |

## 7. Rò rỉ lỗi, header và cấu hình bảo mật

- Không thấy stack trace, tên class nội bộ, câu SQL hay đường dẫn nội bộ trong các body lỗi mẫu (UUID sai, JSON hỏng, token sai, 404 công khai, 403, 422, 413).
- Body lỗi chuẩn chỉ có `status`, `code`, `message`, `timestamp` (và `fieldErrors` khi validate).
- Đăng nhập sai mật khẩu và email không tồn tại đều trả 401 `UNAUTHORIZED` (cùng thông điệp).
- Password-reset/request trả cùng 200 thông điệp chung cho email tồn tại và không tồn tại.
- Header trên `/api/v1/users/me`: `Cache-Control: no-cache, no-store, max-age=0, must-revalidate`, `X-Content-Type-Options: nosniff`, `X-Frame-Options: DENY`. **Thiếu** `Referrer-Policy`, `Strict-Transport-Security`, `Content-Security-Policy` trên API JSON (HSTS cần HTTPS/reverse proxy; JSON API ít rủi ro).
- `/actuator/health` trả 401 (không có actuator công khai).
- `/v3/api-docs` trả 200 công khai (kể cả không token); log backend cũng cảnh báo SpringDoc bật mặc định — nên tắt ở production.
- `JwtSecretValidator` bắt buộc secret ≥ 32 byte; chặn secret mặc định của dev ngoài profile `dev`. Test dùng secret riêng đặt qua biến môi trường.
- JWT `typ=access` được kiểm tra ở decoder; vai trò/trạng thái người dùng đọc lại từ DB ở mỗi request.
- SQL logging tắt (`show-sql: false`, Hibernate SQL/bind OFF). Giới hạn multipart 50 MB; `app.storage.max-file-size` 50 MB; complaint tự sniff ảnh ≤ 5 MB.
- Chưa có giới hạn tần suất cho đăng nhập, đăng ký, refresh, gửi lại xác minh email, xác nhận OTP (OTP có tối đa 5 lần/challenge, resend có cooldown).

## 8. Phát hiện, mức độ và cách khắc phục

### F-01 (đã sửa) — Upload PDF thay thế trả 500 — mức độ trung bình (tính năng/khả dụng)

- **Tái hiện trước sửa:** với admin, `POST /api/v1/admin/books/{bookId}/files?kind=FULL` lần 1 (PDF hợp lệ) → 201; gọi lần 2 (cùng `kind=FULL`) → **HTTP 500** `{"timestamp":...,"status":500,"error":"Internal Server Error","path":"/api/v1/admin/books/{id}/files"}`. Log backend: `ERROR: duplicate key value violates unique constraint "uq_book_file_active_kind"`.
- **Nguyên nhân:** `BookFileServiceImpl.upload` gọi `archive()` trên bản ghi ACTIVE cũ nhưng không flush; Hibernate chèn bản ghi mới trước khi UPDATE trạng thái cũ, vi phạm unique index `uq_book_file_active_kind (book_id, kind) WHERE status='ACTIVE'`. Thao tác lỗi còn để lại tệp mới trong storage (chưa xử lý dọn).
- **Ảnh hưởng:** admin không thể thay bản PDF mới cho cùng loại (FULL/PREVIEW). Không rò rỉ dữ liệu (body 500 mặc định không có stack trace/SQL), nhưng dịch vụ lỗi 500 và có tệp mồ côi.
- **Đã sửa:** trong `backend/src/lms/src/main/java/com/soa/gr6/lms/service/imple/BookFileServiceImpl.java`, sau `archive()` gọi `bookFileRepository.flush()` để UPDATE chạy trước INSERT.
- **Regression test:** `BookFileServiceImplTest.uploadFlushesArchivedFileBeforeSavingReplacement` kiểm tra thứ tự `flush()` trước `save()`. Kết quả: 13 test PASS, 0 fail, 0 skip (`regression-bookfile-test.log`).
- **Kiểm chứng lại live:** sau khi build lại JAR và chạy lại audit, `UP-TRAVERSAL-REPLACE` PASS (201, `originalName=evil.pdf`, không lộ `storageKey`); `UP-REPLACE-ARCHIVED` PASS (1 ACTIVE, 1 ARCHIVED); không còn lỗi trong `backend-8184.log`.
- **Bằng chứng trước sửa:** `prefix-run.log`, `prefix-evidence.jsonl`.

### F-02 — Không có giới hạn tần suất đăng nhập mật khẩu — mức độ trung bình

- **Tái hiện:** gửi 12 lần `POST /api/v1/public/auth/login` với cùng email test và mật khẩu sai → cả 12 lần trả 401, không lần nào 429 (`RL-LOGIN-BRUTE` trong `security-evidence.jsonl`).
- **Ảnh hưởng:** cho phép thử mật khẩu/brute force không giới hạn trên tài khoản; chưa có khóa tạm thời.
- **Cách khắc phục:** thêm `RateLimiter` theo IP + email (ví dụ 10 lần/phút) cho `/auth/login`, trả 429 `RATE_LIMITED`; có thể thêm cooldown tăng dần và ghi log sự kiện bảo mật. Cân nhắc áp dụng tương tự cho `/auth/register`, `/auth/refresh`, `/email-verification/confirm` (đã có max 5 lần/challenge) và `/password-reset/request`.

### F-03 — Access token cũ vẫn dùng được sau khi đổi mật khẩu — mức độ trung bình (thấp nếu chấp nhận TTL 15 phút)

- **Tái hiện:** `PUT /api/v1/users/me/password` → 200; refresh token cũ → 401; nhưng `GET /api/v1/users/me` bằng access token cấp trước khi đổi mật khẩu → **200** (`F-PW-ACCESS-STILL-VALID`).
- **Ảnh hưởng:** access token bị đánh cắp còn hiệu lực tối đa 15 phút sau khi người dùng đổi mật khẩu (refresh token đã bị thu hồi).
- **Cách khắc phục:** thêm mốc vô hiệu hóa access token (ví dụ `token_version`/`password_changed_at` trong `app_user` và kiểm tra trong `AppJwtAuthenticationConverter`), hoặc ghi rõ chấp nhận rủi ro 15 phút và giảm TTL access token.

### F-04 — CORS pattern `http://172.*:[*]` cho phép cả IP công cộng ngoài dải riêng — mức độ thấp

- **Tái hiện:** `OPTIONS /api/v1/public/books` với `Origin: http://172.15.0.1:5173` → 200, `Access-Control-Allow-Origin: http://172.15.0.1:5173` (`F-CORS-172`). Dải riêng của RFC 1918 là `172.16.0.0/12`, nên `172.0-15` và `172.32+` là IP công cộng.
- **Ảnh hưởng:** một trang web đặt trên IP công cộng bắt đầu bằng `172.` được coi là origin hợp lệ (không bật credentials; API dùng Bearer token nên cần token mới gọi được, nhưng vẫn mở rộng bề mặt so với ý định "LAN").
- **Cách khắc phục:** thu hẹp `APP_CORS_ALLOWED_ORIGIN_PATTERNS` về đúng dải LAN (ví dụ chỉ `http://172.16.*`, ..., hoặc liệt kê origin cụ thể), hoặc bỏ wildcard và dùng cấu hình origin cụ thể môi trường. Lưu ý cả `http://10.*`, `http://192.168.*`, `http://localhost:[*]` cũng rộng hơn mức tối thiểu.

### F-05 — Đăng ký tiết lộ email đã tồn tại — mức độ thấp

- **Tái hiện:** `POST /api/v1/public/auth/register` với email đã tồn tại → 409 `EMAIL_ALREADY_REGISTERED`; email mới → 200 (`F-ENUM-REGISTER`).
- **Ảnh hưởng:** dò email người dùng. Đây có thể là hành vi có chủ đích để báo trùng; cần quyết định chấp nhận hay che.
- **Cách khắc phục:** trả cùng phản hồi 200 cho mọi email (nếu đã tồn tại thì gửi email hướng dẫn đăng nhập/đặt lại mật khẩu), thêm rate limit theo IP; nếu giữ 409 thì ghi nhận chấp nhận rủi ro.

### F-06 — Đăng nhập mật khẩu tiết lộ tài khoản chỉ dùng Google — mức độ thấp

- **Tái hiện:** `POST /api/v1/public/auth/login` với email chỉ-Google + mật khẩu bất kỳ → 409 `GOOGLE_ACCOUNT_ONLY`; email không tồn tại → 401 (`F-ENUM-GOOGLE`).
- **Ảnh hưởng:** dò email đã đăng ký bằng Google (lỗi xảy ra trước khi kiểm tra mật khẩu).
- **Cách khắc phục:** trả 401 `UNAUTHORIZED` chung cho mọi trường hợp không xác thực được bằng mật khẩu; thông báo về cách đăng nhập Google để ở trang đăng nhập, không phụ thuộc email.

### Quan sát khác (không xếp lỗi)

- `/v3/api-docs` công khai (200); nên tắt SpringDoc ở production (`springdoc.api-docs.enabled=false`, `springdoc.swagger-ui.enabled=false`).
- API JSON thiếu `Referrer-Policy`, `Content-Security-Policy`, HSTS (HSTS cần HTTPS); nên bổ sung ở reverse proxy hoặc Spring Security headers khi triển khai.
- Token access cũ dùng lại được sau khi tài khoản bị khóa rồi mở khóa lại (200): đúng với kiểm tra trạng thái động; refresh token cũ vẫn bị thu hồi.
- RateLimiter trong bộ nhớ chỉ đúng cho một instance backend; nếu chạy nhiều instance cần store chia sẻ.
- Thông tin về khiếu nại: người khác không xem được của owner; tra cứu công khai cần đúng mã + email.

## 9. Giới hạn

- Chỉ kiểm tra trên backend local cổng 8184 + DB test riêng; không kiểm tra staging/production, không quét cổng/mạng ngoài, không thử xâm nhập thực tế.
- Ma trận dùng mẫu 9 endpoint admin GET và các endpoint người dùng/sở hữu chính; chưa gọi từng endpoint trong 103 operation.
- Không thử Google Identity Services, UI trình duyệt, tải đồng thời/race, tấn công brute force quy mô lớn hay kiểm tra hạ tầng HTTPS/DNS.
- Các phát hiện F-02 đến F-06 được ghi nhận kèm cách khắc phục, chưa sửa trong lần này (ngoài phạm vi thay đổi tối thiểu); F-01 đã sửa và có regression test.

## 10. Tệp bằng chứng

| Tệp | Nội dung |
|---|---|
| `security-run.log` | Tóm tắt từng check của lần chạy sau sửa, kết luận `TOTAL PASS=145 FAIL=0 FINDINGS=5` |
| `security-evidence.jsonl` | Bằng chứng JSONL: từng check PASS/FAIL, quan sát, phát hiện, request/response đã ẩn token |
| `prefix-run.log`, `prefix-evidence.jsonl` | Bằng chứng trước sửa: tái hiện lỗi 500 khi upload thay thế |
| `regression-bookfile-test.log` | Log `BookFileServiceImplTest` sau sửa (13/13 PASS) |
| `backend-package.log` | Log build JAR sau sửa (`BUILD SUCCESS`) |
| `backend-8184.log` | Log backend test cổng 8184 sau sửa |
| `docs/qa/tools/security_access_audit.py` | Script tái lập toàn bộ kiểm tra (dùng DB test riêng, tài khoản test tự tạo) |
