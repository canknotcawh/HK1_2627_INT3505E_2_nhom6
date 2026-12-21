# Kiểm kê phương thức kiểm thử và checklist còn thiếu

Cập nhật theo tài liệu QA trong repo (báo cáo API ngày 01/12/2026 và cấu hình CI hiện có). Đây là kiểm kê bằng chứng lưu trong repo, không phải xác nhận đã chạy lại ở thời điểm hiện tại.

## Phương thức đang có

- **Unit/domain (Java):** domain, service, validation, mapper, JWT/security, limiter và xử lý lỗi; Spring test suite báo cáo 279 test, 0 fail/error, 7 skip.
- **Web/controller (Java):** kiểm thử MVC/controller, security và response; có các test file/stream, review, leak, rate limit.
- **Integration/database:** migration integrity, canary query, registration atomicity; một số cần PostgreSQL và `LMS_IT=true`. Atomicity đã có báo cáo chạy riêng thành công.
- **API qua HTTP thật:** harness đối chiếu source–OpenAPI–request 75/75 operation; 181 PASS, 0 FAIL, 2 INFO; luồng nghiệp vụ và một số lỗi/phân quyền được kiểm tra trên Tomcat/PostgreSQL/SMTP giả.
- **Python:** pytest cho AI leak predictor và page matching/V6, có CI với PostgreSQL cho nhánh cần DB; AI không gọi provider thật.
- **UI/E2E:** Playwright suites cho main/admin web và API trong `e2e/` và `automation_test/`; workflow CI có chạy Playwright.
- **Build/CI/deployment:** frontend build, Maven verify, Python checks, shell/deploy tests; có workflow staging/performance. Các lần chạy gần nhất không được xác nhận bởi tài liệu QA ngày 01/12.
- **Hiệu năng:** chỉ smoke 10 request tuần tự cho 3 endpoint, DB 3 sách; không phải benchmark/SLA.

## Checklist cần hoàn tất hoặc cập nhật bằng chứng

### Đã được báo cáo là chưa kiểm thử / chưa đủ bằng chứng

- [ ] Google login với token hợp lệ trong môi trường test; kiểm chữ ký, issuer/audience, hết hạn và email chưa xác minh.
- [ ] Hết hạn theo thời gian cho READ (30 phút), PREVIEW (15 phút), access token (15 phút); thêm biên ngay trước/sau TTL.
- [ ] Đạt ngưỡng rate limit stream (120/phút/token), kiểm cửa sổ reset và token khác nhau.
- [ ] Upload kích thước vượt giới hạn (>50 MB) và xác nhận 413; thử PDF nhiều trang, hỏng cấu trúc, metadata bất thường.
- [ ] Cạnh tranh giao dịch: hai lượt mượn cuối, cập nhật tồn kho, hai admin sửa/thu hồi cùng bản ghi; xác minh bất biến DB.
- [ ] Token access còn hạn sau đổi mật khẩu: xác minh chính sách mong muốn và kiểm token hiện hành + refresh session.
- [ ] Chạy lại bộ catalog quy mô đầy đủ 6.109 sách và ghi lại kết quả.
- [ ] Hoàn tất các integration test có điều kiện (MigrationIntegrity, CanaryGroupQuery, LmsApplicationTests) trong DB CI tương ứng; giữ log từng test. RegistrationAtomicity đã có bằng chứng chạy riêng theo báo cáo.
- [ ] Chạy/ghi lại UI trên browser, Mailpit thật và luồng Google Identity Services; hiện báo cáo API không xác nhận các tích hợp này.

### Mở rộng để tăng khả năng bắt lỗi thực tế

