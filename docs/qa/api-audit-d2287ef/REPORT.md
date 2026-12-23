# Báo cáo đối chiếu API và kiểm thử thực tế — commit `d2287ef`

- **Ngày chạy:** 19/12/2026
- **Commit:** `d2287ef0909f73ebef638858483922dd90729da4`
- **Môi trường test:** backend chạy từ JAR trên cổng `127.0.0.1:8180`, profile `dev`, database test `lms_test` (PostgreSQL 18 local), SMTP giả cổng `1125` ghi `/tmp/lms-mail.log`.
- **Không chạm** database dev `lms` (cổng 5432), backend dev đang chạy cổng 8080, hay staging/Neon.
- **Báo cáo cũ:** không sửa. Tệp này chỉ bổ sung kết quả đối chiếu API.

## 1. Đối chiếu ba nguồn

| Nguồn | Số operation | Kết quả đối chiếu |
|---|---:|---|
| Route backend (qua `/v3/api-docs` runtime) | 103 | Lấy trực tiếp từ Spring Boot đang chạy |
| `docs/api/openapi.json` | 103 | Khớp runtime 103/103; không bên nào có operation thừa/thiếu |
| `backend/src/lms/src/main/resources/static/openapi/openapi.json` | 103 | Cùng tập path và method với `docs/api/openapi.json` (khác kích thước byte nhỏ do định dạng/ghi chú, không lệch operation) |
| Bộ kiểm thử API cũ `docs/qa/tools/api_qa.sh` | Khai báo 75 operation cũ | **Lỗi thời**: 28 path literal không còn tồn tại trong OpenAPI hiện tại (ví dụ `POST /admin/books/{id}/activate`, `POST /users/me/loans/{id}/return`, `/reviews/{id}/hide`, `POST /admin/loans/{id}/lost`, `/admin/loans/{id}/recover`) |
| `automation_test` / `e2e` | Một phần | Nhiều spec còn gọi path cũ như `/books/{id}/reviews`, `/books/{id}/reviews/me`, `/users/me/books/{id}/access`, `/users/me/loans/{id}/return` — không khớp OpenAPI hiện tại |

Ma trận đầy đủ 103 operation: `matrix-endpoints.md` và `matrix-endpoints.json`.

Tổng hợp coverage của ma trận:
- **COVERED_LIVE (31):** có request thật trong lần audit này.
- **TEST_REF_ONLY (42):** chỉ có tham chiếu tĩnh trong mã kiểm thử hiện có; **chưa được chạy lại** và không tính là đã kiểm thử trong lần này.
- **NOT_COVERED (30):** không có request thật hoặc tham chiếu test nào — không tuyên bố đã kiểm thử. Gồm nhóm dev-v6, page-matching, preview-session-matches, watermark, leak-predictions, canary revocations/matches, complaint admin resolve/image, một số leak-investigations/v6-leak-checks.

## 2. Kiểm thử API thực tế

- **Script:** `docs/qa/tools/api_audit_live.py` (mới, dùng lại được).
- **Log chạy:** `audit-run.log`
- **Request/response đã ẩn thông tin nhạy cảm:** `live-requests-responses.jsonl` (mật khẩu, access/refresh token, OTP, header Authorization được thay bằng `[REDACTED]`; email được che một phần).
- **Kết quả chi tiết:** `matrix.json`
- **Tổng:** 57 check — **55 PASS, 2 FAIL**.

### 2.1 Nhóm đã PASS

