# API QUALITY SCORECARD — LMS

- **Cập nhật:** 2026-12-01, commit `8590be9` (+ sửa F-07, chưa commit)
- **Phạm vi:** 75 operation / 68 path / 18 controller trên backend thật + PostgreSQL.
- **Bằng chứng:** [API_TEST_RUN_LOG_2026-12-01.md](API_TEST_RUN_LOG_2026-12-01.md),
  [API_TRACEABILITY_MATRIX.md](API_TRACEABILITY_MATRIX.md).
- **Nguyên tắc:** điểm chỉ dựa trên bằng chứng đã chạy; phần chưa kiểm không được mặc định "đạt".

## 1. Điểm tổng hợp

| # | Trục | Trọng số | Điểm | Có trọng số | Kết luận |
|---|---|---:|---:|---:|---|
| 1 | Kiểm kê API | 10 | 10 | 10,0 | Đạt |
| 2 | Độ phủ kiểm thử chức năng | 20 | 17 | 17,0 | Đạt có điều kiện |
| 3 | Tuân thủ hợp đồng response | 15 | 14 | 14,0 | Đạt có điều kiện |
| 4 | Nhất quán dữ liệu | 15 | 13 | 13,0 | Đạt có điều kiện |
| 5 | Xác thực / phân quyền | 15 | 13 | 13,0 | Đạt có điều kiện |
| 6 | E2E | 10 | 9 | 9,0 | Đạt có điều kiện |
| 7 | Hiệu năng | 10 | 4 | 4,0 | **Không đạt** (thiếu đo tải) |
| 8 | Độ tin cậy | 5 | 4 | 4,0 | Đạt có điều kiện |
| | **Tổng** | **100** | | **84,0/100** | **READY WITH RISKS** (≥ 80) |

> 0 assertion fail trong 183 dòng. Điểm bị trừ nằm ở quy ước 422/`Location` còn lệch, trục hiệu
> năng chưa đo tải, và phần fault injection DB chưa làm (F-01, F-02, F-07 đã sửa).
> Các mốc 64/100 (09/11, 39 API, 338 test) và 42/100 (18/11, DB 10.000 sách) thuộc revision và
> môi trường khác — không dùng làm phép đo hồi quy.

## 2. Căn cứ từng trục

### 2.1 Kiểm kê API — 10/10

- 18 controller, **75 mapping source = 75 operation OpenAPI = 75 operation có request thật**;
  68 path; 0 operation lệch một chiều.
- Mọi operation được gọi qua HTTP trên Tomcat, qua `SecurityFilterChain` thật (không MockMvc).
- Ghi chú inventory: `UserController` viết đủ package cho `PatchMapping` nên script grep ngắn
  đếm thiếu 1 (74).

### 2.2 Độ phủ kiểm thử chức năng — 17/20

182 assertion đạt / 0 fail trên đủ 75 operation: happy path + nhánh lỗi cho từng nhóm (auth, OTP,
reset mật khẩu, mượn/trả/gia hạn, mất–thu hồi, đánh giá, PDF/canary, sự kiện bảo mật, quản trị
sách/thể loại/file/người dùng, thống kê). Maven suite 279 test đạt; `RegistrationAtomicityTest`
chạy riêng với `LMS_IT=true` trên PostgreSQL thật cũng đạt và đã được kiểm chứng ngược (bỏ
`@Transactional` thì test fail).

Trừ 3 điểm: Google login chỉ kiểm `idToken` rác; chưa kiểm hết hạn theo thời gian (READ 30m /
PREVIEW 15m / access 15m) và rate limit stream; chưa kiểm upload biên (> 50 MB, PDF hỏng) và
tranh chấp đồng thời.

### 2.3 Tuân thủ hợp đồng response — 14/15

Đã xác minh: envelope `ApiError` thống nhất cho lỗi nghiệp vụ và — sau khi sửa F-07 — cho cả lỗi
kiểu/thiếu tham số query (`fieldErrors` = `invalid value` / `is required`); sau F-02, token một
lần không hợp lệ ở **cả** reset mật khẩu và xác thực email trả cùng `400 EMAIL_VERIFICATION_INVALID`
(trước đây reset trả 401); 28 mã lỗi thuộc 400/401/403/404/409/410/415/422/429/503; `Page` Spring
trả trực tiếp 11 key; 204 cho `DELETE`, 202 cho `POST /security-events`, 201 cho tạo mới; header
bảo mật mặc định; header stream PDF đầy đủ.

