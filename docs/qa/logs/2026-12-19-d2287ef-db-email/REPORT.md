# Báo cáo PostgreSQL test, migration/integration test và luồng email

- **Ngày chạy:** 19/12/2026 (UTC 07:07–07:15, giờ máy UTC+7 14:07–14:15)
- **Commit gốc:** `d2287ef0909f73ebef638858483922dd90729da4`
- **Mã nguồn test:** cây làm việc hiện tại, gồm thay đổi chưa commit của F-03 và F-A03 (chưa commit gì trong lần chạy này)
- **Thư mục bằng chứng:** `docs/qa/logs/2026-12-19-d2287ef-db-email/`
- **Nguyên tắc:** chỉ dùng database test riêng và Mailpit local. Không kết nối/ghi vào DB dev `lms`, không dùng staging/Neon hay production. Không sửa báo cáo hoặc bằng chứng cũ.

## 1. Môi trường và schema ban đầu

| Thành phần | Giá trị |
|---|---|
| PostgreSQL server | 18.7 (Ubuntu 18.7-0ubuntu0.26.04.1), local `127.0.0.1:5432` |
| `psql` client | 18.7 |
| Role test | `lms_test` (LOGIN, CREATEDB, không phải superuser) |
| SMTP giả | Mailpit v1.21.8, SMTP `127.0.0.1:1025`, API `127.0.0.1:8025` |
| Backend test | JAR `lms-0.0.1-SNAPSHOT.jar`, profile `dev`, cổng 8182 (SMTP Mailpit) và 8183 (SMTP chết `127.0.0.1:2525`), cấu hình `EMAIL_VERIFICATION_RESEND_COOLDOWN=2s` |

Thiết lập database test riêng (chi tiết trong `setup.log`):

```sql
-- Chạy bằng role lms_test trên database postgres
DROP DATABASE IF EXISTS lms_it_d2287ef;
CREATE DATABASE lms_it_d2287ef OWNER lms_test;
DROP DATABASE IF EXISTS lms_it_email_d2287ef;
CREATE DATABASE lms_it_email_d2287ef OWNER lms_test;
```

- **Schema ban đầu:** cả `lms_it_d2287ef` và `lms_it_email_d2287ef` đều có **0 bảng** trong schema `public`; `flyway_schema_history` = `NULL`.
- **Sau Flyway:** **32 bảng**; `flyway_schema_history` có version 4→32, tất cả `success = true`. Version 4 là baseline `B4__complete_schema_after_v4.sql`; V1–V3 không có dòng riêng (hành vi baseline đã ghi nhận trước đây). Phiên bản schema hiện tại: **32**.
- **Dữ liệu ban đầu:** 0 user, 0 challenge, 0 canary token (ghi trong `email-db-initial.log`).
- Các test tự tạo/xóa DB tạm `lms_flyway_check`, `lms_leak_investigation_check` và schema tạm `preview_test_*` bên trong các DB test này.

## 2. Migration và integration test (JUnit, PostgreSQL thật)

### 2.1 Lệnh chạy

```bash
cd backend/src/lms
LMS_IT=true \
LMS_TEST_DB_URL=jdbc:postgresql://127.0.0.1:5432/lms_it_d2287ef \
LMS_TEST_DB_USER=lms_test LMS_TEST_DB_PASSWORD=lms_test \
PREVIEW_TEST_JDBC_URL=jdbc:postgresql://127.0.0.1:5432/lms_it_d2287ef \
PREVIEW_TEST_JDBC_USER=lms_test PREVIEW_TEST_JDBC_PASSWORD=lms_test \
DB_HOST=127.0.0.1 DB_PORT=5432 DB_NAME=lms_it_d2287ef \
DB_USER=lms_test DB_PASSWORD=lms_test \
JWT_SECRET=ci-only-jwt-secret-at-least-thirty-two-bytes \
CANARY_IP_PEPPER=ci-only-pepper-0123456789abcdef0 \
AI_LEAK_INTERNAL_API_KEY=ci-only-internal-key \
./mvnw -B test -Dtest=MigrationIntegrityTest,LeakInvestigationServiceIntegrationTest,LmsApplicationTests,CanaryGroupQueryTest,RegistrationAtomicityTest,BookPreviewForensicsIntegrationTest
```

