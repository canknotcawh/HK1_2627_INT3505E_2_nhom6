# Báo cáo bổ sung test database nghiêm khắc — 21/12/2026

Ngày chạy: 21/12/2026 (giờ local). Môi trường: local, PostgreSQL trên `127.0.0.1:5432`, role `lms_test`. Không chạm DB dev `lms`, backend dev cổng 8080, staging/Neon hay production. Mã nguồn: HEAD `ac21141` cộng thay đổi chưa commit; không sửa mã nguồn sản phẩm. Không commit, không push.

## 1. Test database nghiêm khắc

File: `backend/src/lms/src/test/java/com/soa/gr6/lms/database/DatabaseConstraintStrictTest.java` — **17 test**, chạy trên database tạm `lms_db_strict_check` (Flyway migrate thật, tự xóa sau khi chạy; cần `LMS_TEST_DB_URL`, nếu không có thì skip):

- Migration/index/trigger: lịch sử Flyway đủ baseline 4 + V5–V32, không có migration lỗi, index quan trọng và trigger `page_matching_revision` tồn tại, cột cũ `preview_url`/`reader_url` đã bỏ.
- Ràng buộc tài khoản: mặc định role/status/email_verified, email unique không phân biệt hoa thường, `keycloak_subject` unique, CHECK role/status.
- Sách/mượn: CHECK status sách và loan, FK sách/người dùng chặn tham chiếu mồ côi.
- Đánh giá sách: unique `(book_id, user_id)`, CHECK rating 1–5 và status, chặn xóa user còn đánh giá, xóa sách cascade đánh giá.
- File sách: partial unique index ACTIVE theo `(book_id, kind)`, cho phép ARCHIVED, CHECK size > 0/kind/status, storage_key unique, xóa sách cascade file.
- Xác minh email/đặt lại mật khẩu/refresh session: CHECK độ dài hash 64 và `failed_attempts >= 0`, unique user/token hash, xóa user cascade.
- Canary token/access: CHECK purpose và `expires_at > issued_at`, unique token_hash, `file_id` NULL hợp lệ, xóa loan thì `loan_id` NULL, xóa user cascade token, outcome access CHECK, xóa token thì access `token_id` NULL.
- Security event log: CHECK event_type/severity, xóa user giữ bản ghi audit với `user_id` NULL.
- Preview session/canonical/distribution/event: CHECK page_count/width/height/master_version hex thường, unique token_hash, unique canonical/distribution, event reason unique cho SUSPICIOUS, cascade khi xóa session/canonical/sách.
- Page matching: kiểm tra block_size/trang dương, trigger chỉ tăng revision **một lần cho mỗi câu lệnh** INSERT/UPDATE/DELETE/TRUNCATE (kể cả câu lệnh nhiều dòng), câu lệnh lỗi không tăng revision, `preview_source_match` cascade khi xóa trang, derived table `preview_v6_*` cascade khi xóa canonical.
- Điều tra rò rỉ/khiếu nại: CHECK candidate/suspect không âm, giữ bản ghi với tham chiếu NULL khi xóa admin/sách/token/user/book; khiếu nại unique code, CHECK reason/status, giữ ảnh và set NULL tham chiếu khi xóa người dùng/sách.

Rà soát lại bộ test, đã bỏ 4 test ít giá trị/trùng lặp và các kiểm tra trùng:

- Bỏ test `bookFileCreatorIsSetNullWhenUserDeleted` và `canaryReadingEventRejectsUnknownTokenAndCascadesWithToken` (chỉ lặp kiểu FK SET NULL/cascade đã kiểm tra ở bảng khác).
- Bỏ test rollback transaction chung và test chèn trùng email đồng thời chung (kiểm tra cơ chế chuẩn của DB, không riêng nghiệp vụ; thay bằng test mượn bản cuối đồng thời qua service).
- Bỏ kiểm tra trùng ACTIVE của file sách sau khi đổi trạng thái và bỏ kiểm tra `preview_legacy_master.page_count` ít giá trị.

## 2. Test mượn bản cuối đồng thời qua LoanServiceImpl

File: `backend/src/lms/src/test/java/com/soa/gr6/lms/service/imple/LoanServiceConcurrencyStrictTest.java` — **1 test**, `@SpringBootTest`, bật khi `LMS_IT=true`:

- Tạo 1 sách có 1 bản khả dụng và 2 người dùng riêng.
- Hai luồng cùng chờ một rào rồi gọi `LoanService.borrowBook` (bean `LoanServiceImpl`) đồng thời để mượn bản cuối.
- Kiểm tra: đúng 1 lượt thành công; lượt còn lại nhận `BookUnavailableException` mã `NO_COPIES_AVAILABLE`; sách còn `total_copies=1`, `available_copies=0`; chỉ có 1 loan cho sách và loan thuộc người thắng; người thua không có loan.
- Dữ liệu test được tạo riêng và xóa trong `finally`.

## 3. Kết quả chạy

| Nhóm | Lệnh | Kết quả | Exit | Log |
|---|---|---|---:|---|
| Test DB + mượn đồng thời | `./mvnw -B test -Dtest='DatabaseConstraintStrictTest,LoanServiceConcurrencyStrictTest'` với DB test riêng | **18 passed** (17 DB + 1 mượn), 0 fail/error/skip | 0 | `db-strict.log` |
| Hồi quy JUnit toàn bộ | `./mvnw -B clean verify` với `LMS_IT=true`, DB test riêng `lms_strict_20261221` | **419 test, 415 PASS, 4 SKIP, 0 FAIL**, BUILD SUCCESS | 0 | `backend-mvn-verify.log` |

4 SKIP trong hồi quy JUnit là 4 test `@Disabled` ghi nhận 2 lỗi sản phẩm đã biết, chưa sửa (JWT và phân trang). Không có lỗi sản phẩm mới từ bộ test này; test mượn đồng thời đạt trên mã nguồn hiện tại, không cần sửa mã nguồn.

## 4. Dọn dẹp

- Đã xóa database tạm `lms_db_strict_check` và DB test `lms_strict_20261221`; giữ các DB test cũ.
- Không tạo/sửa mã nguồn sản phẩm; không commit, không push.