- Catalog công khai: danh mục, danh sách phân trang (`page`, `size`, cấu trúc Page), kẹp `size=5000` về 2000, chi tiết sách, sách không tồn tại 404 `BOOK_NOT_FOUND`, UUID sai 400 `VALIDATION_FAILED`.
- Xác thực: validate email/mật khẩu, đăng ký, OTP sai 400, OTP đúng 200, sai mật khẩu 401, đăng nhập 200, refresh/logout, refresh sau logout 401.
- Quyền truy cập: không token 401; USER gọi `/admin/users` 403 `FORBIDDEN`; ADMIN gọi 200; `PATCH /users/me` rỗng 400; `status=BOGUS` trả 400 kèm `fieldErrors`.
- Nghiệp vụ: tạo danh mục 201, trùng 409; tạo sách 201; mượn 201; mượn trùng 409 `LOAN_ALREADY_OPEN`; yêu cầu trả 200 `PENDING_RETURN`; admin từ chối trả 200; trả sách 200 `RETURNED`; trả lần hai 409 `LOAN_ALREADY_CLOSED`; đánh giá 201; rating sai 400; xem đánh giá + thống kê 200; sách chưa có PDF trả 409 `BOOK_FILE_NOT_AVAILABLE`; purpose sai 400.
- Tài nguyên không tồn tại: user/loan/review/complaint không tồn tại đều 404; đọc access sách không tồn tại 404 `BOOK_NOT_FOUND`.
- Khiếu nại công khai: gửi multipart 201 kèm mã `KN-...`, tra cứu đúng email 200, sai email 404, dữ liệu sai 400.

### 2.2 FAIL — chi tiết và đề xuất

#### F-A03: Tham số phân trang âm/không hợp lệ được chuẩn hóa thay vì trả 400 — **đã chốt hợp đồng và sửa ngày 19/12/2026**

- **Bước tái hiện:** `GET /api/v1/public/books?page=-1&size=0` (không token) trên backend test.
- **Kỳ vọng theo OpenAPI:** `page` có `minimum: 0`, `size` có `minimum: 1`; kỳ vọng 400 `VALIDATION_FAILED`.
- **Thực tế lúc audit:** HTTP 200; Spring chuẩn hóa `page=0`, `size=20` và trả trang đầu. Bằng chứng `A03` trong `live-requests-responses.jsonl` (kết quả cũ, giữ nguyên làm lịch sử).
- **Phạm vi ảnh hưởng:** mọi endpoint nhận `Pageable` (sách công khai, sách admin, người dùng admin, mượn của tôi, đánh giá...). Không rò rỉ dữ liệu; chỉ lệch tài liệu OpenAPI và không từ chối đầu vào sai.
- **Hướng đã chọn:** validate `page >= 0`, `size >= 1` và trả 400 `VALIDATION_FAILED` (có `fieldErrors`); giữ nguyên quy tắc cắt `size` lớn hơn giới hạn (ví dụ 5000 → 2000). Giá trị không phải số cũng trả 400 `VALIDATION_FAILED` với `fieldErrors.<tên> = invalid value`.
- **Đã sửa:** thêm `StrictPageableHandlerMethodArgumentResolver` (kiểm tra `page`/`size` trước khi Spring chuẩn hóa), đăng ký qua `PaginationWebConfig` với ưu tiên trước resolver mặc định của Spring Data; thêm `InvalidPaginationException` và handler trong `GlobalExceptionHandler` trả cùng hợp đồng `ApiError`.
- **OpenAPI:** giữ `minimum: 0` cho `page`, `minimum: 1` cho `size`; bổ sung mô tả giá trị sai trả 400 `VALIDATION_FAILED` cho tham số phân trang ở mọi endpoint và thêm response `400` cho `GET /api/v1/public/books` trong `docs/api/openapi.yaml`, `docs/api/openapi.json` và bản static `backend/src/lms/src/main/resources/static/openapi/openapi.json`.
- **Kiểm chứng:** test hồi quy `MissingControllerRoutesWebTest.publicBookListRejectsNegativePagination` (kỳ vọng 400 `VALIDATION_FAILED`, `fieldErrors.page`, `fieldErrors.size`, service không được gọi), `publicBookListRejectsNonNumericPagination` và `publicBookListAcceptsValidPagination`. Kết quả chạy: 44/44 test PASS, `BUILD SUCCESS`, log `docs/qa/api-audit-d2287ef-a03/regression-tests-a03.log`.
- **Chạy lại audit live (19/12/2026):** `A03` **PASS**: HTTP 400, mã `VALIDATION_FAILED`, `fieldErrors: {page: "must be greater than or equal to 0", size: "must be greater than or equal to 1"}`. Toàn bộ 57 check PASS. Chi tiết ở mục 2.4.

#### F-F00: Kiểm tra tệp PDF trước điều kiện mượn (lỗi F-03 đã biết — **đã sửa ngày 19/12/2026**)

