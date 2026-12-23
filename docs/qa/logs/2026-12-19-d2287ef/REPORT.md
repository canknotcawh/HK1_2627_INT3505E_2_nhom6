# Báo cáo chạy kiểm tra nền tảng — commit `d2287ef`

- **Ngày chạy:** 19/12/2026
- **Commit:** `d2287ef0909f73ebef638858483922dd90729da4`
- **Môi trường:** Local — máy của người dùng (Ubuntu, Java 25.0.5.1, Node 24.24.0, Python 3.14.4; dùng thêm Python 3.12 cho page matching)
- **Thư mục log:** `docs/qa/logs/2026-12-19-d2287ef/`
- **Nguyên tắc:** Không sửa kết quả test, không đổi SKIP thành PASS. Không chạy lệnh ghi/xóa dữ liệu trên DB dev `lms` hay Neon staging.

## 1. Tổng hợp phân loại

| Nhóm kiểm tra | Lệnh / phạm vi | Kết quả | Phân loại |
|---|---|---|---|
| Backend Java (unit + web + verify) | `cd backend/src/lms && ./mvnw -B clean verify` | 357 test, 0 failure, 0 error, 11 skipped; BUILD SUCCESS; coverage check đạt | **PASS** (có 11 SKIP) |
| Integration tests Java có điều kiện | 5 lớp, 11 test (xem mục 3) | Chưa chạy được do thiếu DB test tách biệt có quyền `CREATEDB` | **BLOCKED** (11 test đang SKIP trong lần chạy trên) |
| Frontend bạn đọc (`main-web`) | `cd frontend/main-web && npm run build` | Build thành công (Vite build 839ms); có cảnh báo chunk >500 kB | **PASS** |
| Frontend quản trị (`admin-web`) | `cd frontend/admin-web && npm run build` | Build thành công (Vite build 716ms); có cảnh báo chunk >500 kB | **PASS** |
| Python AI (`ai-leak-predictor`) | `python -m pytest -q` (venv `/tmp`, requirements.txt) | 122 passed | **PASS** |
| Page matching và V6 | `python -m pytest -q -o 'python_files=test_*.py'` (venv Python 3.12, torch 2.7.1+cpu, requirements.txt) | 39 passed, 1 skipped | **PASS** (có 1 SKIP) |
| Page matching — test cần PostgreSQL | `test_index_pdf.py` | SKIP: `requires a disposable PostgreSQL schema` (`PREVIEW_INDEX_TEST_DB` không đặt) | **SKIP** (BLOCKED bởi DB test) |
| Deployment checks — cú pháp shell | `bash -n .github/scripts/deploy-web.sh`, `bash -n deployment/home-server/deploy-staging.sh` | Cả hai exit 0 | **PASS** |
| Deployment checks — shellcheck | `shellcheck` v0.10.0 (tải bản nhị phân vào `/tmp` vì máy chưa cài) cho 2 script | Cả hai exit 0, không cảnh báo | **PASS** |
| Deployment checks — unittest | `python3 -m unittest discover -s deployment/home-server/tests -v` | 11 test OK (test dùng Docker/curl giả, không chạm server thật) | **PASS** |

Tổng: **0 FAIL** trong các kiểm tra đã chạy. **12 SKIP/BLOCKED**: 11 integration test Java và 1 test page matching cần PostgreSQL test.

## 2. Chi tiết từng nhóm

### 2.1 Backend Java

- Log: `backend-mvn-verify.log`
- Lệnh: `cd backend/src/lms && ./mvnw -B clean verify`
- Môi trường: không đặt `LMS_IT`, `LMS_TEST_DB_URL`, `PREVIEW_TEST_JDBC_URL`.
- Kết quả: `Tests run: 357, Failures: 0, Errors: 0, Skipped: 11`; `BUILD SUCCESS`; `All coverage checks have been met.`
- Đây là kiểm tra không ghi dữ liệu vào DB nào.

### 2.2 Frontend

- Log: `frontend-main-web-build.log`, `frontend-admin-web-build.log`
- Lệnh: `npm run build` trong từng thư mục (dùng `node_modules` có sẵn của máy; không chạy `npm ci`, không đổi `package-lock.json`).
- Kết quả: cả hai exit 0. Cảnh báo không chặn build: "Some chunks are larger than 500 kB after minification."

### 2.3 Python AI