- [ ] **Kiểm thử hợp đồng:** tự động so sánh OpenAPI với route và response; bổ sung `Location` cho 201, 422/400, phân trang và schema lỗi.
- [ ] **Phân quyền âm:** ma trận guest/user/admin, chủ sở hữu vs người khác, tài khoản khóa, token thu hồi; xác nhận không rò dữ liệu ở body/header.
- [ ] **Biên và dữ liệu xấu:** null/rỗng/Unicode/độ dài tối đa, ID không tồn tại, sort/filter sai, pagination âm/quá lớn, upload MIME giả và file rỗng.
- [ ] **Tính nguyên tử/khả năng phục hồi:** lỗi SMTP/DB, retry và idempotency; xác nhận không có bản ghi dở dang hoặc gửi trùng.
- [ ] **Hiệu năng/tải:** đặt SLA rõ, đo p95/p99, throughput và lỗi ở tải tăng dần; kiểm pool DB, query plan và soak test. Không dùng smoke tuần tự làm bằng chứng SLA.
- [ ] **Bảo mật:** dependency/container scan, secret scan, SAST/DAST có phạm vi, kiểm CORS/CSRF/CSP/headers, brute force và giới hạn tài nguyên; ghi nhận phát hiện và ngoại lệ.
- [ ] **Khả năng truy cập và tương thích:** kiểm keyboard/focus/labels/contrast, desktop/mobile, ít nhất Chromium + Firefox/WebKit nếu mục tiêu hỗ trợ.
- [ ] **Độ bền test:** coverage theo nhánh cho logic trọng yếu và mutation test có chọn lọc để chứng minh assertion phát hiện lỗi; không đặt mục tiêu phần trăm giả tạo.

## Tiêu chuẩn để checklist được xem là hoàn tất

Mỗi dòng cần có: phạm vi/tiền điều kiện, lệnh hoặc workflow tái lập, commit và môi trường, kết quả pass/fail/skip, log/report, lỗi tạo ra và xác nhận hồi quy. Ghi rõ phần không chạy và lý do; không đổi nhãn skip thành pass, không tạo số liệu hay ảnh chụp giả. Với lỗi đã sửa, giữ test hồi quy tái hiện được và cho thấy test đỏ trước sửa hoặc mô tả bằng chứng tương đương.

## Bằng chứng chạy kiểm tra nền tảng — commit `d2287ef` (19/12/2026)

Ghi bổ sung từ lần chạy ngày 19/12/2026 trên máy local (Ubuntu, Java 25.0.5.1, Node 24.24.0, Python 3.14.4; page matching dùng Python 3.12). Môi trường: local, PostgreSQL 18 local trên `127.0.0.1:5432`. Các kết quả và mục bên trên được giữ nguyên, không sửa. Thư mục log: `docs/qa/logs/2026-12-19-d2287ef/`.

### 1. Kết quả theo nhóm

| Nhóm kiểm tra | Lệnh / phạm vi | Kết quả | Phân loại | Log |
|---|---|---|---|---|
| Backend Java unit/web/verify | `cd backend/src/lms && ./mvnw -B clean verify` (không đặt biến DB) | 357 test, 0 failure, 0 error, 11 skipped; coverage check đạt; BUILD SUCCESS | **PASS** (có 11 SKIP) | `backend-mvn-verify.log` |
| Frontend bạn đọc (`main-web`) | `cd frontend/main-web && npm run build` | Build thành công; cảnh báo chunk > 500 kB | **PASS** | `frontend-main-web-build.log` |
| Frontend quản trị (`admin-web`) | `cd frontend/admin-web && npm run build` | Build thành công; cảnh báo chunk > 500 kB | **PASS** | `frontend-admin-web-build.log` |
| Python AI (`ai-leak-predictor`) | `python -m pytest -q` (venv Python 3.14, `requirements.txt`) | 122 passed | **PASS** | `ai-pytest.log` |
| Page matching và V6 (không cần DB) | `python -m pytest -q -o 'python_files=test_*.py' -rs` (venv Python 3.12, torch 2.7.1+cpu) | 39 passed, 1 skipped (`test_index_pdf.py`) | **PASS** (1 SKIP ở lần chạy này) | `page-pytest.log`, `page312-pip-install.log` |
| Integration test Java có điều kiện | `./mvnw -B test -Dtest=...` với `LMS_IT=true`, `LMS_TEST_DB_URL`, `PREVIEW_TEST_JDBC_URL` trỏ tới DB test `lms_test` | 11/11 test pass, 0 fail, 0 error, 0 skip; BUILD SUCCESS | **PASS** | `backend-integration-tests.log` |
| `test_index_pdf.py` (page matching cần PostgreSQL) | `PREVIEW_INDEX_TEST_DB=true PGDATABASE=page_tests ... pytest -q -rs test_index_pdf.py` | 1 passed | **PASS** | `page-index-pytest.log`, `page-index-pip-install.log` |
| Deployment checks — cú pháp shell | `bash -n` cho `.github/scripts/deploy-web.sh` và `deployment/home-server/deploy-staging.sh` | Cả hai exit 0 | **PASS** | `deploy-checks.log`, `deploy-shellchecks.log` |
| Deployment checks — shellcheck | ShellCheck 0.10.0 (bản nhị phân trong `/tmp`, máy chưa cài) cho 2 script | Cả hai exit 0, không cảnh báo | **PASS** | `deploy-shellchecks.log` |
| Deployment checks — unittest | `python3 -m unittest discover -s deployment/home-server/tests -v` | 11 test OK (Docker/curl giả) | **PASS** | `deploy-checks.log` |

