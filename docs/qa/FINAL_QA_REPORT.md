# Báo cáo QA tổng hợp — LMS (kiểm thử lại toàn bộ API)

- **Repo:** `HK1_2627_INT3505E_2_nhom6` — commit `8590be9` (+ thay đổi QA chưa commit)
- **Ngày chạy:** 01/12/2026
- **Phạm vi:** 75 operation / 68 path / 18 controller, gọi qua HTTP trên server thật
  (Tomcat 8080 + PostgreSQL + SMTP giả), có ghi dữ liệu thật vào DB.
- **Bộ kiểm thử:** [`docs/qa/tools/api_qa.sh`](tools/api_qa.sh) (+ `qa_helpers.py`, `fake_smtp.py`).
- **Bằng chứng chi tiết:** [API_TEST_RUN_LOG_2026-12-01.md](API_TEST_RUN_LOG_2026-12-01.md).

## 1. Kết luận

| Chỉ số | Kết quả |
|---|---|
| Operation có request thật | **75/75** (68 path, 18 controller) |
| Assertion | **183 dòng: 181 PASS, 0 FAIL, 2 INFO** |
| Source ↔ OpenAPI ↔ request | 75 = 75 = 75, lệch một chiều 0/0 |
| Maven suite | **279 test, 0 failure, 0 error, 7 skip — BUILD SUCCESS** |
| Điểm scorecard | **84/100 → READY WITH RISKS** (ngưỡng 80) |

Luồng nghiệp vụ đầy đủ chạy với dữ liệu thật: đăng ký → OTP qua email → xác thực → đăng nhập →
mượn → trả hai bước (có từ chối) → mất/thu hồi → đánh giá (tạo/sửa/ẩn/khôi phục/xoá) → cấp link
đọc canary → stream PDF (200 + 206 Range) → ghi sự kiện đọc → thu hồi (410) → audit/thu hồi phía
admin → sự kiện bảo mật → quản trị sách/thể loại/file/người dùng. Không có lỗi chặn và không có
lỗi phân quyền.

**Hai phát hiện mức trung bình đã được sửa và kiểm chứng lại:**

- **F-07** — lỗi kiểu tham số query giờ trả `ApiError` thống nhất (`400 VALIDATION_FAILED` +
  `fieldErrors`), có test hồi quy và 4 assertion trên server thật.
- **F-01** — `register` chạy trong một transaction cùng việc tạo challenge và gửi email: SMTP lỗi
  thì user cũng bị rollback, nên đăng ký lại bằng chính email đó trả 200 thay vì 409. Có test
  tích hợp (`RegistrationAtomicityTest`) và thí nghiệm tắt SMTP (mục 5).

- **F-02** — token một lần không hợp lệ giờ trả cùng một hợp đồng ở cả hai luồng:
  `password-reset/confirm` và `email-verification/confirm` đều **400 `EMAIL_VERIFICATION_INVALID`**
  (trước đây reset trả 401 `UNAUTHORIZED`), có unit test và 2 assertion đối chiếu trong harness.

Còn lại 0 phát hiện mức trung bình, 2 mức thấp (F-03, F-04) và 2 ghi nhận vận hành (F-05, F-06)
— mục 5.

## 2. Môi trường kiểm thử

| Thành phần | Giá trị thực tế |
|---|---|
| Backend | Spring Boot 4.1.1, Java 25.0.5.1, profile `dev`, Tomcat `:8080` |
| Database | PostgreSQL 18.6 `127.0.0.1:5432/lms`, **schema trống trước khi chạy** |
| Flyway | 12 migration: `B4__complete_schema_after_v4` (SQL_BASELINE) + `V5`…`V15`; `ddl-auto: validate` OK |
| Email | SMTP giả `127.0.0.1:1025` (`tools/fake_smtp.py`) → `/tmp/lms-mail.log` |
| Harness | `tools/api_qa.sh` → 183 dòng trong `/tmp/qa-results.tsv` (có dòng `#` đánh dấu phase) |
| Dữ liệu test | 4 tài khoản (1 ADMIN), 3 sách, 3 thể loại, 5 file PDF (4 ACTIVE) |
| Seed | Không dùng `database/books.sql`; sách tạo qua `POST /api/v1/admin/books` |