- Log: `ai-pytest.log`, `ai-pip-install.log`
- Venv tạo tại `/tmp/lms-ai-venv` từ Python 3.14.4, cài `backend/src/ai-leak-predictor/requirements.txt`.
- Kết quả: `122 passed in 0.64s`. Không gọi provider AI thật.

### 2.4 Page matching và V6

- Log: `page312-pip-torch.log`, `page312-pip-install.log`, `page-pytest.log`
- Máy chỉ có `python3` mặc định là 3.14.4 nên gói `paddlepaddle==3.2.2` không có bản cài và `torch==2.7.1` không có trên index CPU cho 3.14. Đã dùng `/home/cank/.local/bin/python3.12` (giống CI) để tạo venv `/tmp/lms-page-venv312`, cài đúng `torch==2.7.1 torchvision==0.22.1` (CPU) và `requirements.txt`.
- Lệnh: `cd backend/src/lms/page-matching && /tmp/lms-page-venv312/bin/python -m pytest -q -o 'python_files=test_*.py' -rs`
- Kết quả: `39 passed, 1 skipped, 5 warnings in 18.30s`.
- Skip: `test_index_pdf.py:17: requires a disposable PostgreSQL schema`. Lý do: biến `PREVIEW_INDEX_TEST_DB` không đặt.

### 2.5 Deployment checks

- Log: `deploy-checks.log`, `deploy-shellchecks.log`
- `bash -n` cho hai script: exit 0.
- `shellcheck`: lệnh đầu báo `shellcheck: command not found` (mã 127). Đã tải ShellCheck 0.10.0 chính thức cho Linux x86_64 vào `/tmp/shellcheck-bin` và chạy lại cho cả hai script. Kết quả: exit 0, không có cảnh báo. Không cài vào hệ thống.
- `python3 -m unittest discover -s deployment/home-server/tests -v`: `Ran 11 tests ... OK`. Các test dùng thư mục tạm và lệnh `docker`/`curl`/`sleep` giả trong `PATH`, không gọi Docker thật (Docker daemon trên máy không chạy).

## 3. SKIP và BLOCKED

### 3.1 11 integration test Java bị SKIP trong `./mvnw verify`

Đây là các test có điều kiện, tự skip khi thiếu biến môi trường:

| Lớp test | Số test | Điều kiện để chạy |
|---|---:|---|
| `MigrationIntegrityTest` | 2 | `LMS_TEST_DB_URL` và role có quyền `CREATEDB` (tạo/xóa DB tạm `lms_flyway_check`) |
| `LeakInvestigationServiceIntegrationTest` | 3 | `LMS_TEST_DB_URL` và quyền `CREATEDB` (DB tạm `lms_leak_investigation_check`) |
| `LmsApplicationTests` | 1 | `LMS_IT=true` + DB cấu hình qua biến `DB_*` |
| `CanaryGroupQueryTest` | 3 | `LMS_IT=true` + DB cấu hình qua biến `DB_*` |
| `RegistrationAtomicityTest` | 1 | `LMS_IT=true` + DB cấu hình qua biến `DB_*` |
| `BookPreviewForensicsIntegrationTest` | 1 | `PREVIEW_TEST_JDBC_URL` (tạo schema tạm trong DB chỉ định) |

- **Phân loại: BLOCKED** (không phải FAIL, không phải PASS).
- **Bước tái hiện:** chạy `./mvnw -B clean verify` không đặt biến → 11 test trên bị skip. Muốn chạy phải đặt các biến trên trỏ tới DB test riêng.
- **Lý do chưa chạy:**
  1. PostgreSQL local trên `127.0.0.1:5432` có role `lms`, nhưng role này **không có quyền `CREATEDB`** (`rolcreatedb = f`). Các test migration/leak cần tạo DB tạm nên không thể chạy.
  2. DB `lms` local đã có 18 bảng (gồm `app_user`) — là DB dev hiện có của dự án. Đặt `LMS_IT=true` với DB này có thể chạy Flyway hoặc ghi dữ liệu vào DB dev. Tôi không chạy để tránh ảnh hưởng dữ liệu chưa xác nhận là dùng được.
  3. Không có database/schema test riêng (`page_tests`, `lms_test`) và không có Docker daemon để dựng PostgreSQL container như CI.