Tổng trong lần chạy này: **0 FAIL**. Ở lần chạy đầu, 11 integration test Java và `test_index_pdf.py` ở trạng thái **BLOCKED/SKIP** do chưa có DB test tách biệt; sau khi tạo role `lms_test` có `CREATEDB` và database `lms_test`, `page_tests` trên PostgreSQL local, cả hai nhóm đã chạy lại và **PASS**.

### 2. Chi tiết integration test Java (11 test)

- Điều kiện chạy: `LMS_IT=true`, `LMS_TEST_DB_URL=jdbc:postgresql://127.0.0.1:5432/lms_test`, `LMS_TEST_DB_USER=lms_test`, `LMS_TEST_DB_PASSWORD=lms_test`, `PREVIEW_TEST_JDBC_URL=jdbc:postgresql://127.0.0.1:5432/lms_test`, `PREVIEW_TEST_JDBC_USER=lms_test`, `PREVIEW_TEST_JDBC_PASSWORD=lms_test`, `DB_HOST=127.0.0.1`, `DB_PORT=5432`, `DB_NAME=lms_test`, `DB_USER=lms_test`, `DB_PASSWORD=lms_test`, cùng `JWT_SECRET`, `CANARY_IP_PEPPER`, `AI_LEAK_INTERNAL_API_KEY` như CI.
- `MigrationIntegrityTest`: 2 PASS (Flyway trên DB trống, schema khớp entity).
- `LeakInvestigationServiceIntegrationTest`: 3 PASS.
- `LmsApplicationTests`: 1 PASS.
- `CanaryGroupQueryTest`: 3 PASS.
- `RegistrationAtomicityTest`: 1 PASS. Log có dòng `ERROR ... EmailVerificationService : Email verification delivery failed` — đây là thông báo mong đợi do test cố tình giả lập SMTP lỗi, không phải FAIL.
- `BookPreviewForensicsIntegrationTest`: 1 PASS.
- Không dùng database dev `lms` và không dùng Neon staging. Các DB/schema tạm do test tạo đã được test tự xóa.

### 3. Lỗi (FAIL) và ghi chú

- Không có FAIL trong các kiểm tra đã chạy.
- Ghi chú môi trường: Docker daemon không chạy nên dùng PostgreSQL 18 local thay cho Docker Compose; `shellcheck` chưa cài nên dùng bản nhị phân chính thức trong `/tmp`, không cài vào hệ thống; venv Python đặt trong `/tmp` và đã xóa sau khi chạy.
- Không sửa kết quả test, không đổi SKIP thành PASS.

### 4. Tài liệu và log liên quan

- Báo cáo lần chạy đầu: `docs/qa/logs/2026-12-19-d2287ef/REPORT.md`
- Báo cáo chạy lại integration test: `docs/qa/logs/2026-12-19-d2287ef/REPORT-INTEGRATION.md`
- Kế hoạch kiểm thử commit: `docs/qa/TEST_PLAN_d2287ef.md`
- Toàn bộ log: `docs/qa/logs/2026-12-19-d2287ef/`

## Bổ sung: PostgreSQL test riêng và luồng email — 19/12/2026