- **Log:** `backend-integration-tests.log`
- **Kết quả:** `Tests run: 11, Failures: 0, Errors: 0, Skipped: 0`; `BUILD SUCCESS`.

| Lớp test | Test | PASS | FAIL | ERROR | SKIP |
|---|---:|---:|---:|---:|---:|
| `MigrationIntegrityTest` | 2 | 2 | 0 | 0 | 0 |
| `LeakInvestigationServiceIntegrationTest` | 3 | 3 | 0 | 0 | 0 |
| `LmsApplicationTests` | 1 | 1 | 0 | 0 | 0 |
| `CanaryGroupQueryTest` | 3 | 3 | 0 | 0 | 0 |
| `RegistrationAtomicityTest` | 1 | 1 | 0 | 0 | 0 |
| `BookPreviewForensicsIntegrationTest` | 1 | 1 | 0 | 0 | 0 |
| **Tổng** | **11** | **11** | **0** | **0** | **0** |

### 2.2 Canary query trên dữ liệu seed

Lần chạy đầu, `lms_it_d2287ef` chưa có canary token nên một số nhánh test không có dữ liệu để so sánh. Đã seed vào đúng DB test: 2 sách, 6 user, 12 token, 12 nhóm (6 nhóm mỗi sách). Chạy lại riêng `CanaryGroupQueryTest` với `LMS_IT=true`, `DB_NAME=lms_it_d2287ef`:

- **Log:** `canary-seed.log`, `canary-query-seeded-test.log`
- **Kết quả:** `Tests run: 3, Failures: 0, Errors: 0, Skipped: 0`; `BUILD SUCCESS`.
- **Bất biến sau test:** vẫn 12 token, 12 nhóm; test chỉ đọc và `@Transactional` nên không để lại thay đổi dữ liệu.

### 2.3 Registration atomicity (JUnit, SMTP mock lỗi)

`RegistrationAtomicityTest` dùng `@MockitoBean JavaMailSender` ném `MailSendException`, gọi `AuthService.register`, kỳ vọng `EmailVerificationDeliveryException` và kiểm tra không còn user/challenge. Kết quả PASS. Log có dòng `ERROR ... Email verification delivery failed` — đây là lỗi được cố tình giả lập. Kiểm tra DB sau test: 0 user có email `atomic-%`.

## 3. Luồng email thật với Mailpit, lỗi dịch vụ, retry và giao dịch

### 3.1 Cách chạy

Hai backend dùng chung DB test `lms_it_email_d2287ef` (đã Flyway migrate):

```bash
# Backend 8182: SMTP Mailpit 127.0.0.1:1025
SPRING_PROFILES_ACTIVE=dev SERVER_PORT=8182 \
DB_HOST=127.0.0.1 DB_PORT=5432 DB_NAME=lms_it_email_d2287ef DB_USER=lms_test DB_PASSWORD=lms_test \
JWT_SECRET=ci-only-jwt-secret-at-least-thirty-two-bytes \
CANARY_IP_PEPPER=ci-only-pepper-0123456789abcdef0 AI_LEAK_INTERNAL_API_KEY=ci-only-internal-key \
MAIL_HOST=127.0.0.1 MAIL_PORT=1025 MAIL_FROM=no-reply@lms.local \
EMAIL_VERIFICATION_RESEND_COOLDOWN=2s CANARY_GEOIP_ENABLED=false \
java -jar backend/src/lms/target/lms-0.0.1-SNAPSHOT.jar

# Backend 8183: SMTP chết 127.0.0.1:2525 (không có dịch vụ lắng nghe)
SPRING_PROFILES_ACTIVE=dev SERVER_PORT=8183 \
... DB_NAME=lms_it_email_d2287ef ... \
MAIL_HOST=127.0.0.1 MAIL_PORT=2525 MAIL_FROM=no-reply@lms.local \
EMAIL_VERIFICATION_RESEND_COOLDOWN=2s CANARY_GEOIP_ENABLED=false \
java -jar backend/src/lms/target/lms-0.0.1-SNAPSHOT.jar
```

