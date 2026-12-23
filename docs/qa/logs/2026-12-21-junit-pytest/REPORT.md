# Báo cáo rà soát lại JUnit và pytest — 21/12/2026

Ngày chạy: 21/12/2026 (giờ local). Môi trường: local, PostgreSQL 18 trên `127.0.0.1:5432`, role `lms_test`; không chạm DB dev `lms`, backend dev cổng 8080, staging/Neon hay production. Mã nguồn: HEAD `ac21141` (chưa commit gì thêm).

## 1. Kết quả

| Nhóm | Lệnh chính | Kết quả | Exit | Log |
|---|---|---|---:|---|
| JUnit (unit + web + integration có điều kiện) | `./mvnw -B clean verify` với `LMS_IT=true`, `LMS_TEST_DB_URL`/`PREVIEW_TEST_JDBC_URL` trỏ DB test mới `lms_junit_20261221` | 362 test, 0 failure, 0 error, **0 skipped**; coverage check đạt; BUILD SUCCESS | 0 | `backend-mvn-verify.log` |
| pytest page matching (kèm `test_index_pdf.py` cần PostgreSQL) | `python -m pytest -q -rs -o 'python_files=test_*.py'` với `PREVIEW_INDEX_TEST_DB=true`, DB `page_tests`, venv Python 3.12 + torch 2.7.1+cpu | **40 passed**, 0 skipped | 0 | `page-pytest.log`, `page-venv.log` |
| pytest AI leak predictor | `python -m pytest -q -rs` (venv Python 3.14, `requirements.txt` + pytest) | **122 passed**, 0 skipped | 0 | `ai-pytest.log`, `ai-venv.log` |

Tổng: 524 test (362 Java + 40 + 122 Python), 0 FAIL, 0 SKIP.

## 2. Phát hiện và phân loại

- **Không tìm thấy lỗi sản phẩm mới.** Tất cả test JUnit và pytest đều PASS. 5 lớp integration test trước đây bị skip khi không có biến DB (`LmsApplicationTests`, `MigrationIntegrityTest`, `RegistrationAtomicityTest`, `BookPreviewForensicsIntegrationTest`, `CanaryGroupQueryTest`) nay chạy thật trên DB test mới và PASS, không còn SKIP.
- **Lỗi môi trường (đã xử lý khi chạy):** lần chạy pytest page matching đầu tiên FAIL 1 test `PreprocessingTest.test_all_branches_keep_canonical_dimensions_and_exact_mask` vì venv mới thiếu `torch` (`ModuleNotFoundError: No module named 'torch'`). Đã cài `torch==2.7.1+cpu` vào venv tạm và chạy lại: 40 passed. Không phải lỗi sản phẩm.
- **Vấn đề vệ sinh bộ test (mức thấp, không sửa mã):** `backend/src/lms/page-matching/spread_v6_test.py` là script CLI nhưng có hàm `test_key()` nên nếu chạy `pytest` mặc định (không có `-o 'python_files=test_*.py'`) thì pytest thu thập nhầm `spread_v6_test.py::test_key` và FAIL do thiếu `APP_BOOK_PREVIEW_V6_TEST_KEY`. CI hiện dùng `-o 'python_files=test_*.py'` nên không bị ảnh hưởng; chỉ là điểm dễ gây nhầm khi chạy tay.
- **Ghi chú:** số test JUnit lần này là 362 (lần 19/12/2026 là 357 test, 11 skip) do lần này bật đầy đủ DB test và mã nguồn hiện tại; không có test nào bị sửa hay bỏ qua.

## 3. Dọn dẹp

- Đã xóa venv tạm `/tmp/lms-page-venv-20261221`, `/tmp/lms-ai-venv-20261221`.
- Đã xóa DB test tạm `lms_junit_20261221`; các DB test cũ (`lms_test`, `page_tests`, `lms_ui_d2287ef`, ...) giữ nguyên.
- Không commit, không push.