Ghi bổ sung từ lần chạy ngày 19/12/2026 (UTC 07:07–07:15). Môi trường: local, PostgreSQL 18.7 trên `127.0.0.1:5432`, Mailpit v1.21.8 (SMTP `127.0.0.1:1025`, API `127.0.0.1:8025`). Mã nguồn: cây làm việc tại commit gốc `d2287ef` cộng thay đổi chưa commit của F-03/F-A03; chưa commit gì thêm. Môi trường chỉ dùng 2 DB test mới `lms_it_d2287ef`, `lms_it_email_d2287ef` (role `lms_test`) và Mailpit local. Không chạm DB dev `lms`, backend dev cổng 8080, staging/Neon hay production. Các mục và kết quả bên trên được giữ nguyên, không sửa. Thư mục log: `docs/qa/logs/2026-12-19-d2287ef-db-email/`; báo cáo chi tiết: `docs/qa/logs/2026-12-19-d2287ef-db-email/REPORT.md`.

### 1. Schema ban đầu và phiên bản DB

- Hai DB test mới tinh có **0 bảng** trong schema `public`; `flyway_schema_history` = `NULL`.
- Sau Flyway: **32 bảng**; version 4→32 đều `success = true`; schema hiện tại version **32**.
- Dữ liệu ban đầu: 0 user, 0 challenge, 0 canary token.
- Lệnh tạo DB, kiểm tra schema, migration: xem `setup.log`, `email-db-initial.log` (DB test mới, không dùng DB có dữ liệu người dùng).

### 2. Kết quả theo nhóm

| Nhóm kiểm tra | Phạm vi | PASS | FAIL | SKIP | Kết quả chung | Log |
|---|---|---:|---:|---:|---|---|
| Integration test Java trên PostgreSQL test thật | `MigrationIntegrityTest`, `LeakInvestigationServiceIntegrationTest`, `LmsApplicationTests`, `CanaryGroupQueryTest`, `RegistrationAtomicityTest`, `BookPreviewForensicsIntegrationTest` (`LMS_IT=true`, DB `lms_it_d2287ef`) | 11 | 0 | 0 | **PASS** (11, 0 failure, 0 error, 0 skipped; BUILD SUCCESS) | `backend-integration-tests.log` |
| Canary query trên dữ liệu seed | Seed 2 sách, 6 user, 12 token, 12 nhóm rồi chạy lại `CanaryGroupQueryTest` | 3 | 0 | 0 | **PASS** (3, 0 skip; giữ nguyên 12 token/12 nhóm) | `canary-seed.log`, `canary-query-seeded-test.log` |
| Registration atomicity (SMTP lỗi) | `RegistrationAtomicityTest` với SMTP giả lập lỗi | 1 | 0 | 0 | **PASS** (0 user `atomic-%` còn lại; dòng `ERROR ... Email verification delivery failed` là lỗi cố ý) | `backend-integration-tests.log` |
| Build JAR cho backend test | `./mvnw -B -DskipTests package` | — | — | — | **PASS** (BUILD SUCCESS) | `backend-package.log` |
| Luồng email live trên Mailpit/SMTP chết | 5 kịch bản A–E, kiểm tra HTTP + DB + Mailpit từng bước | 128 | 0 | 0 | **PASS** (128 assertion PASS, 0 FAIL, exit 0) | `email-flow-run.log`, `email-flow-evidence.jsonl` |

Tổng trong lần chạy này: **0 FAIL**, **0 SKIP**.

### 3. Chi tiết 5 kịch bản luồng email

| Kịch bản | Kết quả chính | Bất biến đã xác minh |
|---|---|---|
| A. Đăng ký → mail → xác minh → đăng nhập | Register 200, Mailpit 1 mail, confirm 200, replay 400 `EMAIL_VERIFICATION_INVALID`, login 200 | 1 user + 1 challenge; `SHA-256(OTP) = otp_hash`, `SHA-256(token) = token_hash`, hash dài 64; sau confirm user `email_verified=true`, challenge có `consumed_at`; replay không đổi dữ liệu |
| B. Resend trong cooldown và sau cooldown | Resend ngay 200 không gửi thêm mail; sau 2s gửi mail mới; token cũ 400, token mới 200 | Trong cooldown: vẫn 1 mail, challenge và hash giữ nguyên. Sau cooldown: 2 mail, vẫn 1 challenge, hash xoay mới, `last_sent_at` tăng |
| C. OTP sai và retry | OTP sai 2 lần trả 400; OTP đúng 200; replay 400 | `failed_attempts` tăng 1 rồi 2 và giữ bền vững; chưa consume khi sai; OTP đúng xác minh user và consume challenge |
| D. SMTP lỗi, rollback và retry | Register qua SMTP chết trả 503 `EMAIL_VERIFICATION_DELIVERY_FAILED`; retry qua Mailpit 200; resend qua SMTP chết trả 200 thông điệp chung; retry resend 200; confirm 200 | Register lỗi: 0 user, 0 challenge, 0 mail (rollback trọn giao dịch); retry: đúng 1/1/1 và hash khớp mail; resend lỗi: toàn bộ challenge + user giữ nguyên, không thêm mail; log 8183 có 2 dòng `Email verification delivery failed`; retry resend: 2 mail, vẫn 1 challenge, hash xoay |
| E. Đăng ký trùng khi đang chờ xác minh | Register lần 2 trả 409 `EMAIL_ALREADY_REGISTERED` | Vẫn 1 user, 1 challenge không đổi, không thêm mail |

