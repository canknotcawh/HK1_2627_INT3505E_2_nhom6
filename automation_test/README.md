# Playwright cho hệ thống thư viện

| Nhóm | Luồng được kiểm tra |
| --- | --- |
| Cổng độc giả | Chặn khách, danh mục, tìm kiếm, chi tiết sách, đăng nhập, khôi phục phiên, mượn sách, lịch sử, hồ sơ, đăng xuất và mở các trang xác minh, quên mật khẩu, báo cáo. |
| Cổng quản trị | Chuyển hướng khách và độc giả, đăng nhập admin, nạp các màn hình quản lý và đăng xuất. |
| API tài khoản | Phân quyền, mật khẩu sai, làm mới và thu hồi phiên, cập nhật hồ sơ, khóa và mở khóa, cấp và thu hồi quyền quản trị. |
| API thư viện | Vòng đời sách và danh mục, mượn, gia hạn, từ chối hoặc xác nhận trả, báo mất, phục hồi và kiểm duyệt đánh giá. |
| API tài liệu và báo cáo | Tải PDF, bảo vệ bản gốc, tải trang đọc thử, tra và thu hồi canary, gửi báo cáo có ảnh, tra trạng thái và phản hồi. |

## Cấu hình

Dùng Node.js 22 trở lên và một cơ sở dữ liệu thử nghiệm riêng. Khởi động
backend và hai frontend theo hướng dẫn của dự án. Nếu đổi URL, cập nhật
cấu hình của cả hai frontend, CORS của backend và file `.env` của suite.

Sao chép `.env.example` thành `.env` và điền ba tài khoản đã xác minh email,
có thể đăng nhập bằng mật khẩu.

- `READER` có quyền `USER`, dùng cho mượn, đánh giá, hồ sơ và báo cáo.
- `ADMIN` có quyền `ADMIN` và tách biệt với hai tài khoản còn lại.
- `TARGET` có quyền `USER` lúc đầu, dùng để kiểm tra thay đổi vai trò và tranh bản sách cuối.

Suite ghi dữ liệu vào môi trường thử nghiệm. Sách mẫu được ngừng lưu hành
sau test. Lịch sử mượn và báo cáo có thể còn trong cơ sở dữ liệu. Dùng SMTP
thử nghiệm nếu backend gửi email phản hồi báo cáo. Để bật ca vòng đời tài khoản,
cấu hình `E2E_MAILPIT_URL=http://localhost:8025` và đặt
`EMAIL_VERIFICATION_RESEND_COOLDOWN=0s` trên backend thử nghiệm. Ca này tạo
tài khoản ngẫu nhiên, đọc OTP và liên kết đặt lại mật khẩu qua Mailpit.

## Lệnh cho lần chạy sau

```powershell
cd automation_test
npm install
npx playwright install chromium
npm test
```

- `npm run test:ui` chỉ chạy nhóm Chromium.
- `npm run test:main-web` chạy các test giao diện bạn đọc.
- `npm run test:admin-web` chạy các test giao diện quản trị, gồm các luồng liên cổng có thao tác chính ở cổng quản trị.
- `npm run test:api` chỉ chạy nhóm API.
- `npm run report` mở báo cáo HTML. Trace lỗi có thể chứa dữ liệu tài khoản.

## Đối chiếu với tab Testcases

Mã `TC-xx` trong tên bài kiểm thử lấy theo cột STT. Các bài API hỗ trợ xác
minh quy tắc backend. Chỉ dùng báo cáo Chromium để xác nhận các bước thao tác
qua giao diện.

| Mã testcase | Tệp Chromium | Phạm vi |
| --- | --- | --- |
| TC-01, TC-04, TC-05, TC-06, TC-10, TC-13 | `mail.ui.spec.ts` | Đăng ký, nhập OTP, gửi lại, đổi và đặt lại mật khẩu qua web và Mailpit. TC-05 mới kiểm tra mã sai. |
| TC-02, TC-03, TC-07, TC-08, TC-12, TC-18, TC-20, TC-29, TC-39 | `reader.ui.spec.ts` | Biểu mẫu tài khoản, hồ sơ, trạng thái tìm kiếm, hết bản và thiếu nguồn đọc thử. |
| TC-15, TC-16, TC-17, TC-28 | `journeys.ui.spec.ts` | Đăng xuất, chặn bạn đọc vào admin, tìm và mượn sách. |
| TC-19, TC-21, TC-22, TC-23, TC-25, TC-27, TC-63 | `catalog.ui.spec.ts` | Lọc thể loại, thao tác sách và thể loại, đối chiếu biến động chỉ số sau khi thêm sách và mượn. |
| TC-49, TC-50, TC-66 | `complaints.ui.spec.ts` | Gửi, tra cứu, chặn tệp sai loại và kiểm thử xuyên suốt khiếu nại → ảnh gốc → truy vết → xếp hạng AI → phản hồi. TC-66 dùng API khiếu nại thật và phản hồi truy vết/AI mô phỏng. |
| TC-53 đến TC-59, TC-65 | `leak.ui.spec.ts` | Mô phỏng QR khớp, nhánh V6, ảnh không khớp, tra mã CNR, đọc chữ watermark, xếp hạng có hoặc không có trang/giờ và xem lại kết quả đã lưu. |
| TC-60 | `catalog.ui.spec.ts` | Mô phỏng phản hồi HTTP 503 để kiểm tra thông báo lỗi của trang xếp hạng. |

TC-53 cũng có bài API dùng ảnh PNG do backend phát hành từ phiên đọc vừa
tạo. Bài API tích hợp `leak.api.spec.ts` cho TC-57 đến TC-59 dùng dịch vụ
phân tích thật khi có các biến `E2E_AI_*` trong `.env`. Fixture phải thuộc
môi trường thử nghiệm và có sự kiện xem đúng trang gần thời điểm chụp.
`E2E_AI_CAPTURED_AT` dùng ISO 8601 có múi giờ, ví dụ
`2026-12-06T10:15:00Z`. Ca tích hợp gọi phân tích hai lần và kiểm tra kết
quả lưu qua đường dẫn backend trả về.

TC-54 và TC-56 hiện kiểm tra giao diện với phản hồi mô phỏng. Chấm fingerprint
V6 trên ảnh chuẩn cần chỉ mục và bộ dữ liệu riêng. TC-09, TC-11, TC-35 và
TC-38 cũng cần tích hợp hoặc dữ liệu mẫu bổ sung. Bộ kiểm thử không tự điền
Status hay Actual result trong Google Sheets.