```bash
BASE_GOOD=http://127.0.0.1:8182 BASE_DOWN=http://127.0.0.1:8183 MAILPIT=http://127.0.0.1:8025 \
DB_HOST=127.0.0.1 DB_PORT=5432 DB_NAME=lms_it_email_d2287ef DB_USER=lms_test DB_PASSWORD=lms_test \
OUT=docs/qa/logs/2026-12-19-d2287ef-db-email/email-flow-evidence.jsonl \
python3 docs/qa/tools/email_flow_it.py
```

- **Log:** `email-flow-run.log` (tóm tắt), `email-flow-evidence.jsonl` (request/response + trạng thái DB + Mailpit từng bước), `backend-8182-mailpit.log`, `backend-8183-smtpdown.log`, `final-state.log`.
- **Script:** `docs/qa/tools/email_flow_it.py` (mới thêm; không sửa mã nguồn ứng dụng).
- **Kết quả:** 5 kịch bản, **128 kiểm tra PASS, 0 FAIL**, exit 0.

### 3.2 Kết quả từng kịch bản và bất biến

| Kịch bản | Bước chính | Kết quả HTTP | Bất biến dữ liệu đã xác minh |
|---|---|---|---|
| **A. Đăng ký → nhận mail → xác minh → đăng nhập** | `POST /auth/register`; đọc Mailpit; `POST /auth/email-verification/confirm` bằng token; replay token; `POST /auth/login` | 200; 200; 200; replay 400 `EMAIL_VERIFICATION_INVALID`; login 200 | 1 user `email_verified=false`, `ACTIVE`, có mật khẩu; 1 challenge, `otp_hash`/`token_hash` dài 64, `failed_attempts=0`, `consumed_at=null`, TTL ~10 phút; Mailpit có đúng 1 mail đúng địa chỉ, tiêu đề đúng; `SHA-256(OTP trong mail) = otp_hash`, `SHA-256(token) = token_hash`; sau confirm user `email_verified=true`, challenge `consumed_at` khác null, vẫn 1 challenge; replay không đổi `consumed_at`; login trả access/refresh token |
| **B. Resend trong cooldown và retry sau cooldown** | Register; resend ngay; chờ >2s; resend lại; confirm token cũ; confirm token mới | 200; 200 (không gửi thêm mail); 200 (gửi mail mới); token cũ 400; token mới 200 | Trong cooldown: Mailpit vẫn 1 mail, challenge giữ nguyên `otp_hash`, `token_hash`, `last_sent_at`, vẫn 1 dòng. Sau cooldown: 2 mail, vẫn 1 challenge, hash xoay mới, `last_sent_at` tăng, `failed_attempts=0`, `consumed_at=null`, hash khớp mail mới; token cũ bị từ chối và không đổi trạng thái user/challenge; token mới xác minh, `consumed_at` được set |
| **C. OTP sai và retry** | Register; confirm OTP sai 2 lần; confirm OTP đúng; replay OTP đúng | 400, 400; 200; replay 400 `EMAIL_VERIFICATION_INVALID` | Sau lỗi 1: `failed_attempts=1`, chưa consume, user chưa xác minh; sau lỗi 2: `failed_attempts=2` (ghi nhận bền vững), chưa consume; OTP đúng: user xác minh, challenge consume, vẫn giữ `failed_attempts=2`; replay không đổi `consumed_at` |
| **D. SMTP lỗi, rollback và retry** | Register qua backend SMTP chết; retry cùng email qua backend Mailpit; đặt `last_sent_at` quá cooldown; resend qua backend SMTP chết; retry resend qua backend Mailpit; confirm token mới | Register lỗi: 503 `EMAIL_VERIFICATION_DELIVERY_FAILED`; retry: 200; resend lỗi: 200 (thông điệp chung); retry resend: 200; confirm: 200 | Sau register lỗi: 0 user, 0 challenge, 0 mail (rollback trọn giao dịch). Sau retry: đúng 1 user chưa xác minh, 1 challenge, 1 mail, hash khớp mail. Resend lỗi: Mailpit không thêm mail; toàn bộ challenge (2 hash, `last_sent_at`, `expires_at`, `updated_at`, `failed_attempts`, `consumed_at`) và user giữ nguyên như trước khi gọi; log backend 8183 ghi `Email verification delivery failed` (2 lần). Retry resend: 2 mail, vẫn 1 challenge, hash xoay, `last_sent_at` tăng, hash khớp mail mới; confirm 200, user xác minh, challenge consume |
| **E. Đăng ký trùng khi đang chờ xác minh** | Register lần 1; register lại cùng email | 200; 409 `EMAIL_ALREADY_REGISTERED` | Vẫn 1 user, 1 challenge; challenge không đổi (cùng hash, thời gian); Mailpit không thêm mail (vẫn 1) |