- **Bước tái hiện:** sách mới tạo chưa có tệp PDF, người dùng chưa mượn; gọi `POST /api/v1/users/me/books/{bookId}/reading-links` với body `{"purpose":"READ"}`.
- **Kỳ vọng theo OpenAPI/thiết kế:** 403 `LOAN_REQUIRED` khi chưa mượn.
- **Thực tế lúc audit:** HTTP 409 `BOOK_FILE_NOT_AVAILABLE` ("this book has no PDF for the requested purpose"). Bằng chứng `F00` và `F02b` trong `live-requests-responses.jsonl` (kết quả cũ, giữ nguyên làm lịch sử). Khi đã có tệp và chưa mượn, kết quả vẫn là `LOAN_REQUIRED` (đã có test cũ).
- **Phạm vi ảnh hưởng:** lộ trạng thái "sách chưa có tệp" cho người dùng chưa mượn; thứ tự kiểm tra lỗi khác tài liệu. Không rò rỉ nội dung.
- **Đã sửa:** trong `CanaryTokenServiceImpl.issue`, với `purpose=READ`, kiểm tra khoản mượn (`LOAN_REQUIRED`) trước, rồi mới tra tệp PDF (`BOOK_FILE_NOT_AVAILABLE`). Với `purpose=PREVIEW`, không cần khoản mượn nên vẫn kiểm tra tệp như cũ.
- **Kiểm chứng:** test hồi quy `CanaryTokenServiceImplTest.issueWithoutLoanAndWithoutFileReportsLoanErrorFirst` (trước là `issueWithoutLoanAndWithoutFileReportsFileErrorFirst`) khẳng định ném `LOAN_REQUIRED` và không truy vấn tệp. Kết quả chạy: 42/42 test PASS, `BUILD SUCCESS`, log `regression-tests-f03.log`.
- **Chạy lại audit live sau khi sửa (19/12/2026):** đã build lại JAR, khởi động backend test cổng 8180 với DB `lms_test` và chạy lại `api_audit_live.py`. Kết quả: 57 check — **56 PASS, 1 FAIL** (chỉ còn F-A03). `F00` **PASS**: HTTP 403 `LOAN_REQUIRED`; `F02b` (đã mượn, chưa có tệp) **PASS**: HTTP 409 `BOOK_FILE_NOT_AVAILABLE`. Bằng chứng mới trong thư mục `docs/qa/api-audit-d2287ef-f03/`, không sửa bằng chứng cũ.

### 2.3 Chạy lại audit live sau khi sửa F-03 (bổ sung 19/12/2026)

- **Lý do:** kiểm chứng hành vi HTTP thực tế của `POST /api/v1/users/me/books/{bookId}/reading-links` sau khi sửa thứ tự kiểm tra.
- **Backend:** JAR mới build từ mã nguồn đã sửa (`./mvnw -B -DskipTests package`), profile `dev`, cổng `127.0.0.1:8180`, DB `lms_test`, SMTP giả cổng 1125. Đã dừng backend test và SMTP giả sau khi chạy xong.
- **Lệnh:** `BASE_URL=http://127.0.0.1:8180 DB_HOST=127.0.0.1 DB_PORT=5432 DB_NAME=lms_test DB_USER=lms_test DB_PASSWORD=lms_test MAIL_LOG=/tmp/lms-mail.log OUT_DIR=docs/qa/api-audit-d2287ef-f03 python3 docs/qa/tools/api_audit_live.py`
- **Kết quả:** `TOTAL=57 PASS=56 FAIL=1`; script trả exit 1 do check `A03` vẫn FAIL như lần audit trước (F-A03 còn mở).
- **F00:** request `POST /api/v1/users/me/books/{bookId}/reading-links` body `{"purpose":"READ"}`, sách chưa có PDF và người dùng chưa mượn → HTTP **403**, mã **`LOAN_REQUIRED`** ("an active loan is required to read this book").
- **F02b:** sách chưa có PDF nhưng người dùng đã mượn → HTTP **409**, mã **`BOOK_FILE_NOT_AVAILABLE`** (kiểm tra tệp sau khoản mượn vẫn hoạt động).
- **Bằng chứng:** `docs/qa/api-audit-d2287ef-f03/audit-run.log`, `live-requests-responses.jsonl`, `matrix.json`, `backend-8180.log`. Bằng chứng lần audit cũ trong `docs/qa/api-audit-d2287ef/` giữ nguyên, không sửa.
- **Ghi chú:** `F00` và `F02b` trong `docs/qa/api-audit-d2287ef-f03/` là kết quả mới; `F00` cũ (409) trong `docs/qa/api-audit-d2287ef/` chỉ còn giá trị lịch sử.