> Lần chạy 17–18/11 đánh giá trên DB 10.000 sách; lần này dùng schema trống để kiểm chứng
> migration và hành vi API, nên **kết luận về bộ catalog 6.109 sách không được tái xác nhận**.

## 3. Kiểm kê và đối chiếu ba chiều

| Controller | Mapping | | Controller | Mapping |
|---|---:|---|---|---:|
| `AdminLoanController` | 8 | | `AdminBookFileController` | 4 |
| `AdminCanaryController` | 8 | | `PublicBookController` | 3 |
| `AuthController` | 7 | | `ReadingAccessController` | 2 |
| `UserController` | 7 | | `ReaderFileController` | 2 |
| `BookReviewController` | 6 | | `PublicBookReviewController` | 2 |
| `AdminUserController` | 6 | | `EmailVerificationController` | 2 |
| `AdminBookController` | 6 | | `SecurityEventController` | 1 |
| `AdminCategoryController` | 5 | | `AdminStatsController` | 1 |
| `AdminBookReviewController` | 4 | | `AdminSecurityEventController` | 1 |
| | | | **Tổng** | **75** |

| Đối chiếu | Kết quả |
|---|---:|
| Mapping trong source | **75** |
| Operation trong `/v3/api-docs` | **75** (68 path) |
| Operation có request thật | **75/75** |
| Chỉ có ở source / chỉ có ở OpenAPI | **0 / 0** |
| Assertion đạt / fail | **181 / 0** (+2 INFO, 183 dòng) |

Phân bố method: `POST` 34, `GET` 30, `DELETE` 4, `PATCH` 4, `PUT` 3. Ma trận 75 dòng:
[API_TRACEABILITY_MATRIX.md](API_TRACEABILITY_MATRIX.md).

## 4. Kết quả theo nhóm chức năng

| Nhóm | Operation | Kết quả | Bằng chứng chính (mã HTTP/mã lỗi) |
|---|---:|---|---|
| Xác thực & tài khoản | 9 | PASS | register 200/409 `EMAIL_ALREADY_REGISTERED`/400; login chưa xác thực 403 `EMAIL_NOT_VERIFIED`, sai mật khẩu 401; OTP đúng 200, sai & dùng lại 400 `EMAIL_VERIFICATION_INVALID`; resend 200; refresh 200, dùng lại 401; logout 204 → refresh 401; reset 200, token dùng lại 400 `EMAIL_VERIFICATION_INVALID`; Google token rác 401 |
| Hồ sơ & mượn/trả (bạn đọc) | 7 | PASS | `GET/PATCH /users/me` 200/400; đổi mật khẩu sai hiện tại 400 `PASSWORD_MISMATCH`, đúng 200; mượn 201, mượn trùng 409 `LOAN_ALREADY_OPEN`, sách lạ 404; renew 200/409 `LOAN_NOT_RENEWABLE`; trả 200 `PENDING_RETURN`; trả hộ người khác 404 |
| Catalog công khai | 3 | PASS | danh sách + `q`/`category`/`availability` 200; categories 200; chi tiết 200/404 |
| Đánh giá sách | 12 | PASS | eligibility 200; tạo 201, trùng 409, rating ngoài 1–5 400; sửa 200/403 `REVIEW_FORBIDDEN`; xoá 204 (tác giả + admin); ẩn → public còn 0, khôi phục → 1; thống kê 200 |
| Đọc PDF & canary token | 12 | PASS | reading-access 200; cấp link READ 200 (chưa mượn 403 `LOAN_REQUIRED`, không có file 409 `BOOK_FILE_NOT_AVAILABLE`, purpose sai 400, sách lạ 404); stream 200 + header bảo mật, Range → 206; token lạ 404; thu hồi → 410; event 204/204/400; admin list/groups/detail/accesses/events/lookup/revoke/revoke-for-user 200; lookup chuỗi ngắn & thiếu `value` 400 |
| Sách, thể loại, file PDF (admin) | 15 | PASS | tạo/sửa/copies/retire/activate 200–201, validate 400; thể loại 201/409/200/204/404; upload FULL/PREVIEW 201, sai content-type 415, PDF hỏng 422, list 200, content 200 `application/pdf` 874 byte, xoá 204 |
| Mượn/trả (admin) | 8 | PASS | list/detail/theo-user 200; reject-return 200 → return 200 `RETURNED`, trả lần hai 409 `LOAN_ALREADY_CLOSED`; lost 200; recover 200 (`RETURNED`, xem F-04); mark-overdue 200 |
| Người dùng (admin) | 6 | PASS | list + lọc 200; chi tiết 200/404; suspend 200 (login 403 `ACCOUNT_DISABLED`); reactivate 200; promote/demote 200; tự khoá/tự hạ quyền 422 |
| Sự kiện bảo mật | 2 | PASS | user gửi 202, thiếu/sai enum 400; admin lọc severity/eventType 200, severity sai 400 |
| Thống kê | 1 | PASS | `GET /admin/stats/overview` 200, `totalUsers ≥ 1` |

