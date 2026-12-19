# Báo cáo bổ sung — chạy lại integration test có điều kiện

- **Ngày chạy:** 19/12/2026
- **Commit:** `d2287ef0909f73ebef638858483922dd90729da4`
- **Môi trường:** Local — PostgreSQL 18 local trên `127.0.0.1:5432`, role và database test riêng.
- **Quan hệ với báo cáo cũ:** Báo cáo `REPORT.md` và các log lần chạy trước được giữ nguyên, không sửa. Tệp này chỉ bổ sung kết quả chạy lại sau khi có DB test.

## 1. Chuẩn bị môi trường test tách biệt

Đã tạo bằng quyền quản trị PostgreSQL local (đã được người dùng phê duyệt):

```sql
CREATE ROLE lms_test LOGIN CREATEDB PASSWORD 'lms_test';
CREATE DATABASE lms_test OWNER lms_test;
CREATE DATABASE page_tests OWNER lms_test;
```

- Không dùng database dev `lms` và không dùng Neon staging.
- Các test tự tạo và xóa DB/schema tạm trong `lms_test`/`page_tests` (ví dụ `lms_flyway_check`, `lms_leak_investigation_check`, schema `preview_index_test_*`, `preview_test_*`).
- Docker daemon trên máy không chạy nên dùng PostgreSQL local thay cho Docker Compose.

## 2. Kết quả integration test Java

- **Log:** `backend-integration-tests.log`
- **Lệnh:**
  ```bash
  cd backend/src/lms
  LMS_IT=true \
  LMS_TEST_DB_URL=jdbc:postgresql://127.0.0.1:5432/lms_test \
  LMS_TEST_DB_USER=lms_test LMS_TEST_DB_PASSWORD=lms_test \
  PREVIEW_TEST_JDBC_URL=jdbc:postgresql://127.0.0.1:5432/lms_test \
  PREVIEW_TEST_JDBC_USER=lms_test PREVIEW_TEST_JDBC_PASSWORD=lms_test \
  DB_HOST=127.0.0.1 DB_PORT=5432 DB_NAME=lms_test \
  DB_USER=lms_test DB_PASSWORD=lms_test \
  JWT_SECRET=ci-only-jwt-secret-at-least-thirty-two-bytes \
  CANARY_IP_PEPPER=ci-only-pepper-0123456789abcdef0 \
  AI_LEAK_INTERNAL_API_KEY=ci-only-internal-key \
  ./mvnw -B test -Dtest=MigrationIntegrityTest,LeakInvestigationServiceIntegrationTest,LmsApplicationTests,CanaryGroupQueryTest,RegistrationAtomicityTest,BookPreviewForensicsIntegrationTest
  ```
- **Kết quả:** `Tests run: 11, Failures: 0, Errors: 0, Skipped: 0`; `BUILD SUCCESS`.

| Lớp test | Số test | Kết quả |
|---|---:|---|
| `MigrationIntegrityTest` | 2 | PASS |
| `LeakInvestigationServiceIntegrationTest` | 3 | PASS |
| `LmsApplicationTests` | 1 | PASS |
| `CanaryGroupQueryTest` | 3 | PASS |
| `RegistrationAtomicityTest` | 1 | PASS |
| `BookPreviewForensicsIntegrationTest` | 1 | PASS |

Ghi chú: log có dòng `ERROR ... EmailVerificationService : Email verification delivery failed`. Đây là thông báo mong đợi do `RegistrationAtomicityTest` cố tình giả lập SMTP lỗi. Test vẫn PASS.

## 3. Kết quả `test_index_pdf.py` (page matching)

- **Log:** `page-index-pip-install.log`, `page-index-pytest.log`
- **Venv:** Python 3.12 tại `/tmp/lms-page-test-venv`, cài `numpy==1.26.4`, `opencv-contrib-python==4.10.0.84`, `psycopg[binary]==3.2.10`, `PyMuPDF==1.26.5`, `pytest`.
- **Lệnh:**
  ```bash
  cd backend/src/lms/page-matching
  PREVIEW_INDEX_TEST_DB=true PGHOST=127.0.0.1 PGPORT=5432 \
  PGDATABASE=page_tests PGUSER=lms_test PGPASSWORD=lms_test \
  python -m pytest -q -rs test_index_pdf.py
  ```
- **Kết quả:** `1 passed, 5 warnings in 0.35s`. Cảnh báo là `DeprecationWarning` từ SWIG/OpenCV, không phải lỗi.

## 4. Cập nhật phân loại tổng hợp

| Nhóm kiểm tra | Trước | Sau khi chạy lại |
|---|---|---|
| Backend Java unit/web/verify | PASS (357 test, 11 skip) | Giữ nguyên PASS (không chạy lại, không sửa kết quả cũ) |
| 6 lớp integration test Java có điều kiện (11 test) | BLOCKED | **PASS** (11/11) |
| Frontend `main-web`, `admin-web` | PASS | Giữ nguyên |
| Python AI | PASS (122 test) | Giữ nguyên |
| Page matching pytest (39 pass, 1 skip) | PASS, 1 SKIP | Giữ nguyên kết quả cũ |
| `test_index_pdf.py` (1 test) | SKIP / BLOCKED | **PASS** (1/1) |
| Deployment checks | PASS | Giữ nguyên |

Tổng cập nhật: **không còn SKIP/BLOCKED** trong các hạng mục đã chạy. Không có FAIL.

## 5. Dọn dẹp

- Đã xóa venv tạm `/tmp/lms-page-test-venv`.
- Role `lms_test` và database `lms_test`, `page_tests` vẫn giữ trên PostgreSQL local để có thể chạy lại. Nếu không cần nữa, xóa bằng quyền quản trị:
  ```sql
  DROP DATABASE lms_test;
  DROP DATABASE page_tests;
  DROP ROLE lms_test;
  ```
- Không sửa tệp mã nguồn hay kết quả test cũ.