### 2.4 Chạy lại audit live sau khi chốt F-A03 (bổ sung 19/12/2026)

- **Lý do:** kiểm chứng hành vi HTTP thực tế sau khi validate `page >= 0`, `size >= 1` trả 400 `VALIDATION_FAILED`.
- **Backend:** JAR mới build từ mã nguồn đã sửa (`./mvnw -B -DskipTests package`), profile `dev`, cổng `127.0.0.1:8180`, DB `lms_test`, SMTP giả cổng 1125. Đã dừng backend test và SMTP giả sau khi chạy xong.
- **Lệnh:** `BASE_URL=http://127.0.0.1:8180 DB_HOST=127.0.0.1 DB_PORT=5432 DB_NAME=lms_test DB_USER=lms_test DB_PASSWORD=lms_test MAIL_LOG=/tmp/lms-mail.log OUT_DIR=docs/qa/api-audit-d2287ef-a03 python3 docs/qa/tools/api_audit_live.py`
- **Kết quả:** `TOTAL=57 PASS=57 FAIL=0`; script trả exit 0.
- **A03:** request `GET /api/v1/public/books?page=-1&size=0` (không token) → HTTP **400**, mã **`VALIDATION_FAILED`**, `fieldErrors: {"page": "must be greater than or equal to 0", "size": "must be greater than or equal to 1"}`.
- **A02, A03b:** `GET /api/v1/public/books?page=0&size=2` → HTTP 200; `GET /api/v1/public/books?size=5000` → HTTP 200, `size=2000` (vẫn cắt đúng).
- **F00:** vẫn PASS: HTTP 403 `LOAN_REQUIRED`.
- **Bằng chứng:** `docs/qa/api-audit-d2287ef-a03/audit-run.log`, `live-requests-responses.jsonl`, `matrix.json`, `backend-8180.log`, `regression-tests-a03.log`. Bằng chứng các lần audit cũ trong `docs/qa/api-audit-d2287ef/` và `docs/qa/api-audit-d2287ef-f03/` giữ nguyên, không sửa.

## 3. Test hồi quy đã bổ sung

| Tệp | Test mới | Mục đích |
|---|---|---|
| `backend/src/lms/src/test/java/com/soa/gr6/lms/controller/MissingControllerRoutesWebTest.java` | `publicBookListRejectsNegativePagination` | Sau khi chốt F-A03: `page=-1&size=0` trả 400 `VALIDATION_FAILED` kèm `fieldErrors`, service không được gọi (trước là `publicBookListNormalizesNegativePagination`) |
| `backend/src/lms/src/test/java/com/soa/gr6/lms/controller/MissingControllerRoutesWebTest.java` | `publicBookListRejectsNonNumericPagination` | `page=abc` trả 400 `VALIDATION_FAILED`, `fieldErrors.page=invalid value` (F-A03) |
| `backend/src/lms/src/test/java/com/soa/gr6/lms/controller/MissingControllerRoutesWebTest.java` | `publicBookListAcceptsValidPagination` | `page=0&size=2` vẫn trả 200 và truyền đúng trang/kích thước (F-A03) |
| `backend/src/lms/src/test/java/com/soa/gr6/lms/service/imple/CanaryTokenServiceImplTest.java` | `issueWithoutLoanAndWithoutFileReportsLoanErrorFirst` | Sau khi sửa F-03: ghim thứ tự kiểm tra khoản mượn trước tệp, trả `LOAN_REQUIRED` và không truy vấn tệp (F-F00 / F-03) |

