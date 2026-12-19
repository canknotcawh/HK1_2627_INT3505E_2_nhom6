# Tài liệu ôn bảo vệ: đăng nhập, đăng ký, theo dõi hành động và QA

Tài liệu này bám theo mã nguồn và hồ sơ kiểm thử đang có trong repository. Khi thuyết trình, hãy phân biệt rõ **đã triển khai**, **đã kiểm chứng** và **còn giới hạn**; không khẳng định một tính năng an toàn tuyệt đối nếu chưa có bằng chứng tương ứng.

## 1. Tóm tắt phần việc

Hệ thống LMS có luồng đăng ký tài khoản bằng email/mật khẩu, xác thực email, đăng nhập, refresh/logout, đăng nhập Google và đặt lại mật khẩu. Backend dùng Spring Boot, Spring Security, PostgreSQL và Flyway. Frontend React/TypeScript gọi API xác thực. Một phần theo dõi hành động bảo mật ghi nhận các dấu hiệu như phát hiện DevTools, chặn phím tắt, mất focus khi xem trước, thử in/chụp màn hình; với tài liệu có canary token, sự kiện đáng ngờ có thể được gắn vào dòng thời gian đọc. Hệ thống có bộ kiểm thử API, kiểm thử tự động và báo cáo chất lượng.

## 2. Luồng đăng ký và đăng nhập

### Đăng ký bằng email

1. Frontend gửi `email`, `password`, `fullName` tới `POST /api/v1/public/auth/register`.
2. Backend chuẩn hóa email về chữ thường, kiểm tra email trùng và mã hóa mật khẩu trước khi lưu.
3. Backend tạo challenge xác thực email và gửi hướng dẫn xác thực.
4. Người dùng xác thực email rồi mới đăng nhập được.

**Điểm cần giải thích:** đăng ký, tạo challenge và gửi email được đặt trong transaction. Nếu SMTP lỗi, giao dịch rollback để không để lại tài khoản chưa xác thực bị kẹt; có thể đăng ký lại bằng email đó. Cơ chế này đã được ghi nhận trong báo cáo QA và có kiểm thử tích hợp riêng.

### Đăng nhập bằng mật khẩu

Backend kiểm tra email/mật khẩu, trạng thái tài khoản và trạng thái xác thực email. Sai thông tin trả 401; tài khoản bị khóa hoặc chưa xác thực bị từ chối theo mã lỗi phù hợp. Khi thành công, backend cấp access token và refresh token.

- Access token: TTL cấu hình 15 phút.
- Refresh token: TTL cấu hình 7 ngày; refresh sẽ xoay vòng token cũ. Dùng lại refresh token cũ sau khi xoay vòng bị từ chối.
- Logout thu hồi refresh session; token refresh đó không dùng lại được.

### Đăng nhập Google

Backend xác minh Google ID token, lấy subject và email đã xác minh để tìm hoặc liên kết tài khoản. Không tin dữ liệu tên/email do trình duyệt tự khai nếu chưa được xác minh từ token. QA hiện có kiểm tra token giả bị từ chối; chưa có bằng chứng kiểm thử đăng nhập Google thật end-to-end.

### Đặt lại mật khẩu

Người dùng yêu cầu hướng dẫn qua email, sau đó gửi token hợp lệ cùng mật khẩu mới. Token dùng một lần; dùng lại hoặc token sai/hết hạn phải bị từ chối. Cần nói rõ đây là luồng riêng với đăng nhập thông thường.

## 3. Kiến thức bảo mật nên nắm