Bất biến toàn cục cuối (`final-state.log`): 0 challenge mồ côi, 0 email trùng, 0 user chưa xác minh thiếu challenge, 0 challenge consume nhưng user chưa xác minh, 0 user xác minh nhưng challenge chưa consume, 0 hash sai độ dài; tổng 5 user/5 challenge (4 đã xác minh + consume, 1 của kịch bản E còn chờ).

### 4. Lệnh chạy chính

- Integration test: xem mục 2.1 trong `docs/qa/logs/2026-12-19-d2287ef-db-email/REPORT.md` (đặt `LMS_IT=true`, `LMS_TEST_DB_URL`/`PREVIEW_TEST_JDBC_URL` trỏ `lms_it_d2287ef`, `DB_NAME=lms_it_d2287ef`, rồi `./mvnw -B test -Dtest=...`).
- Luồng email: chạy 2 backend test cổng 8182 (SMTP Mailpit 1025) và 8183 (SMTP chết 2525) trỏ `lms_it_email_d2287ef`, rồi `BASE_GOOD=http://127.0.0.1:8182 BASE_DOWN=http://127.0.0.1:8183 MAILPIT=http://127.0.0.1:8025 DB_NAME=lms_it_email_d2287ef OUT=docs/qa/logs/2026-12-19-d2287ef-db-email/email-flow-evidence.jsonl python3 docs/qa/tools/email_flow_it.py` (chi tiết lệnh và biến môi trường trong mục 3.1 của báo cáo).

### 5. Ghi chú và quan hệ với checklist trên

- Không có FAIL/SKIP mới. Dòng `ERROR ... Email verification delivery failed` trong log là lỗi SMTP được cố tình giả lập để kiểm tra rollback, không phải test fail.
- Đã xử lý một phần các mục checklist còn thiếu: integration test có điều kiện (MigrationIntegrity, CanaryGroupQuery, LmsApplicationTests, RegistrationAtomicity) chạy trên DB test riêng; tính nguyên tử/khả năng phục hồi với lỗi SMTP, retry và không gửi trùng; Mailpit thật cho luồng xác minh email (phần Google Identity Services và UI browser vẫn chưa có bằng chứng mới).
- Các mục trên không được đổi nhãn: mục nào chưa chạy vẫn để mở, không đổi SKIP cũ thành PASS.
- Dọn dẹp: đã dừng backend test 8182/8183, cổng đóng; Mailpit về 0 message; giữ 2 DB test chứa dữ liệu tổng hợp (`@lms.local`, `canary-it-*`). Không commit, không push.

## Bổ sung: Playwright UI/API và sửa lỗi Escape dialog sách — 19/12/2026

Ghi bổ sung từ lần chạy Playwright ngày 19/12/2026 (local, Ubuntu 26.04, Node 24.24.0, Playwright 1.58.2 với Chromium cài sẵn qua thư mục tạm, backend test cổng 8186 + DB test riêng `lms_ui_d2287ef`, main-web 5273, admin-web 5275, Mailpit local). Không chạm DB dev `lms`, backend dev cổng 8080, staging/Neon hay production. Các mục và kết quả bên trên được giữ nguyên, không sửa. Báo cáo chi tiết: `docs/qa/playwright-d2287ef/REPORT.md`; bằng chứng: `docs/qa/playwright-d2287ef/`.