## 5. Phát hiện và quan sát

| Mã | Mức | Phát hiện | Trạng thái / bằng chứng |
|---|---|---|---|
| F-07 | **Trung bình** | Lỗi chuyển đổi tham số (enum/kiểu) trên query trả 400 nhưng body là error mặc định của Spring (`timestamp,status,error,path`), không có `code`/`message` như `ApiError`. | **ĐÃ SỬA** — thêm handler `MethodArgumentTypeMismatchException` + `MissingServletRequestParameterException` trong `GlobalExceptionHandler` (dùng chung `validationFailed(...)` với lỗi validate body). Bằng chứng server thật: `GET /users/me/loans?status=BOGUS` → `{"status":400,"code":"VALIDATION_FAILED","message":"invalid request data","timestamp":"…","fieldErrors":{"status":"invalid value"}}`; `POST /reader/files/{token}/events` (thiếu `event`) → `fieldErrors:{"event":"is required"}`; `GET /admin/canary-tokens/lookup` (thiếu `value`) → `fieldErrors:{"value":"is required"}`; `GET /admin/security-events?severity=BOGUS` → `VALIDATION_FAILED`. Test hồi quy: `ControllersWebTest.invalidQueryParameterReturnsApiError` (2 ca). 4 assertion mới trong harness. |
| F-01 | **Trung bình** | Đăng ký + gửi email xác thực không nguyên tử: SMTP chết → 503 `EMAIL_VERIFICATION_DELIVERY_FAILED` nhưng user **đã commit** (unverified, không challenge); đăng ký lại 409; chỉ phục hồi bằng `resend` → `confirm` → `login`. | **ĐÃ SỬA** — `AuthService.register` nay `@Transactional`: user + challenge + gửi mail nằm trong một transaction, `EmailVerificationDeliveryException` làm rollback cả hai. Bằng chứng server thật (SMTP tắt): 503 và `app_user` = **0 dòng**, `email_verification_challenge` = **0 dòng**; bật SMTP rồi đăng ký lại **cùng email** → **200** (trước đây 409) → `confirm` 200 → `login` 200. Test tích hợp `RegistrationAtomicityTest` (chạy với `LMS_IT=true`) — đã kiểm chứng ngược: bỏ `@Transactional` thì test fail vì user còn lại. |
| F-02 | Thấp | "Token không hợp lệ" không thống nhất: `password-reset/confirm` → 401 `UNAUTHORIZED`, `email-verification/confirm` → 400 `EMAIL_VERIFICATION_INVALID`. | **ĐÃ SỬA** — `confirmReset` dùng `EMAIL_VERIFICATION_INVALID` (400) thay cho `UNAUTHORIZED`, nên hai luồng trả cùng body (server thật: `{"status":400,"code":"EMAIL_VERIFICATION_INVALID","message":"verification code or link is invalid or expired"}` cho cả token reset rác và mã OTP rác). Test hồi quy `PasswordManagementServiceTest`; harness có 2 assertion đối chiếu mã. FE `PasswordReset.tsx` chuyển sang nhánh mã mới; `npm run build` (`tsc -b && vite build`) pass. |
| F-03 | Thấp | `POST /users/me/books/{bookId}/access` kiểm file trước khoản mượn: sách không có PDF + chưa mượn → 409 `BOOK_FILE_NOT_AVAILABLE` thay vì 403 `LOAN_REQUIRED`. Không rò rỉ dữ liệu mới. | Mở — nhóm P7 |
| F-04 | Thấp | `POST /admin/loans/{loanId}/recover` trả `RETURNED` (đúng domain: đóng khoản mượn và trả sách về kho) nhưng tên dễ hiểu là "mượn tiếp"; cần ghi rõ trong tài liệu API. | Mở — nhóm P5 |
| F-05 | Ghi nhận | Trên DB trống Flyway chạy `B4` như SQL_BASELINE và **không chạy V1–V3**; sửa V1–V3 không ảnh hưởng cài đặt mới. | `flyway_schema_history` |
| F-06 | Ghi nhận | `swagger-ui.html` (302) và `/v3/api-docs` public; production nên `springdoc.swagger-ui.enabled=false`. | Nhóm P1 |