- **Xác thực (authentication):** xác định người dùng là ai, ví dụ kiểm tra mật khẩu hoặc xác minh Google ID token.
- **Phân quyền (authorization):** xác định người đó được làm gì, ví dụ USER không được gọi API quản trị.
- **Hash mật khẩu:** lưu dạng hash một chiều qua `PasswordEncoder`, không lưu mật khẩu gốc. Khi đăng nhập, so sánh mật khẩu nhập với hash.
- **JWT/access token:** credential ngắn hạn gửi theo `Authorization: Bearer ...`; cần kiểm tra chữ ký, hạn dùng và trạng thái tài khoản.
- **Refresh token rotation:** mỗi lần refresh cấp cặp token mới và vô hiệu hóa refresh token cũ, giúp giảm tác hại khi token bị lộ.
- **Email verification:** chứng minh quyền kiểm soát hộp thư trước khi kích hoạt đăng nhập mật khẩu.
- **Validation:** DTO giới hạn email, độ dài và độ mạnh mật khẩu ở server; kiểm tra phía giao diện chỉ hỗ trợ trải nghiệm, không thay thế kiểm tra backend.
- **Transaction:** gom nhiều thao tác dữ liệu thành một đơn vị; lỗi gửi email trong luồng đăng ký làm rollback dữ liệu liên quan.
- **Rate limiting:** giới hạn tần suất để giảm dò mật khẩu và lạm dụng. Hồ sơ QA ghi nhận chưa kiểm tra rate limit cho login/register; không nên tuyên bố các endpoint này đã được bảo vệ đầy đủ nếu chưa xác minh cấu hình mới.

### Lưu ý quan trọng về token phía trình duyệt

Frontend hiện lưu access token và refresh token trong `localStorage`. Cách này tiện cho SPA nhưng JavaScript trên cùng origin có thể đọc token; nếu xảy ra XSS, token có nguy cơ bị lấy cắp. Hướng cải thiện thường được cân nhắc là refresh token trong cookie `HttpOnly`, `Secure`, `SameSite` phù hợp và giảm bề mặt XSS. Khi bảo vệ, hãy trình bày đây là đánh đổi/việc cần đánh giá, không nói localStorage chống được XSS.

## 4. Công nghệ theo dõi hành động người dùng

Trong phạm vi mã nguồn hiện tại, nên gọi đây là **ghi nhận sự kiện bảo mật và hành vi liên quan đến bảo vệ nội dung**, không phải ghi lại mọi thao tác người dùng.

Các loại sự kiện khai báo gồm: `DEVTOOLS_DETECTED`, `WATERMARK_TAMPERED`, `SHORTCUT_BLOCKED`, `CONTEXT_MENU_BLOCKED`, `PREVIEW_FOCUS_LOST`, `PRINT_ATTEMPT`, `SCREENSHOT_ATTEMPT`.

API `POST /api/v1/security-events` nhận loại/mức độ sự kiện, URL trang, mã/tên sách, chi tiết; backend gắn người dùng hiện tại, IP và User-Agent rồi lưu `security_event_log`. Sự kiện HIGH/CRITICAL được ghi cảnh báo vào log ứng dụng. Nếu có canary token còn hiệu lực của người dùng cho cuốn sách đó, sự kiện có thể tạo thêm dòng `SUSPICIOUS` trong lịch sử canary. Quản trị viên có API lọc và xem sự kiện.

**Giới hạn cần nói trung thực:** phần lớn tín hiệu như chặn phím tắt, phát hiện DevTools hay thử chụp màn hình phụ thuộc trình duyệt/client và có thể bị né hoặc báo nhầm. Đây là tín hiệu hỗ trợ phát hiện/răn đe, không chứng minh chắc chắn người dùng đã vi phạm. Cần cân nhắc quyền riêng tư, mục đích thu thập, thời gian lưu, quyền truy cập log và thông báo phù hợp.

## 5. Kiểm thử và quản lý chất lượng

Hồ sơ QA trong repository ghi lần kiểm thử ngày 01/12/2026: 75 operation API được gọi trên server thật và PostgreSQL, 181 PASS, 0 FAIL, 2 INFO; Maven suite 279 test, 0 failure, 0 error, 7 skip. Điểm scorecard là 84/100, kết luận **READY WITH RISKS**. Đây là kết quả của revision/môi trường nêu trong báo cáo, không phải cam kết chất lượng cho mọi phiên bản mới.

Các loại kiểm thử có thể giải thích:

- Unit test: kiểm tra hàm/logic riêng lẻ.
- Integration test: kiểm tra tương tác giữa service, DB, email hoặc thành phần khác; ví dụ đăng ký rollback khi SMTP lỗi.
- API/system test: gửi request HTTP thật qua ứng dụng và kiểm status/body/side effect.
- E2E: kiểm tra chuỗi nghiệp vụ từ đăng ký, xác thực, đăng nhập đến các thao tác chính.
- Regression test: chạy lại ca đã từng lỗi sau khi sửa để bảo đảm lỗi không tái xuất hiện.
- Performance/load test: kiểm tra tải đồng thời, độ trễ và tài nguyên. Smoke tuần tự ít request không thay thế load test.