### 1. Kết quả Playwright

| Phạm vi | Kết quả | Exit | Bằng chứng |
|---|---|---:|---|
| `automation_test` toàn bộ (UI + API + spec bổ sung), lần chạy trước sửa | 88 PASS, 2 FAIL, 2 SKIP, 0 flaky (2.9 phút) | 1 | `automation-report/`, `automation-results.json`, `automation-run.log`, `automation-artifacts/` |
| `e2e` (landing, complaint, api-rest) | 19 PASS, 0 FAIL (11.6 giây) | 0 | `e2e-report/`, `e2e-results.json`, `e2e-run.log` |
| `automation_test` toàn bộ (UI + API + spec bổ sung), chạy lại sau sửa Escape, 21/12/2026 (93 test) | 90 PASS, 1 FAIL, 2 SKIP, 0 flaky (2.8 phút) | 1 | `rerun-full-after-fix/automation-run.log`, `rerun-full-after-fix/automation-results.json`, `rerun-full-after-fix/automation-exit-code.txt` |
| `checklist-gaps.ui.spec.ts` sau sửa Escape (17 test) | 16 PASS, 0 FAIL, 1 SKIP (Google BLOCKED) (17.9 giây) | 0 | `rerun-after-fix/checklist-gaps-run.log`, `rerun-after-fix/checklist-gaps-results.json`, `rerun-after-fix/checklist-gaps-report/` |
| Build admin-web sau sửa | Thành công, chỉ cảnh báo chunk > 500 kB | 0 | `rerun-after-fix/admin-web-build.log` |

Đã chạy lại toàn bộ suite `automation_test` sau khi sửa lỗi Escape (21/12/2026): 90 PASS, 1 FAIL, 2 SKIP, 0 flaky, exit 1. Các kết quả 88/2/2 là của lần chạy trước sửa. FAIL duy nhất còn lại là lỗi môi trường Python V6 (`documents.api.spec.ts`), 2 SKIP là Google BLOCKED và `leak.api.spec.ts`. Riêng `checklist-gaps.ui.spec.ts` đạt 16 PASS, 0 FAIL, 1 SKIP; cả hai test dialog Thêm sách/Sửa sách đóng bằng Escape đều PASS.

### 2. Phân loại lỗi

- **Lỗi sản phẩm — đã sửa:** dialog “Thêm sách”/“Sửa sách” trên admin-web (`frontend/admin-web/src/pages/BookCatalog.tsx`) không đóng bằng phím Escape. Lần chạy đầu FAIL ở test “Bàn phím | Dialog Thêm sách nhận focus và đóng bằng Escape”. Đã thêm xử lý `Escape` khi dialog mở (bỏ qua khi đang lưu), áp dụng cho cả hai dialog dùng chung `formOpen`; bổ sung test “Bàn phím | Dialog Sửa sách nhận focus và đóng bằng Escape”. Chạy lại: cả hai test PASS. Bằng chứng lỗi ban đầu giữ nguyên trong `automation-artifacts/checklist-gaps.ui-Checklis-d82cd-n-focus-và-đóng-bằng-Escape-chromium/`; bằng chứng sau sửa trong `rerun-after-fix/`.
- **Lỗi môi trường — chưa khắc phục:** `documents.api.spec.ts` FAIL tại API xem trước PDF (`GET /api/v1/public/books/{id}/preview/pages/1` trả 503 `DEV_V6_PYTHON_UNAVAILABLE`) do máy thiếu lệnh `python` và các gói Python V6 (`numpy`, `cv2`, `Pillow`). Không phải lỗi sản phẩm; không đánh dấu PASS. Còn 3 test khác trong file PASS.
- **SKIP/BLOCKED:** “Google Sign-In | Đăng nhập Google trong cấu hình test hợp lệ” — thiếu Google OAuth client ID/ID token hợp lệ cho môi trường test, không đánh dấu PASS; test trạng thái thiếu `VITE_GOOGLE_CLIENT_ID` PASS. `leak.api.spec.ts` SKIP do thiếu cấu hình AI/fixture thật.
- Không có test flaky trong các lần chạy.

### 3. Quan hệ với checklist trên