**Bất biến toàn cục cuối (log `final-state.log`, `G-bat-bien-cuoi`):**

- Challenge mồ côi (`LEFT JOIN app_user`): 0
- Email trùng trong `app_user`: 0
- User chưa xác minh mà không có challenge: 0
- Challenge đã consume nhưng user chưa xác minh: 0
- User đã xác minh nhưng challenge chưa consume: 0
- `otp_hash`/`token_hash` khác độ dài 64: 0
- Tổng cuối: 5 user, 5 challenge (4 đã xác minh + consume, 1 user của kịch bản E còn chờ), Mailpit còn 1 mail của kịch bản E lúc chụp; sau đó đã xóa sạch Mailpit.

## 4. Tổng hợp test pass/fail/skip

| Nhóm | Pass | Fail | Skip/Blocked | Log |
|---|---:|---:|---:|---|
| Integration test Java (JUnit) | 11 | 0 | 0 | `backend-integration-tests.log` |
| Canary query trên dữ liệu seed (chạy lại) | 3 | 0 | 0 | `canary-query-seeded-test.log` |
| Luồng email live (5 kịch bản, kiểm tra assertion) | 128 | 0 | 0 | `email-flow-run.log`, `email-flow-evidence.jsonl` |

Không có test FAIL hay SKIP trong các hạng mục đã chạy.

## 5. Danh sách tệp bằng chứng

| Tệp | Nội dung |
|---|---|
| `setup.log` | Thời điểm, commit, `git status`, phiên bản PostgreSQL, role, tạo 2 DB test, schema ban đầu 0 bảng |
| `backend-integration-tests.log` | Toàn bộ log Maven cho 6 lớp integration test |
| `canary-seed.log` | SQL seed canary và bất biến trước/sau test |
| `canary-query-seeded-test.log` | Log chạy lại `CanaryGroupQueryTest` trên dữ liệu seed |
| `backend-package.log` | Log build JAR (`./mvnw -B -DskipTests package`, `BUILD SUCCESS`) |
| `email-db-initial.log` | Mailpit info, Flyway history 4→32, 32 bảng, 0 bản ghi ban đầu |
| `email-flow-run.log` | Tóm tắt từng bước 5 kịch bản và `TOTAL_CHECKS_PASS=128` |
| `email-flow-evidence.jsonl` | Bằng chứng JSONL: request/response, trạng thái DB, Mailpit |
| `backend-8182-mailpit.log` | Log backend SMTP Mailpit (không có dòng ERROR) |
| `backend-8183-smtpdown.log` | Log backend SMTP chết, có 2 dòng `Email verification delivery failed` |
| `final-state.log` | Flyway history, số bảng, trạng thái từng user/challenge, Mailpit cuối, lỗi SMTP |
| `REPORT.md` | Báo cáo này |

## 6. Dọn dẹp và phạm vi

- Đã dừng hai backend test (cổng 8182, 8183 đã đóng), xóa sạch message thử trong Mailpit (Mailpit về 0 message), xóa file PID tạm.
- Giữ lại 2 DB test `lms_it_d2287ef`, `lms_it_email_d2287ef` và role `lms_test` để có thể xem lại/chạy lại. Chúng chỉ chứa dữ liệu tổng hợp (`@lms.local`, `canary-it-*`). Nếu không cần: `DROP DATABASE lms_it_d2287ef; DROP DATABASE lms_it_email_d2287ef;` (không xóa role nếu còn dùng).
- Không chạm DB dev `lms`, backend dev cổng 8080, staging hay production. Không commit.