### Các giới hạn đã được QA nêu

- Chưa kiểm thử đăng nhập Google thành công bằng token thật.
- Chưa đo tải đồng thời/SLA; hiệu năng chỉ có smoke tuần tự, vì vậy không kết luận hệ thống chịu tải production.
- Chưa kiểm tra đầy đủ rate limit của login/register.
- Chưa kiểm thử toàn bộ TTL theo thời gian, một số tình huống tranh chấp đồng thời, fault injection DB/timeout và UI/browser thật trong lần báo cáo.
- Swagger/OpenAPI được ghi nhận còn public trong cấu hình QA; cần xác nhận cấu hình production.

## 6. Câu hỏi hội đồng có thể hỏi

**Hỏi: Vì sao phải xác thực email?**  
Để chứng minh người đăng ký kiểm soát địa chỉ email, giảm tài khoản giả và hỗ trợ khôi phục mật khẩu. Tài khoản chưa xác thực không được đăng nhập bằng mật khẩu.

**Hỏi: Nếu gửi email lỗi sau khi đã tạo user thì sao?**  
Luồng đăng ký đang gom tạo user, challenge và gửi email trong transaction. Lỗi giao email làm rollback để không giữ tài khoản dở dang; QA có kiểm chứng trường hợp SMTP tắt.

**Hỏi: JWT có làm hệ thống an toàn tuyệt đối không?**  
Không. JWT là cách mang thông tin xác thực; vẫn phải bảo vệ khóa ký, kiểm tra hạn/chữ ký, dùng HTTPS, thu hồi/rotation refresh token và hạn chế rò rỉ phía client.

**Hỏi: Theo dõi hành động có bắt được chụp màn hình chắc chắn không?**  
Không. Trình duyệt hạn chế khả năng phát hiện đáng tin cậy hành động hệ điều hành như chụp màn hình. Hệ thống ghi nhận các tín hiệu client có thể quan sát và kết hợp canary/audit để hỗ trợ điều tra, không coi đó là bằng chứng tuyệt đối.

**Hỏi: Kết quả 84/100 có nghĩa là sẵn sàng production không?**  
Không thể kết luận như vậy. Báo cáo gọi là READY WITH RISKS; thiếu load test/SLA, một số kiểm thử xác thực và kiểm tra vận hành. Cần khắc phục/đo lại theo tiêu chí triển khai thực tế.

**Hỏi: Vì sao có cả 401 và 403?**  
401 thường là chưa xác thực hoặc credential không hợp lệ; 403 là đã nhận diện nhưng không đủ quyền hoặc trạng thái tài khoản không cho phép. Quy ước cụ thể cần nhất quán theo API contract.

## 7. Sơ đồ ghi nhớ

```text
Đăng ký → kiểm tra dữ liệu → hash mật khẩu → lưu user + challenge
                                      ↘ gửi email (cùng transaction)
Xác thực email → đăng nhập → access token + refresh token
                                  ↓ refresh xoay vòng / logout thu hồi
Client phát hiện tín hiệu → POST security event → lưu log → admin tra cứu
                                         ↘ canary đang hiệu lực: thêm SUSPICIOUS
```

## 8. Nguồn đối chiếu trong repository

- `backend/src/lms/src/main/java/com/soa/gr6/lms/service/identity/AuthService.java`
- `backend/src/lms/src/main/java/com/soa/gr6/lms/controller/identity/AuthController.java`
- `backend/src/lms/src/main/java/com/soa/gr6/lms/service/SecurityEventService.java`
- `backend/src/lms/src/main/java/com/soa/gr6/lms/domain/enums/SecurityEventType.java`
- `backend/src/lms/src/main/resources/application.yaml`
- `frontend/main-web/src/lib/auth-tokens.ts`
- `docs/qa/API_QUALITY_SCORECARD.md`
- `docs/qa/FINAL_QA_REPORT.md`
- `docs/qa/API_TRACEABILITY_MATRIX.md`