- Đã có thêm bằng chứng UI browser trên main-web/admin-web và Mailpit thật (kịch bản nhiều bước `mail.ui.spec.ts` PASS), nhưng mục “Chạy/ghi lại UI trên browser, Mailpit thật và luồng Google Identity Services” **vẫn để mở**: luồng Google Identity Services thật chưa chạy (BLOCKED).
- Mục “Khả năng truy cập và tương thích” **vẫn để mở**: đã kiểm thao tác bàn phím cơ bản (Tab/Enter đăng nhập main+admin, nhập OTP và mũi tên, đổi tên thể loại Enter/Escape, đóng dialog Thêm sách/Sửa sách bằng Escape) và nhãn/focus cơ bản; chưa kiểm contrast, toàn bộ luồng chỉ dùng bàn phím, desktop/mobile và Firefox/WebKit.
- Các mục còn lại trong checklist không thay đổi: chưa có bằng chứng mới, vẫn để mở; không đổi SKIP thành PASS.
- Dọn dẹp sau chạy lại: đã dừng backend 8186 và frontend 5273/5275, cổng đóng; Mailpit về 0 message; xóa `/tmp/pw-browsers`, `/tmp/lms-ui-storage`, `/tmp/lms-ui-preview`. Giữ DB test `lms_ui_d2287ef`. Không commit, không push.
- Dọn dẹp sau chạy lại toàn bộ ngày 21/12/2026: đã dừng backend 8186, frontend 5273/5275 và Mailpit test; cổng đóng; Mailpit về 0 message; xóa `/tmp/pw-browsers`, `/tmp/lms-ui-storage`, `/tmp/lms-ui-preview`, `/tmp/lms-mailpit`. Giữ DB test `lms_ui_d2287ef`. Không commit, không push.

## Rà soát lại JUnit và pytest — 21/12/2026

Ghi bổ sung từ lần chạy lại ngày 21/12/2026 (local, PostgreSQL 18 local; mã nguồn HEAD `ac21141`, chưa commit gì thêm). Không chạm DB dev `lms`, backend dev cổng 8080, staging/Neon hay production. Thư mục log: `docs/qa/logs/2026-12-21-junit-pytest/`; báo cáo chi tiết: `docs/qa/logs/2026-12-21-junit-pytest/REPORT.md`. Các kết quả bên trên giữ nguyên, không sửa.

| Nhóm | Kết quả | Exit | Log |
|---|---|---:|---|
| JUnit `./mvnw -B clean verify` với `LMS_IT=true` trên DB test mới | **362 test, 0 failure, 0 error, 0 skipped**; coverage check đạt; BUILD SUCCESS | 0 | `backend-mvn-verify.log` |
| pytest page matching (Python 3.12, torch 2.7.1+cpu, có `PREVIEW_INDEX_TEST_DB=true`/`page_tests`) | **40 passed**, 0 skipped | 0 | `page-pytest.log` |
| pytest AI leak predictor (Python 3.14) | **122 passed**, 0 skipped | 0 | `ai-pytest.log` |

- **Không tìm thấy lỗi sản phẩm mới** trong JUnit và pytest; 5 lớp integration test Java trước đây skip nay chạy thật trên DB test mới và PASS, 0 SKIP.
- Lỗi môi trường đã xử lý khi chạy: venv pytest page matching mới thiếu `torch` làm FAIL 1 test `PreprocessingTest...`; đã cài `torch==2.7.1+cpu` và chạy lại đạt 40 passed. Không phải lỗi sản phẩm.
- Vấn đề vệ sinh bộ test (mức thấp, không sửa mã): `page-matching/spread_v6_test.py` có hàm `test_key()` nên `pytest` mặc định thu thập nhầm thành test và FAIL khi thiếu `APP_BOOK_PREVIEW_V6_TEST_KEY`; CI dùng `-o 'python_files=test_*.py'` nên không ảnh hưởng.
- Dọn dẹp: xóa venv tạm `/tmp/lms-page-venv-20261221`, `/tmp/lms-ai-venv-20261221` và DB test tạm `lms_junit_20261221`; giữ các DB test cũ. Không commit, không push.

## Bổ sung bộ test nghiêm khắc JUnit và pytest — 21/12/2026