- **Chạy test đích:** `cd backend/src/lms && ./mvnw -B test -Dtest=CanaryTokenServiceImplTest,MissingControllerRoutesWebTest`
- **Log:** `regression-tests.log` (trước khi sửa F-03), `regression-tests-f03.log` (sau khi sửa F-03), `docs/qa/api-audit-d2287ef-a03/regression-tests-a03.log` (sau khi chốt F-A03)
- **Kết quả sau khi chốt F-A03:** `Tests run: 44, Failures: 0, Errors: 0, Skipped: 0`; `BUILD SUCCESS` (28 test `CanaryTokenServiceImplTest`, 16 test `MissingControllerRoutesWebTest`).

## 4. Tệp bằng chứng

| Tệp | Nội dung |
|---|---|
| `audit-run.log` | Kết quả 57 check live (55 PASS, 2 FAIL) |
| `live-requests-responses.jsonl` | Request/response thật đã ẩn thông tin nhạy cảm cho từng check |
| `matrix.json` | Kết quả từng check live |
| `matrix-endpoints.md`, `matrix-endpoints.json` | Ma trận 103 operation: COVERED_LIVE / TEST_REF_ONLY / NOT_COVERED |
| `runtime-openapi.json` | OpenAPI lấy từ backend test `/v3/api-docs` |
| `backend-test.log` | Log backend test |
| `regression-tests.log` | Log chạy 42 test hồi quy (trước khi sửa F-03) |
| `regression-tests-f03.log` | Log chạy lại 42 test hồi quy sau khi sửa F-03 |
| `docs/qa/api-audit-d2287ef-f03/audit-run.log` | Log chạy lại 57 check live sau khi sửa F-03 (56 PASS, 1 FAIL là A03) |
| `docs/qa/api-audit-d2287ef-f03/live-requests-responses.jsonl` | Request/response thật đã ẩn thông tin nhạy cảm của lần chạy lại; có F00 403 `LOAN_REQUIRED` |
| `docs/qa/api-audit-d2287ef-f03/matrix.json` | Kết quả từng check của lần chạy lại |
| `docs/qa/api-audit-d2287ef-f03/backend-8180.log` | Log backend test JAR mới trên cổng 8180 |
| `docs/qa/api-audit-d2287ef-a03/audit-run.log` | Log chạy lại 57 check live sau khi chốt F-A03 (57 PASS, 0 FAIL) |
| `docs/qa/api-audit-d2287ef-a03/live-requests-responses.jsonl` | Request/response thật của lần chạy lại; A03 trả 400 `VALIDATION_FAILED` kèm `fieldErrors` |
| `docs/qa/api-audit-d2287ef-a03/matrix.json` | Kết quả từng check của lần chạy lại sau F-A03 |
| `docs/qa/api-audit-d2287ef-a03/backend-8180.log` | Log backend test JAR mới trên cổng 8180 |
| `docs/qa/api-audit-d2287ef-a03/regression-tests-a03.log` | Log chạy 44 test hồi quy sau khi chốt F-A03 |

## 5. Việc chưa làm / bước tiếp theo

- 42 operation chỉ có tham chiếu test tĩnh và 30 operation không có bằng chứng: chưa tuyên bố đã kiểm thử. Cần bổ sung request thật hoặc chạy lại bộ test tương ứng (đặc biệt nhóm dev-v6, page-matching, watermark, leak-predictions, complaint admin).
- Cập nhật `docs/qa/tools/api_qa.sh` và các spec automation còn dùng 28 path cũ để bộ test hiện có chạy được với OpenAPI 103 operation.
- F-F00 (F-03) đã sửa, có test hồi quy và bằng chứng audit live mới: HTTP 403 `LOAN_REQUIRED`.
- F-A03 đã chốt hợp đồng (validate `page >= 0`, `size >= 1` trả 400 `VALIDATION_FAILED`), có test hồi quy và bằng chứng audit live mới: A03 PASS, toàn bộ 57/57 check PASS.
- Database test `lms_test` có thêm dữ liệu audit (user `audit-*@example.test`, sách/danh mục `Audit ...`, khiếu nại); đây là DB test riêng, có thể xóa bằng cách tạo lại database khi cần.