- **Phạm vi ảnh hưởng:** chưa xác nhận hành vi migration Flyway trên DB trống, schema khớp entity, query gom nhóm canary, tính nguyên tử đăng ký khi SMTP lỗi, lưu lịch sử điều tra rò rỉ và luồng preview forensics trên PostgreSQL thật. Các phần này chỉ được kiểm tra ở mức unit/mock trong lần chạy này.
- **Đề xuất bước tiếp theo:**
  1. Tạo role test có quyền `CREATEDB` (ví dụ `lms_test`) trên PostgreSQL local, hoặc dựng PostgreSQL 16 bằng Docker như `.github/workflows/ci-cd.yml`.
  2. Chạy lại với DB test tách biệt, ví dụ:
     ```bash
     cd backend/src/lms
     LMS_IT=true \
     LMS_TEST_DB_URL=jdbc:postgresql://127.0.0.1:5432/lms_test \
     PREVIEW_TEST_JDBC_URL=jdbc:postgresql://127.0.0.1:5432/lms_test \
     LMS_TEST_DB_USER=lms_test LMS_TEST_DB_PASSWORD=... \
     DB_HOST=127.0.0.1 DB_PORT=5432 DB_NAME=lms_test DB_USER=lms_test DB_PASSWORD=... \
     ./mvnw -B clean verify
     ```
     (Các test có `DROP/CREATE DATABASE` và `CREATE SCHEMA` tạm; chỉ trỏ vào DB test tách biệt.)

### 3.2 Test page matching cần DB

- **Tên test:** `test_index_pdf.py` (1 test, SKIP).
- **Thông báo:** `requires a disposable PostgreSQL schema`.
- **Bước tái hiện:** chạy pytest page matching không đặt `PREVIEW_INDEX_TEST_DB`.
- **Phân loại:** SKIP / BLOCKED bởi thiếu DB test.
- **Ảnh hưởng:** chưa xác nhận luồng lập chỉ mục PDF ghi vào PostgreSQL.
- **Đề xuất:** tạo DB test `page_tests` (role có quyền tạo schema) và chạy lại với `PREVIEW_INDEX_TEST_DB=true PGHOST=127.0.0.1 PGPORT=5432 PGDATABASE=page_tests PGUSER=... PGPASSWORD=...`.

### 3.3 Ghi chú môi trường (đã xử lý, không còn chặn)

- `shellcheck` chưa cài trên máy. Đã dùng bản nhị phân chính thức trong `/tmp` để chạy kiểm tra; kết quả PASS. Không thay đổi hệ thống.
- Docker daemon không chạy. Không có bước nào trong lần chạy này cần Docker thật; các test deployment dùng Docker giả.

## 4. Lỗi (FAIL)

Không có lỗi FAIL nào trong các kiểm tra đã chạy.

Cảnh báo không chặn (không phải FAIL):
- Frontend `main-web` và `admin-web`: cảnh báo kích thước chunk > 500 kB sau khi minify. Build vẫn thành công.
- Page matching pytest: 5 cảnh báo `DeprecationWarning` từ SWIG do thư viện gốc; test đều pass.

## 5. Danh sách tệp log

| Tệp | Nội dung |
|---|---|
| `backend-mvn-verify.log` | Toàn bộ log Maven verify backend |
| `frontend-main-web-build.log` | Log build main-web |
| `frontend-admin-web-build.log` | Log build admin-web |
| `ai-pip-install.log`, `ai-pytest.log` | Cài phụ thuộc và kết quả pytest AI |
| `page312-pip-torch.log`, `page312-pip-install.log` | Cài phụ thuộc page matching (Python 3.12) |
| `page-pytest.log` | Kết quả pytest page matching |
| `deploy-checks.log` | Kết quả bash -n, lần chạy shellcheck bị thiếu lệnh, unittest deployment |
| `deploy-shellchecks.log` | Kết quả bash -n và shellcheck với binary v0.10.0 |
| `REPORT.md` | Báo cáo này |

## 6. Lệnh đã tránh chạy

- Không chạy `TRUNCATE`, `DROP DATABASE`, `CREATE DATABASE`, `migrate`, hay bất kỳ lệnh ghi nào lên DB `lms` local hoặc DB Neon staging.
- Không chạy `npm ci` (tránh thay đổi `node_modules`/lockfile); chỉ chạy `npm run build`.
- Không chạy kiểm tra tải k6 hay kiểm thử E2E trình duyệt.
- Không sửa bất kỳ tệp kết quả test hoặc tệp mã nguồn nào.