Ghi bổ sung từ lần chạy ngày 21/12/2026 (local, PostgreSQL 18 local; mã nguồn HEAD `ac21141` cộng thay đổi chưa commit). Không chạm DB dev `lms`, backend dev cổng 8080, staging/Neon hay production. Thư mục log: `docs/qa/logs/2026-12-21-strict-tests/`; báo cáo chi tiết: `docs/qa/logs/2026-12-21-strict-tests/REPORT.md`. Các kết quả bên trên giữ nguyên, không sửa.

- **Test mới (91):** 6 lớp JUnit (`PasswordPolicyStrictTest`, `JwtServiceStrictTest`, `JwtSecretValidatorStrictTest`, `RateLimiterStrictTest`, `StrictPageableHandlerMethodArgumentResolverStrictTest`, `DomainBoundaryStrictTest` — 39 test); `backend/src/ai-leak-predictor/tests/test_strict_contracts.py` (32 test); `backend/src/lms/page-matching/test_strict_matching.py` (20 test). Đã rà soát, bỏ các test trùng với bộ test hiện có (108 → 91). Tập trung vào biên, đầu vào sai, token giả mạo, tranh chấp luồng, cache/buffer cực trị và hợp đồng API.
- **Lỗi sản phẩm phát hiện, giữ nguyên chưa sửa (2):** không sửa mã nguồn sản phẩm; 2 file đã sửa tạm được hoàn tác về HEAD, các test tương ứng đánh dấu `@Disabled` kèm lý do lỗi đã biết (4 test skip).
  - `JwtService.java`: token thiếu `exp` vẫn được chấp nhận, token thiếu `sub` gây NPE thay vì 401, `refreshTokenExpiry` nhận cả access token.
  - `StrictPageableHandlerMethodArgumentResolver.java`: `page`/`size` có khoảng trắng (ví dụ `" 2 "`) qua kiểm tra nhưng Spring Data trả về mặc định 0/20.
- **Kết quả:** test mới JUnit **39 test (35 PASS, 4 SKIP lỗi đã biết)**, pytest AI **32 PASS**, pytest page **20 PASS**. Hồi quy toàn bộ: JUnit **401 test (397 PASS, 4 SKIP, 0 FAIL)**; pytest AI **154 PASS**; pytest page matching **60 PASS**. Tổng 615 test: **611 PASS, 4 SKIP, 0 FAIL**.
- Dọn dẹp: đã xóa venv tạm và DB test `lms_strict_20261221`; giữ DB test cũ. Không commit, không push.

## Bổ sung test database nghiêm khắc — 21/12/2026

Ghi bổ sung từ lần chạy ngày 21/12/2026 (local, PostgreSQL local; mã nguồn HEAD `ac21141` cộng thay đổi chưa commit; không sửa mã nguồn sản phẩm). Không chạm DB dev `lms`, backend dev cổng 8080, staging/Neon hay production. Thư mục log: `docs/qa/logs/2026-12-21-db-strict-tests/`; báo cáo chi tiết: `docs/qa/logs/2026-12-21-db-strict-tests/REPORT.md`. Các kết quả bên trên giữ nguyên, không sửa.

- **Test DB (17):** `DatabaseConstraintStrictTest` chạy trên database tạm migrate bằng Flyway thật: kiểm tra lịch sử migration/index, CHECK/UNIQUE/FK, cascade/set-null, trigger phiên bản page matching theo từng câu lệnh. Đã rà soát, bỏ 4 test trùng/ít giá trị và các kiểm tra trùng.
- **Test mượn đồng thời (1):** `LoanServiceConcurrencyStrictTest` cho 2 người dùng mượn bản cuối cùng qua `LoanServiceImpl` cùng thời điểm; đúng 1 lượt thành công, lượt kia nhận `NO_COPIES_AVAILABLE`; còn 0 bản khả dụng, chỉ 1 loan thuộc người thắng.
- **Kết quả:** 2 lớp test trên **18 PASS**; hồi quy JUnit toàn bộ **419 test (415 PASS, 4 SKIP lỗi sản phẩm đã biết, 0 FAIL)**. Tổng các nhóm test hiện có: 633 test (629 PASS, 4 SKIP, 0 FAIL).
- Dọn dẹp: đã xóa các DB tạm `lms_db_strict_check`, `lms_strict_20261221`; giữ DB test cũ. Không commit, không push.
