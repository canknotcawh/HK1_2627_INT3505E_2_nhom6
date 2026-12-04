# Ma trận đối chiếu API — source, OpenAPI và request thật

- **Cập nhật:** 2026-12-01, commit `8590be9`
- **Backend:** Spring Boot 4.1.1 / Java 25 / Tomcat `:8080`, PostgreSQL 18.6
- **OpenAPI runtime:** `GET /v3/api-docs` → HTTP 200, **68 path / 75 operation**
- **Bộ kiểm thử:** [`tools/api_qa.sh`](tools/api_qa.sh) — gọi qua HTTP thật, không MockMvc

> **Cập nhật 2026-12-04 (điều tra rò rỉ).** Các bảng bên dưới là lần chạy 01/12 và giữ nguyên. Từ đó backend có thêm
> mapping; xem mục [Thay đổi sau lần chạy 01/12](#thay-đổi-sau-lần-chạy-0112).

## Kết quả đối chiếu

| Đối chiếu | Kết quả |
|---|---:|
| Mapping trong 18 controller | **75** |
| Operation trong OpenAPI runtime | **75** (68 path) |
| Chỉ có trong source / chỉ có trong OpenAPI | **0 / 0** |
| Operation có ít nhất một request HTTP thật trong lần chạy 01/12 | **75/75** |
| Assertion đạt / fail | **181 / 0** (+2 INFO, 183 dòng) |
| Maven test suite | **279 test, 0 failure, 0 error, 7 skip — BUILD SUCCESS** |

Phân bố method: `POST` 34, `GET` 30, `DELETE` 4, `PATCH` 4, `PUT` 3.

## Kiểm kê theo controller

| Controller | Mapping |
|---|---:|
| `AdminLoanController` | 8 |
| `AdminCanaryController` | 8 |
| `AuthController` | 7 |
| `UserController` | 7 |
| `BookReviewController` | 6 |
| `AdminUserController` | 6 |
| `AdminBookController` | 6 |
| `AdminCategoryController` | 5 |
| `AdminBookReviewController` | 4 |
| `AdminBookFileController` | 4 |
| `PublicBookController` | 3 |
| `ReadingAccessController` | 2 |
| `ReaderFileController` | 2 |
| `PublicBookReviewController` | 2 |
| `EmailVerificationController` | 2 |
| `SecurityEventController` | 1 |
| `AdminStatsController` | 1 |
| `AdminSecurityEventController` | 1 |
| **Tổng** | **75** |

## 75 operation và bằng chứng chạy thật

Cột "Số request" là số lần operation được gọi trong bộ kiểm thử; "Mã HTTP đạt" là các mã đã
trả về đúng như kỳ vọng của kịch bản. Tất cả đều chạy trên server thật với DB thật.

| # | Method | Path | Số request | Mã HTTP đạt | Kịch bản biên (kèm mã) |
|---:|---|---|---:|---|---|
| 1 | `GET` | `/api/v1/admin/books` | 1 | 200 | — |
| 2 | `POST` | `/api/v1/admin/books` | 5 | 201, 400 | sách 2 → 201; sách 3, không thể loại → 201; thiếu title → 400; totalCopies âm → 400 |
| 3 | `PUT` | `/api/v1/admin/books/{bookId}` | 2 | 200, 404 | không tồn tại → 404 |
| 4 | `POST` | `/api/v1/admin/books/{bookId}/activate` | 1 | 200 | — |
| 5 | `PATCH` | `/api/v1/admin/books/{bookId}/copies` | 1 | 200 | — |
| 6 | `GET` | `/api/v1/admin/books/{bookId}/files` | 1 | 200 | — |
| 7 | `POST` | `/api/v1/admin/books/{bookId}/files` | 7 | 201, 415, 422 | FULL → 201; PREVIEW → 201; sách 2, FULL → 201; sách 2, PREVIEW → 201; sách 3, chỉ FULL → 201; sai content-type → 415; file không phải PDF hợp lệ → 422 |
| 8 | `DELETE` | `/api/v1/admin/books/{bookId}/files/{fileId}` | 1 | 204 | — |
| 9 | `GET` | `/api/v1/admin/books/{bookId}/files/{fileId}/content` | 1 | 200 | — |
| 10 | `POST` | `/api/v1/admin/books/{bookId}/retire` | 1 | 200 | — |
| 11 | `GET` | `/api/v1/admin/canary-tokens` | 1 | 200 | — |
| 12 | `GET` | `/api/v1/admin/canary-tokens/groups` | 1 | 200 | — |
| 13 | `GET` | `/api/v1/admin/canary-tokens/lookup` | 4 | 200, 400 | không khớp → 200; token đầy đủ → 200; chuỗi quá ngắn → 400; thiếu `value` → 400 `VALIDATION_FAILED` + `fieldErrors.value` |
| 14 | `POST` | `/api/v1/admin/canary-tokens/revoke-for-user` | 1 | 200 | — |
| 15 | `GET` | `/api/v1/admin/canary-tokens/{tokenId}` | 2 | 200, 404 | không tồn tại → 404 |
| 16 | `GET` | `/api/v1/admin/canary-tokens/{tokenId}/accesses` | 1 | 200 | — |
| 17 | `GET` | `/api/v1/admin/canary-tokens/{tokenId}/events` | 1 | 200 | — |
| 18 | `POST` | `/api/v1/admin/canary-tokens/{tokenId}/revoke` | 1 | 200 | — |
| 19 | `GET` | `/api/v1/admin/categories` | 1 | 200 | — |
| 20 | `POST` | `/api/v1/admin/categories` | 4 | 201, 409 | trùng tên → 409; nguồn để gộp → 201; rỗng để xoá → 201 |
| 21 | `DELETE` | `/api/v1/admin/categories/{id}` | 2 | 204, 404 | không tồn tại → 404 |
| 22 | `PUT` | `/api/v1/admin/categories/{id}` | 1 | 200 | — |
| 23 | `POST` | `/api/v1/admin/categories/{id}/merge` | 1 | 200 | — |
| 24 | `GET` | `/api/v1/admin/loans` | 1 | 200 | — |
| 25 | `POST` | `/api/v1/admin/loans/mark-overdue` | 1 | 200 | — |
| 26 | `GET` | `/api/v1/admin/loans/{loanId}` | 2 | 200, 404 | không tồn tại → 404 |
| 27 | `POST` | `/api/v1/admin/loans/{loanId}/lost` | 1 | 200 | — |
| 28 | `POST` | `/api/v1/admin/loans/{loanId}/recover` | 1 | 200 | — |
| 29 | `POST` | `/api/v1/admin/loans/{loanId}/reject-return` | 1 | 200 | — |
| 30 | `POST` | `/api/v1/admin/loans/{loanId}/return` | 2 | 200, 409 | đã trả → 409 |
| 31 | `GET` | `/api/v1/admin/reviews` | 1 | 200 | — |
| 32 | `DELETE` | `/api/v1/admin/reviews/{reviewId}` | 1 | 204 | — |
| 33 | `PATCH` | `/api/v1/admin/reviews/{reviewId}/hide` | 2 | 200, 404 | không tồn tại → 404 |
| 34 | `PATCH` | `/api/v1/admin/reviews/{reviewId}/restore` | 1 | 200 | — |
| 35 | `GET` | `/api/v1/admin/security-events` | 2 | 200, 400 | `severity=BOGUS` → 400 `VALIDATION_FAILED` |
| 36 | `GET` | `/api/v1/admin/stats/overview` | 2 | 200, 403 | token USER → 403 |
| 37 | `GET` | `/api/v1/admin/users` | 4 | 200, 401, 403 | invalid token → 401; no token → 401; token USER → 403 |
| 38 | `GET` | `/api/v1/admin/users/{userId}` | 2 | 200, 404 | không tồn tại → 404 |
| 39 | `POST` | `/api/v1/admin/users/{userId}/demote` | 2 | 200, 422 | tự hạ quyền → 422 |
| 40 | `GET` | `/api/v1/admin/users/{userId}/loans` | 1 | 200 | — |
| 41 | `POST` | `/api/v1/admin/users/{userId}/promote` | 1 | 200 | — |
| 42 | `POST` | `/api/v1/admin/users/{userId}/reactivate` | 1 | 200 | — |
| 43 | `POST` | `/api/v1/admin/users/{userId}/suspend` | 2 | 200, 422 | tự khoá → 422 |
| 44 | `POST` | `/api/v1/books/{bookId}/reviews` | 4 | 201, 400, 409 | đã đánh giá → 409; rating ngoài 1..5 → 400; tạo lại sau khi admin xoá → 201 |
| 45 | `GET` | `/api/v1/books/{bookId}/reviews/eligibility` | 1 | 200 | — |
| 46 | `GET` | `/api/v1/books/{bookId}/reviews/me` | 3 | 200, 404 | chưa có → 404; sau khi tạo lại → 200 |
| 47 | `POST` | `/api/v1/public/auth/email-verification/confirm` | 7 | 200, 400 | mã sai → 400; mã đúng → 200; dùng lại mã → 400 (kiểm cả `.code=EMAIL_VERIFICATION_INVALID`); qa.user1@lms.local → 200; qa.user2@lms.local → 200; qa.user3@lms.local → 200 |
| 48 | `POST` | `/api/v1/public/auth/email-verification/resend` | 1 | 200 | — |
| 49 | `POST` | `/api/v1/public/auth/google` | 1 | 401 | idToken rác → 401 |
| 50 | `POST` | `/api/v1/public/auth/login` | 9 | 200, 400, 401, 403 | chưa xác thực email → 403; admin → 200; sai mật khẩu → 401; body rỗng → 400; user1 → 200; mật khẩu mới sau reset → 200; admin sau khi cấp quyền → 200; tài khoản bị khoá → 403; sau đổi mật khẩu → 200 |
| 51 | `POST` | `/api/v1/public/auth/logout` | 1 | 204 | — |
| 52 | `POST` | `/api/v1/public/auth/password-reset/confirm` | 2 | 200, 400 | token dùng lại → 400 `EMAIL_VERIFICATION_INVALID`, cùng mã với xác thực email |
| 53 | `POST` | `/api/v1/public/auth/password-reset/request` | 2 | 200 | email không tồn tại → 200 |
| 54 | `POST` | `/api/v1/public/auth/refresh` | 3 | 200, 401 | refresh token đã xoay → 401; sau logout → 401 |
| 55 | `POST` | `/api/v1/public/auth/register` | 7 | 200, 400, 409 | admin → 200; email trùng → 409; mật khẩu yếu → 400; email sai → 400; qa.user1@lms.local → 200; qa.user2@lms.local → 200; qa.user3@lms.local → 200 |
| 56 | `GET` | `/api/v1/public/books` | 2 | 200 | q+category+availability → 200 |
| 57 | `GET` | `/api/v1/public/books/categories` | 1 | 200 | — |
| 58 | `GET` | `/api/v1/public/books/{bookId}` | 2 | 200, 404 | unknown → 404 |
| 59 | `GET` | `/api/v1/public/books/{bookId}/reviews` | 3 | 200, 404 | unknown → 404; sau khi ẩn → 200 |
| 60 | `GET` | `/api/v1/public/books/{bookId}/reviews/stats` | 2 | 200, 404 | unknown → 404 |
| 61 | `GET` | `/api/v1/reader/files/{token}` | 5 | 200, 206, 404, 410 | Range bytes=0-9 → 206; token lạ → 404; sau thu hồi → 410; thu hồi theo user → 410 |
| 62 | `POST` | `/api/v1/reader/files/{token}/events` | 3 | 204, 400 | OPEN → 204; SUSPICIOUS → 204; event sai → 400 |
| 63 | `DELETE` | `/api/v1/reviews/{reviewId}` | 2 | 204, 403 | không phải tác giả → 403; tác giả tự xoá → 204 |
| 64 | `PUT` | `/api/v1/reviews/{reviewId}` | 2 | 200, 403 | không phải tác giả → 403 |
| 65 | `POST` | `/api/v1/security-events` | 3 | 202, 400 | eventType sai → 400; thiếu eventType → 400 |
| 66 | `GET` | `/api/v1/users/me` | 3 | 200, 401 | no token → 401; user3 → 200 |
| 67 | `PATCH` | `/api/v1/users/me` | 2 | 200, 400 | tên rỗng → 400 |
| 68 | `POST` | `/api/v1/users/me/books/{bookId}/access` | 6 | 200, 400, 403, 404, 409 | chưa mượn → 403; sách không có bản xem trước → 409; purpose sai → 400; sách không tồn tại → 404; READ → 200; PREVIEW → 200 |
| 69 | `GET` | `/api/v1/users/me/books/{bookId}/reading-access` | 2 | 200 | có khoản mượn → 200 |
| 70 | `GET` | `/api/v1/users/me/loans` | 2 | 200, 400 | `status=ACTIVE` → 200; `status=BOGUS` → 400 `VALIDATION_FAILED` + `fieldErrors.status` |
| 71 | `POST` | `/api/v1/users/me/loans` | 6 | 201, 400, 404, 409 | sách đang mượn → 409; sách không tồn tại → 404; thiếu bookId → 400; sách 2 → 201; mượn lại sách 1 để đọc → 201 |
| 72 | `POST` | `/api/v1/users/me/loans/{loanId}/renew` | 2 | 200, 409 | đang chờ trả → 409 |
| 73 | `POST` | `/api/v1/users/me/loans/{loanId}/return` | 2 | 200, 404 | khoản mượn của người khác → 404 |
| 74 | `POST` | `/api/v1/users/me/password` | 2 | 200, 400 | mật khẩu hiện tại sai → 400 |
| 75 | `GET` | `/api/v1/users/me/reviews` | 1 | 200 | — |

## Thay đổi sau lần chạy 01/12

OpenAPI runtime (`GET /v3/api-docs`, 2026-12-04): **93 path / 101 operation**. Tài liệu
[`docs/api/openapi.json`](../api/openapi.json) có **71 path / 78 operation**: 75 operation cũ cộng 3 operation điều
tra rò rỉ. 23 operation còn lại (`book-preview-logs`, `dev-v6`, `page-matching`, đọc thử công khai,
`external-preview`) chưa có tài liệu; `.tools/enrich_openapi.py` liệt kê chúng trong `PENDING` và in cảnh báo mỗi lần
sinh spec.

| # | Method | Path | Bằng chứng | Mã HTTP đã kiểm | Kịch bản biên (kèm mã) |
|---|---|---|---|---|---|
| 76 | `POST` | `/api/v1/admin/leak-predictions/analyze` | MockMvc (`AdminLeakPredictionControllerWebTest`), giả lập AI qua HTTP (`LeakPredictionServiceTest`) | 200, 400, 404, 429, 502, 503 | `top_k=500` → 400 `VALIDATION_FAILED`; token khớp trực tiếp không tồn tại → 404 `CANARY_TOKEN_NOT_FOUND`; `book_id` khác sách của token → 400; quá 5 lần/phút → 429; AI từ chối khóa → 502; AI không chạy → 503; lưu lịch sử lỗi → vẫn 200, không có `Location` |
| 77 | `GET` | `/api/v1/admin/leak-predictions/investigations` | MockMvc; SQL thật trên PostgreSQL (`LeakInvestigationServiceIntegrationTest`) | 200, 400 | lọc theo `bookId`, mới nhất trước; `page=-1` → 400 `VALIDATION_FAILED` |
| 78 | `GET` | `/api/v1/admin/leak-predictions/investigations/{id}` | MockMvc; SQL thật trên PostgreSQL | 200, 404 | id không tồn tại → 404 `LEAK_INVESTIGATION_NOT_FOUND` |

Ba operation này chưa có trong `api_qa.sh` (ca thành công của `/analyze` cần `ai-leak-predictor` và khóa Gemini), nên
ví dụ thành công trong spec là ví dụ minh họa (⚠). Maven test suite ngày 04/12: **329 test, 0 failure, 0 error,
11 skip**.

## Cách tái lập

1. `GET /v3/api-docs` và đếm operation
   (`jq '[.paths[] | keys[] | select(test("get|post|put|patch|delete"))] | length'`).
2. Đọc annotation `@RequestMapping` (class) + `@GetMapping`/`@PostMapping`/… (method) trong
   `backend/src/lms/src/main/java/com/soa/gr6/lms/controller`, chuẩn hóa biến path thành `{…}`.
3. Chạy `bash docs/qa/tools/api_qa.sh` trên DB dev sạch; mỗi dòng trong `qa-results.tsv` là một
   assertion `METHOD path` (biến thể nằm trong ngoặc, dòng `#` đánh dấu phase).

> Lưu ý inventory: `PatchMapping` trong `UserController` được viết đủ package
> (`@org.springframework.web.bind.annotation.PatchMapping`), nên script chỉ grep `@PatchMapping`
> sẽ đếm thiếu 1 operation (74 thay vì 75).
