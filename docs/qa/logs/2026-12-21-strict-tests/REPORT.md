# Báo cáo bổ sung bộ test nghiêm khắc JUnit và pytest — 21/12/2026

Ngày chạy: 21/12/2026 (giờ local). Môi trường: local, PostgreSQL 18 trên `127.0.0.1:5432` (DB test riêng `lms_strict_20261221`, đã xóa sau khi chạy), role `lms_test`; venv Python tạm đã xóa. Không chạm DB dev `lms`, backend dev cổng 8080, staging/Neon hay production. Mã nguồn: HEAD `ac21141` cộng thay đổi chưa commit.

## 1. Bộ test mới

| File | Số test | Nội dung chính |
|---|---:|---|
| `backend/src/lms/src/test/java/com/soa/gr6/lms/validation/PasswordPolicyStrictTest.java` | 3 | Biên độ dài theo code point (emoji), giới hạn 72 byte UTF-8 kể cả ký tự đa byte/emoji, rule null/rỗng |
| `backend/src/lms/src/test/java/com/soa/gr6/lms/security/jwt/JwtServiceStrictTest.java` | 11 (8 chạy, 3 skip lỗi đã biết) | Claim/expiry access token, refresh token trả user/expiry, token sửa chữ ký/sai khóa/hết hạn/sai `typ`, token thiếu `jti`/`sub`/`exp` |
| `backend/src/lms/src/test/java/com/soa/gr6/lms/security/jwt/JwtSecretValidatorStrictTest.java` | 2 | Null/ngắn hơn 32 byte (tính byte UTF-8, kể cả ký tự đa byte), biên đúng 32 byte ngoài profile dev |
| `backend/src/lms/src/test/java/com/soa/gr6/lms/service/support/RateLimiterStrictTest.java` | 4 | Limit không dương không tiêu slot, cửa sổ <1s/0/âm quy về 1s, biên đúng 60 giây, 24 luồng tranh chấp limit 5 |
| `backend/src/lms/src/test/java/com/soa/gr6/lms/config/StrictPageableHandlerMethodArgumentResolverStrictTest.java` | 6 (5 chạy, 1 skip lỗi đã biết) | Mặc định/rỗng, số có dấu, biên 0/1, tràn int/định dạng lạ, khoảng trắng, clamp size 2000 |
| `backend/src/lms/src/test/java/com/soa/gr6/lms/domain/DomainBoundaryStrictTest.java` | 13 | Biên Loan (null/dueAt, trả 2 lần, rejectReturnRequest đúng hạn, markOverdue, renew theo trạng thái, lost/recover), Book (metadata nguyên tử, ISBN/ngôn ngữ/năm/ggId, rating), BookReview (comment 10/1000, update lỗi/restore), User (cooldown 60s, link Google legacy) |
| `backend/src/ai-leak-predictor/tests/test_strict_contracts.py` | 32 | Parser watermark (dedup/chuẩn hóa/giới hạn/kích thước), Settings (band, override sai, URL DB), page evidence (biên thời gian, cửa sổ, 200 trang), risk (dedup 0, blur ±5s, cap mặc định), sessionizer (token endpoint, token chồng lấn, gap, conflict margin, lọc sách, bằng chứng), alias, API watermark/analyze |
| `backend/src/lms/page-matching/test_strict_matching.py` | 20 | Ngưỡng `Evidence.passes`/`select`/`corroborates_sparse_page`/`verify`, `distribution`, `PageCache` (đường dẫn tương đương, thay thế quá cỡ), buffer V6 cực trị, `preprocess` đầu vào sai/crop 1 pixel, `tokens` Unicode |

Tổng test mới: **91** (39 JUnit + 32 pytest AI + 20 pytest page matching; trong đó 4 test JUnit skip vì lỗi đã biết, chưa sửa). Đã rà soát và bỏ các test trùng với bộ test hiện có (108 → 91).

## 2. Lỗi sản phẩm phát hiện, giữ nguyên chưa sửa