**Điểm tốt đã kiểm chứng**

- Phân quyền thật qua filter chain: không token 401; token USER vào `/admin/**` 403; access token
  của tài khoản vừa bị khoá 403 `ACCOUNT_DISABLED`.
- Stream PDF: `application/pdf`, `Content-Length` khớp số byte thật (874), `Cache-Control:
  private, no-store`, `nosniff`; `Range: bytes=0-9` → 206 với `Content-Range` và đúng 10 byte.
- Vòng đời canary token: thu hồi → 410 kể cả sau khi đã stream; `revoke-for-user` thu hồi hàng
  loạt; `lookup` nhận token đầy đủ/prefix và từ chối chuỗi < 6 ký tự.
- Rate limit cấp link 10/phút/user/sách → 429 `RATE_LIMITED` ở lần thứ 9 trong 14 lần gọi liên tiếp.
- CORS: `http://localhost:5173` được phép, origin lạ 403.
- Flyway + `ddl-auto: validate` chạy sạch trên schema trống (đóng câu hỏi "chưa chứng minh migrate
  từ DB trống" của báo cáo 18/11).

## 6. Hợp đồng response đã xác minh

- **Lỗi:** mọi lỗi nghiệp vụ trả envelope `ApiError`
  `{"status","code","message","timestamp"}`; lỗi validate thêm `fieldErrors` (map field → thông
  điệp). Sau F-07, **cả lỗi kiểu/thiếu tham số query** cũng theo hợp đồng này (`fieldErrors` là
  `invalid value` / `is required`). Sau F-02, **token một lần không hợp lệ** (reset hoặc verify)
  cũng dùng chung `400 EMAIL_VERIFICATION_INVALID`.
- **Mã lỗi quan sát (28 mã):** 400 `VALIDATION_FAILED` (14 lần), `EMAIL_VERIFICATION_INVALID`
  (2), `PASSWORD_MISMATCH`, `BOOK_FILE_INVALID`; 401 `UNAUTHORIZED` (7); 403 `FORBIDDEN`,
  `ACCOUNT_DISABLED`, `EMAIL_NOT_VERIFIED`, `LOAN_REQUIRED`, `REVIEW_FORBIDDEN`; 404
  `BOOK_NOT_FOUND`, `LOAN_NOT_FOUND`, `CATEGORY_NOT_FOUND`, `REVIEW_NOT_FOUND`,
  `CANARY_TOKEN_NOT_FOUND`, `USER_NOT_FOUND`; 409 `EMAIL_ALREADY_REGISTERED`,
  `LOAN_ALREADY_OPEN`, `LOAN_ALREADY_CLOSED`, `LOAN_NOT_RENEWABLE`, `REVIEW_ALREADY_EXISTS`,
  `CATEGORY_ALREADY_EXISTS`, `BOOK_FILE_NOT_AVAILABLE`; 410 `CANARY_TOKEN_REVOKED`;
  415 `BOOK_FILE_TYPE_UNSUPPORTED`; 422 `CANNOT_SUSPEND_SELF`, `CANNOT_DEMOTE_SELF`;
  429 `RATE_LIMITED`; 503 `EMAIL_VERIFICATION_DELIVERY_FAILED` (thí nghiệm SMTP).
- **Phân trang:** Spring `Page` trực tiếp (11 key, không wrapper `page`).
- **Header mặc định:** `X-Content-Type-Options: nosniff`, `X-Frame-Options: DENY`,
  `Cache-Control: no-cache, no-store, max-age=0, must-revalidate`.
- **`DELETE`** 204 không body; `POST /security-events` 202; `POST` tạo mới 201 + object vừa tạo
  (header `Location` chưa kiểm).

## 7. Bất biến dữ liệu sau luồng nghiệp vụ

| Kiểm tra | Kết quả |
|---|---|
| `available + đang mượn = total` | Đúng: sách 1 `4 = 3 + 1`; sách 2 `1 = 1 + 0`; sách 3 `2 = 2 + 0` |
| Khoản mượn | 3 dòng: 1 `ACTIVE`, 2 `RETURNED` (trả thường + thu hồi sách mất) |
| Đánh giá sau khi xoá | `book_review` 0 dòng, `rating_avg 0.00` / `rating_count 0` trên cả 3 sách |
| File PDF | 5 dòng `book_file`, 4 `ACTIVE` (1 archive qua API); không trùng tiêu đề sách |
| Canary token | 10 token (1 READ, 9 PREVIEW), 2 đã thu hồi; 3 `canary_access`, 2 `canary_reading_event` |
| Sự kiện bảo mật | 1 dòng (`DEVTOOLS_DETECTED`/`HIGH`) |
| Thể loại | 3 còn lại sau tạo/gộp/đổi tên/xoá (merge dồn liên kết, xoá thể loại rỗng OK) |
| Session | 8 `auth_refresh_session` sau login/logout/rotate |

## 8. Hiệu năng (smoke, không phải benchmark)

10 request tuần tự/endpoint, DB 3 sách, một tiến trình:

| GET | p50 (ms) | p95 (ms) | max (ms) |
|---|---:|---:|---:|
| `/api/v1/public/books?page=0&size=20` | 6,70 | 12,94 | 12,94 |
| `/api/v1/public/books/categories` | 2,09 | 2,60 | 2,60 |
| `/api/v1/public/books?q=QA&page=0&size=20` | 6,22 | 7,77 | 7,77 |

Không đo concurrency, connection pool, query plan; **không dùng để kết luận SLA**.

## 9. Điểm và kết luận

**84/100 — READY WITH RISKS** (ngưỡng 80; căn cứ từng trục:
[API_QUALITY_SCORECARD.md](API_QUALITY_SCORECARD.md)). So với vòng trước (79) điểm tăng ở trục
hợp đồng response (10 → 14) nhờ F-07 + F-02 và trục độ tin cậy (3 → 4) nhờ F-01. Phần còn thiếu
để lên mức cao hơn: đo tải theo SLA, fault injection DB, quy ước 422/Location.

## 10. Chưa kiểm thử hoặc bị chặn

1. **Google login thật** (chỉ kiểm `idToken` rác → 401).
2. **Hết hạn theo thời gian**: TTL đọc 30 phút / xem trước 15 phút / access token 15 phút chưa
   chờ hết hạn; mới kiểm nhánh thu hồi (410) và refresh dùng lại (401).
3. **Rate limit stream** 120 request/phút/token chưa chạm ngưỡng.
4. **Upload biên**: chưa thử file > 50 MB (413), PDF nhiều trang/hỏng cấu trúc khác.
5. **4 test tích hợp bị skip** trong `./mvnw test` vì cần DB quyền cao/`LMS_IT=true`:
   `LmsApplicationTests` (1), `MigrationIntegrityTest` (2 — role `lms` không có `CREATEDB`),
   `CanaryGroupQueryTest` (3), `RegistrationAtomicityTest` (1). Riêng
   `RegistrationAtomicityTest` đã chạy tay với `LMS_IT=true` và **pass** (mục 1).
6. **Đồng thời/tranh chấp**: chưa test oversell, lost update, hai admin thao tác cùng lúc.
7. **Access token còn hạn sau đổi mật khẩu** (15 phút) chưa kiểm; mới kiểm refresh session bị thu hồi.
8. **UI/Browser, Mailpit thật, Google Identity Services** chưa chạy; **bộ catalog 6.109 sách**
   không chạy lại.

## 11. Cách tái lập

```bash
# 1. DB trống + backend (PostgreSQL phải đang chạy)
cd backend/src/lms
SPRING_PROFILES_ACTIVE=dev DB_HOST=127.0.0.1 DB_PORT=5432 DB_NAME=lms \
  DB_USER=lms DB_PASSWORD=lms ./mvnw spring-boot:run

# 2. SMTP giả (cổng 1025 → /tmp/lms-mail.log)
python3 docs/qa/tools/fake_smtp.py 1025

# 3. Bộ kiểm thử API (yêu cầu DB sạch: chưa có qa.*@lms.local)
bash docs/qa/tools/api_qa.sh        # 183 dòng, SUMMARY ở cuối

# 4. Toàn bộ test backend
cd backend/src/lms && ./mvnw test   # 279 test, 7 skip

# 5. Test tích hợp cần DB thật (F-01, gom nhóm canary, migration)
SPRING_PROFILES_ACTIVE=dev LMS_IT=true ./mvnw test -Dtest=RegistrationAtomicityTest
```

Làm sạch dữ liệu QA trước khi chạy lại:

```bash
PGPASSWORD=lms psql -h 127.0.0.1 -U lms -d lms -c "TRUNCATE app_user, book, category, \
  book_file, loan, book_review, canary_token, canary_access, canary_reading_event, \
  security_event_log, email_verification_challenge, password_reset_token, \
  auth_refresh_session, author, book_author, book_category CASCADE;"
```

> Harness dùng chung DB dev: tạo `qa.admin@lms.local`, `qa.user1..3@lms.local`, 3 sách `QA …` và
> nâng quyền admin bằng `UPDATE app_user SET role='ADMIN'` (đăng ký bằng mật khẩu không tự cấp
> admin). Chỉ chạy trên DB dev.

## 12. Tài liệu liên quan

| Tài liệu | Nội dung |
|---|---|
| [API_TRACEABILITY_MATRIX.md](API_TRACEABILITY_MATRIX.md) | 75 operation ↔ source ↔ OpenAPI ↔ request thật |
| [API_TEST_RUN_LOG_2026-12-01.md](API_TEST_RUN_LOG_2026-12-01.md) | 182 assertion theo phase, thí nghiệm SMTP, snapshot DB |
| [API_QUALITY_SCORECARD.md](API_QUALITY_SCORECARD.md) | Điểm 8 trục, 84/100 |
| [RAG_DATA_QUALITY_RESEARCH.md](RAG_DATA_QUALITY_RESEARCH.md) | Nghiên cứu chất lượng dữ liệu cho RAG (ngoài phạm vi API) |

**Giới hạn:** đo trên một máy dev, một tiến trình, DB 3 sách, SMTP giả. Chứng minh hành vi API và
vòng đời nghiệp vụ; **không** chứng minh khả năng chịu tải, không chứng minh catalog chuẩn, không
thay thế kiểm thử UI.