Trừ 1 điểm: 422 dùng cho cả vi phạm domain và tự bảo vệ admin (khác quy ước 403/409); chưa kiểm
`Location` cho 201 và chưa đối chiếu tự động từng field với `docs/api/openapi.yaml`.

*(F-07 trước đây trừ 3 điểm ở trục này: lỗi chuyển đổi tham số query trả body mặc định của Spring.
Đã sửa + có test hồi quy + 4 assertion trên server thật, nên hoàn lại 3 điểm.)*

### 2.4 Nhất quán dữ liệu — 13/15

Đã xác minh sau luồng thật: `available + đang mượn = total` trên cả 3 sách (`4=3+1`, `1=1+0`,
`2=2+0`); 1 khoản mượn mở ↔ đúng 1 bản giảm; `rating_avg`/`rating_count` về 0 sau khi xoá đánh
giá; file archive không còn trong danh sách active; gộp thể loại dồn liên kết, xoá thể loại rỗng
thành công; Flyway + `ddl-auto: validate` chấp nhận schema tạo từ trống; `accesses`/`events` của
canary phản ánh đúng lượt đọc.

Trừ 2 điểm: chưa test đồng thời (oversell/lost update); chưa có snapshot trước/sau để chứng minh
bảo toàn dữ liệu ngoài phạm vi thao tác.

### 2.5 Xác thực / phân quyền — 13/15

Đã xác minh trên server thật: 401 khi thiếu/sai token; 403 khi USER gọi `/api/v1/admin/**`; 403
`ACCOUNT_DISABLED` cho access token của tài khoản vừa bị khoá; refresh xoay vòng, dùng lại token
cũ → 401; logout → refresh 401; OTP dùng lại → 400; reset token dùng lại → 401; không lộ khoản
mượn của người khác (404); sửa/xoá đánh giá người khác → 403; canary token thu hồi → 410; rate
limit 429; CORS chặn origin lạ.

Trừ 2 điểm: chưa kiểm rate limit cho `login`/`register`; chưa kiểm access token còn hiệu lực
trong 15 phút sau đổi mật khẩu (chỉ xác nhận refresh session bị thu hồi); Swagger/OpenAPI public
(F-06).

### 2.6 E2E — 9/10

Luồng đầy đủ đăng ký → xác thực → mượn → trả hai bước → đánh giá → cấp link đọc → stream → thu
hồi → quản trị, cùng nhánh mất/thu hồi sách và khoá/mở khoá tài khoản, đều kiểm payload và DB.
Trừ 1 điểm: chưa chạy UI/browser thật.

### 2.7 Hiệu năng — 4/10

Chỉ smoke 10 request tuần tự/endpoint trên DB 3 sách (p50 2,6–8,3 ms). Không tải đồng thời,
connection pool, query plan hay SLA ⇒ không thể kết luận đạt. Các vấn đề PB-01…PB-04 của lần đo
cũ chưa được tái kiểm trên revision này.

### 2.8 Độ tin cậy — 4/5

Điểm cộng: lỗi SMTP xử lý có kiểm soát (503 `EMAIL_VERIFICATION_DELIVERY_FAILED`, không treo) và
**đăng ký đã nguyên tử** — SMTP lỗi thì user + challenge rollback, đăng ký lại cùng email trả 200
(F-01, có test tích hợp + thí nghiệm tắt SMTP); rate limit bảo vệ endpoint cấp link; token thu hồi
có hiệu lực ngay.

Trừ 1 điểm: chưa fault injection DB, chưa kiểm timeout/Actuator health.

## 3. Việc cần làm để tăng điểm

| Hành động | Trục tăng | Ước tính |
|---|---|---|
| Ghi rõ `recover → RETURNED` (F-04); chuẩn hoá 422 và bổ sung `Location` cho 201 | Contract | +1 |
| Thêm rate limit cho login/register; quyết định TTL access token sau đổi mật khẩu | Auth | +2 |
| Test đồng thời mượn/trả + snapshot trước/sau cho catalog | DB | +1 |
| Load test theo SLA + `EXPLAIN ANALYZE` cho tìm kiếm/trang sâu | Performance | +4 |
| Fault injection DB/SMTP, timeout, Actuator health | Reliability | +1 |
| Kiểm thử UI/browser và Google token thật | Functional, E2E | +2 |

Ước tính chỉ để lập kế hoạch; phải chạy lại và đo lại trước khi tuyên bố đạt.