Theo yêu cầu, không sửa mã sản phẩm cho các lỗi dưới đây; mã nguồn giữ như HEAD `ac21141` và các test tương ứng được đánh dấu `@Disabled` kèm lý do lỗi đã biết để suite không đỏ.

1. **`JwtService` (backend Java) chấp nhận token thiếu hạn và ném NPE thay vì 401 với token thiếu `sub`; `refreshTokenExpiry` nhận cả access token.**
   - Test ghi nhận lỗi (đã skip): `craftedRefreshTokenWithoutExpirationIsRejected` (token refresh ký đúng khóa nhưng không có `exp` vẫn qua `requireRefreshClaims`), `craftedRefreshTokenWithMissingSubjectIsRejectedAsUnauthorized` (`NullPointerException: Cannot invoke "String.length()" because "name" is null` tại `UUID.fromString`), `refreshTokenExpiryRejectsAccessToken` (`refreshTokenExpiry` trả hạn của access token).
   - Hướng sửa nếu sau này cần: `parse` từ chối token không có `exp`; `subjectAsUuid` từ chối `sub` null/rỗng; `refreshTokenExpiry` yêu cầu `typ=refresh`.
2. **`StrictPageableHandlerMethodArgumentResolver` (backend Java) nhận `page`/`size` có khoảng trắng rồi âm thầm rơi về mặc định.**
   - Test ghi nhận lỗi (đã skip): `rejectsWhitespacePaddedNumbersInsteadOfSilentlyFallingBackToDefaults` (`page="   +2 "`, `size=" 1 "` qua bước kiểm tra do resolver `trim` nhưng Spring Data không trim khi phân tích lại nên trả `page=0`, `size=20` thay vì `2/1` hoặc lỗi 400).
   - Hướng sửa nếu sau này cần: không trim khi phân tích để giá trị có khoảng trắng trả 400 `VALIDATION_FAILED`.

Các test đỏ khác trong lần chạy đầu là lỗi của chính test mới (fixture thiếu dữ liệu, kỳ vọng số điểm/bộ trường hợp sai) và đã được sửa; không phải lỗi sản phẩm. Hai file mã nguồn sản phẩm đã sửa tạm trong lần trước đã được hoàn tác về HEAD.

## 3. Kết quả chạy

| Nhóm | Lệnh | Kết quả | Exit | Log |
|---|---|---|---:|---|
| 6 lớp JUnit mới | `./mvnw -B test -Dtest=...StrictTest` | **39 test: 35 passed, 0 fail, 4 skipped** (lỗi đã biết) | 0 | `junit-strict.log` |
| pytest AI mới | `python -m pytest -q tests/test_strict_contracts.py` | **32 passed** | 0 | `ai-strict-pytest.log` |
| pytest page matching mới | `python -m pytest -q test_strict_matching.py` | **20 passed** | 0 | `page-strict-pytest.log` |
| Hồi quy JUnit toàn bộ | `./mvnw -B clean verify` với `LMS_IT=true`, DB test riêng | **401 test, 0 fail, 0 error, 4 skipped** (lỗi đã biết), BUILD SUCCESS | 0 | `backend-mvn-verify.log` |
| Hồi quy pytest AI toàn bộ | `python -m pytest -q` | **154 passed** | 0 | `ai-full-pytest.log` |
| Hồi quy pytest page matching toàn bộ | `python -m pytest -q -o 'python_files=test_*.py'` (có DB `page_tests`) | **60 passed** | 0 | `page-full-pytest.log` |

Tổng sau hồi quy: **615 test** (401 Java + 154 AI + 60 page), **611 PASS, 4 SKIP** (đều là lỗi sản phẩm đã biết, chưa sửa), 0 FAIL.

## 4. Dọn dẹp

- Đã xóa venv tạm `/tmp/lms-page-venv-20261221`, `/tmp/lms-ai-venv-20261221`.
- Đã xóa DB test tạm `lms_strict_20261221`; giữ các DB test cũ.
- Đã hoàn tác 2 file mã nguồn sản phẩm (`JwtService.java`, `StrictPageableHandlerMethodArgumentResolver.java`) về HEAD; không còn thay đổi mã nguồn sản phẩm.
- Không commit, không push.
