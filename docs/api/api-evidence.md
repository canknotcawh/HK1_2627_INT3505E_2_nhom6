# Minh chứng gọi API

Thu lúc 2026-12-06T16:06:53Z từ backend chạy với database tạm. File này được sinh tự động bởi `.tools/enrich_openapi.py`, không sửa tay.

- Số API: **103**; có ca thành công đã gọi thật: **66**.
- Số ca (HTTP status + mã lỗi): **638**; đã gọi thật: **482**; chưa tái hiện được: **156**.
- Token và mật khẩu đã được che; danh sách rút còn 2 phần tử. Phản hồi đầy đủ nằm trong `examples.json` và Swagger UI.

## Xác thực công khai

### POST `/api/v1/public/auth/register`

Đăng ký tài khoản bằng email (gửi OTP xác thực)

| HTTP | Mã lỗi | Tình huống | Request đã gọi | Xác thực | Phản hồi (rút gọn) |
|---|---|---|---|---|---|
| 200 | — | Đăng ký tài khoản mới | `POST /api/v1/public/auth/register` | không gửi token | `{"message": "Registration received. Check your email to verify the account."}` |
| 400 | VALIDATION_FAILED | Thiếu trường bắt buộc | `POST /api/v1/public/auth/register` | không gửi token | `{"status": 400, "code": "VALIDATION_FAILED", "message": "invalid request data", "timestamp": "2026-12-06T16:06:47.932403700Z", "fieldErrors": {"fullNa…` |
| 401 | UNAUTHORIZED | Gửi kèm Bearer token không hợp lệ | `POST /api/v1/public/auth/register` | token không hợp lệ | `{"status": 401, "code": "UNAUTHORIZED", "message": "not authenticated or invalid token", "timestamp": "2026-12-06T16:06:47.916104800Z"}` |
| 409 | EMAIL_ALREADY_REGISTERED | Email đã đăng ký | `POST /api/v1/public/auth/register` | không gửi token | `{"status": 409, "code": "EMAIL_ALREADY_REGISTERED", "message": "email is already registered", "timestamp": "2026-12-06T16:06:37.016619500Z"}` |
| 503 | EMAIL_VERIFICATION_DELIVERY_FAILED | Mail server không hoạt động | `POST /api/v1/public/auth/register` | không gửi token | `{"status": 503, "code": "EMAIL_VERIFICATION_DELIVERY_FAILED", "message": "verification email could not be delivered; request a new email and try again…` |

### POST `/api/v1/public/auth/login`

Đăng nhập bằng email và mật khẩu

| HTTP | Mã lỗi | Tình huống | Request đã gọi | Xác thực | Phản hồi (rút gọn) |
|---|---|---|---|---|---|
| 200 | — | Đăng nhập đúng email và mật khẩu | `POST /api/v1/public/auth/login` | không gửi token | `{"accessToken": "<access-token>", "refreshToken": "<refresh-token>", "user": {"id": "f6293a1b-86b2-4019-bfe0-77a988a2afcd", "fullName": "Người dùng ad…` |
| 400 | VALIDATION_FAILED | Thiếu trường bắt buộc | `POST /api/v1/public/auth/login` | không gửi token | `{"status": 400, "code": "VALIDATION_FAILED", "message": "invalid request data", "timestamp": "2026-12-06T16:06:47.963595600Z", "fieldErrors": {"passwo…` |
| 401 | UNAUTHORIZED | Sai mật khẩu | `POST /api/v1/public/auth/login` | không gửi token | `{"status": 401, "code": "UNAUTHORIZED", "message": "not authenticated or invalid token", "timestamp": "2026-12-06T16:06:39.088926900Z"}` |
| 403 | ACCOUNT_DISABLED | Tài khoản bị khóa | `POST /api/v1/public/auth/login` | không gửi token | `{"status": 403, "code": "ACCOUNT_DISABLED", "message": "account is disabled", "timestamp": "2026-12-06T16:06:47.778919400Z"}` |
| 403 | EMAIL_NOT_VERIFIED | Email chưa xác thực | `POST /api/v1/public/auth/login` | không gửi token | `{"status": 403, "code": "EMAIL_NOT_VERIFIED", "message": "verify your email before signing in", "timestamp": "2026-12-06T16:06:37.717352700Z"}` |
| 409 | GOOGLE_ACCOUNT_ONLY | Tài khoản chỉ đăng nhập bằng Google | `POST /api/v1/public/auth/login` | không gửi token | `{"status": 409, "code": "GOOGLE_ACCOUNT_ONLY", "message": "this account signs in with Google", "timestamp": "2026-12-06T16:06:39.595012200Z"}` |

### POST `/api/v1/public/auth/google`

Đăng nhập bằng Google ID token

| HTTP | Mã lỗi | Tình huống | Request đã gọi | Xác thực | Phản hồi (rút gọn) |
|---|---|---|---|---|---|
| 200 | — | chưa tái hiện được | — | — | — |
| 400 | VALIDATION_FAILED | Thiếu trường bắt buộc | `POST /api/v1/public/auth/google` | không gửi token | `{"status": 400, "code": "VALIDATION_FAILED", "message": "invalid request data", "timestamp": "2026-12-06T16:06:47.994814500Z", "fieldErrors": {"idToke…` |
| 401 | UNAUTHORIZED | ID token không hợp lệ | `POST /api/v1/public/auth/google` | không gửi token | `{"status": 401, "code": "UNAUTHORIZED", "message": "not authenticated or invalid token", "timestamp": "2026-12-06T16:06:39.113232100Z"}` |
| 403 | ACCOUNT_DISABLED | chưa tái hiện được | — | — | — |
| 409 | EMAIL_ALREADY_REGISTERED | chưa tái hiện được | — | — | — |
| 409 | EMAIL_REGISTERED_WITH_PASSWORD | chưa tái hiện được | — | — | — |

### POST `/api/v1/public/auth/refresh`

Đổi refresh token lấy cặp token mới

| HTTP | Mã lỗi | Tình huống | Request đã gọi | Xác thực | Phản hồi (rút gọn) |
|---|---|---|---|---|---|
| 200 | — | Refresh token còn hạn | `POST /api/v1/public/auth/refresh` | không gửi token | `{"accessToken": "<access-token>", "refreshToken": "<refresh-token>"}` |
| 400 | VALIDATION_FAILED | Thiếu trường bắt buộc | `POST /api/v1/public/auth/refresh` | không gửi token | `{"status": 400, "code": "VALIDATION_FAILED", "message": "invalid request data", "timestamp": "2026-12-06T16:06:48.024834400Z", "fieldErrors": {"refres…` |
| 401 | UNAUTHORIZED | Refresh token sai | `POST /api/v1/public/auth/refresh` | không gửi token | `{"status": 401, "code": "UNAUTHORIZED", "message": "not authenticated or invalid token", "timestamp": "2026-12-06T16:06:39.161452600Z"}` |

### POST `/api/v1/public/auth/logout`

Thu hồi refresh token (đăng xuất)

| HTTP | Mã lỗi | Tình huống | Request đã gọi | Xác thực | Phản hồi (rút gọn) |
|---|---|---|---|---|---|
| 204 | — | Đăng xuất | `POST /api/v1/public/auth/logout` | không gửi token | `(không có body)` |
| 204 | — | Đăng xuất | `POST /api/v1/public/auth/logout` | không gửi token | `(không có body)` |
| 400 | VALIDATION_FAILED | Thiếu trường bắt buộc | `POST /api/v1/public/auth/logout` | không gửi token | `{"status": 400, "code": "VALIDATION_FAILED", "message": "invalid request data", "timestamp": "2026-12-06T16:06:48.056510100Z", "fieldErrors": {"refres…` |
| 401 | UNAUTHORIZED | Gửi kèm Bearer token không hợp lệ | `POST /api/v1/public/auth/logout` | token không hợp lệ | `{"status": 401, "code": "UNAUTHORIZED", "message": "not authenticated or invalid token", "timestamp": "2026-12-06T16:06:48.039364400Z"}` |

### POST `/api/v1/public/auth/password-reset/request`

Yêu cầu gửi email đặt lại mật khẩu

| HTTP | Mã lỗi | Tình huống | Request đã gọi | Xác thực | Phản hồi (rút gọn) |
|---|---|---|---|---|---|
| 200 | — | Email đã đăng ký | `POST /api/v1/public/auth/password-reset/request` | không gửi token | `{"message": "If the account is eligible, password reset instructions will be sent."}` |
| 400 | VALIDATION_FAILED | Thiếu trường bắt buộc | `POST /api/v1/public/auth/password-reset/request` | không gửi token | `{"status": 400, "code": "VALIDATION_FAILED", "message": "invalid request data", "timestamp": "2026-12-06T16:06:48.086080200Z", "fieldErrors": {"email"…` |
| 401 | UNAUTHORIZED | Gửi kèm Bearer token không hợp lệ | `POST /api/v1/public/auth/password-reset/request` | token không hợp lệ | `{"status": 401, "code": "UNAUTHORIZED", "message": "not authenticated or invalid token", "timestamp": "2026-12-06T16:06:48.070210300Z"}` |

### POST `/api/v1/public/auth/password-reset/confirm`

Đặt lại mật khẩu bằng token trong email

| HTTP | Mã lỗi | Tình huống | Request đã gọi | Xác thực | Phản hồi (rút gọn) |
|---|---|---|---|---|---|
| 200 | — | Token lấy từ email | `POST /api/v1/public/auth/password-reset/confirm` | không gửi token | `{"message": "Password has been reset. Please sign in again."}` |
| 400 | EMAIL_VERIFICATION_INVALID | Token đặt lại sai hoặc đã dùng | `POST /api/v1/public/auth/password-reset/confirm` | không gửi token | `{"status": 400, "code": "EMAIL_VERIFICATION_INVALID", "message": "verification code or link is invalid or expired", "timestamp": "2026-12-06T16:06:39.…` |
| 400 | VALIDATION_FAILED | Thiếu trường bắt buộc | `POST /api/v1/public/auth/password-reset/confirm` | không gửi token | `{"status": 400, "code": "VALIDATION_FAILED", "message": "invalid request data", "timestamp": "2026-12-06T16:06:48.116625700Z", "fieldErrors": {"token"…` |
| 401 | UNAUTHORIZED | Gửi kèm Bearer token không hợp lệ | `POST /api/v1/public/auth/password-reset/confirm` | token không hợp lệ | `{"status": 401, "code": "UNAUTHORIZED", "message": "not authenticated or invalid token", "timestamp": "2026-12-06T16:06:48.101122300Z"}` |

### POST `/api/v1/public/auth/email-verification/confirm`

Xác thực email bằng mã OTP hoặc token

| HTTP | Mã lỗi | Tình huống | Request đã gọi | Xác thực | Phản hồi (rút gọn) |
|---|---|---|---|---|---|
| 200 | — | Mã OTP lấy từ email | `POST /api/v1/public/auth/email-verification/confirm` | không gửi token | `{"message": "Email verified. You can sign in now."}` |
| 400 | EMAIL_VERIFICATION_INVALID | Mã OTP sai | `POST /api/v1/public/auth/email-verification/confirm` | không gửi token | `{"status": 400, "code": "EMAIL_VERIFICATION_INVALID", "message": "verification code or link is invalid or expired", "timestamp": "2026-12-06T16:06:37.…` |
| 400 | VALIDATION_FAILED | JSON sai cú pháp | `POST /api/v1/public/auth/email-verification/confirm` | không gửi token | `{"status": 400, "code": "VALIDATION_FAILED", "message": "invalid request data", "timestamp": "2026-12-06T16:06:48.148801800Z"}` |
| 401 | UNAUTHORIZED | Gửi kèm Bearer token không hợp lệ | `POST /api/v1/public/auth/email-verification/confirm` | token không hợp lệ | `{"status": 401, "code": "UNAUTHORIZED", "message": "not authenticated or invalid token", "timestamp": "2026-12-06T16:06:48.132952Z"}` |

### POST `/api/v1/public/auth/email-verification/resend`

Gửi lại email xác thực

| HTTP | Mã lỗi | Tình huống | Request đã gọi | Xác thực | Phản hồi (rút gọn) |
|---|---|---|---|---|---|
| 200 | — | Yêu cầu gửi lại | `POST /api/v1/public/auth/email-verification/resend` | không gửi token | `{"message": "If the account is eligible, verification instructions will be sent."}` |
| 400 | VALIDATION_FAILED | Thiếu trường bắt buộc | `POST /api/v1/public/auth/email-verification/resend` | không gửi token | `{"status": 400, "code": "VALIDATION_FAILED", "message": "invalid request data", "timestamp": "2026-12-06T16:06:48.179409900Z", "fieldErrors": {"email"…` |
| 401 | UNAUTHORIZED | Gửi kèm Bearer token không hợp lệ | `POST /api/v1/public/auth/email-verification/resend` | token không hợp lệ | `{"status": 401, "code": "UNAUTHORIZED", "message": "not authenticated or invalid token", "timestamp": "2026-12-06T16:06:48.162739Z"}` |

## Tra cứu sách

### GET `/api/v1/public/books`

Tìm kiếm/lọc sách (phân trang)

| HTTP | Mã lỗi | Tình huống | Request đã gọi | Xác thực | Phản hồi (rút gọn) |
|---|---|---|---|---|---|
| 200 | — | Tìm theo từ khóa, còn sách | `GET /api/v1/public/books?q=5282ae&availability=available&sort=title%2Casc` | không gửi token | `{"content": [{"id": "39c8a8f0-85f7-4b4a-9b6a-d07996f26ebb", "isbn13": "9780005407406", "title": "Kiến trúc SOA 5282ae (tái bản)", "subtitle": null, "d…` |
| 401 | UNAUTHORIZED | Gửi kèm Bearer token không hợp lệ | `GET /api/v1/public/books` | token không hợp lệ | `{"status": 401, "code": "UNAUTHORIZED", "message": "not authenticated or invalid token", "timestamp": "2026-12-06T16:06:48.194586Z"}` |

### GET `/api/v1/public/categories`

Danh sách thể loại đang có sách

| HTTP | Mã lỗi | Tình huống | Request đã gọi | Xác thực | Phản hồi (rút gọn) |
|---|---|---|---|---|---|
| 200 | — | Danh sách thể loại | `GET /api/v1/public/categories` | không gửi token | `["Công nghệ 3751e4", "Công nghệ 5282ae"]` |
| 401 | UNAUTHORIZED | Gửi kèm Bearer token không hợp lệ | `GET /api/v1/public/categories` | token không hợp lệ | `{"status": 401, "code": "UNAUTHORIZED", "message": "not authenticated or invalid token", "timestamp": "2026-12-06T16:06:48.209239Z"}` |

### GET `/api/v1/public/books/{bookId}`

Chi tiết một cuốn sách

| HTTP | Mã lỗi | Tình huống | Request đã gọi | Xác thực | Phản hồi (rút gọn) |
|---|---|---|---|---|---|
| 200 | — | Sách tồn tại | `GET /api/v1/public/books/39c8a8f0-85f7-4b4a-9b6a-d07996f26ebb` | không gửi token | `{"id": "39c8a8f0-85f7-4b4a-9b6a-d07996f26ebb", "isbn13": "9780005407406", "title": "Kiến trúc SOA 5282ae (tái bản)", "subtitle": null, "description": …` |
| 400 | VALIDATION_FAILED | bookId không phải UUID | `GET /api/v1/public/books/abc` | không gửi token | `{"status": 400, "code": "VALIDATION_FAILED", "message": "invalid request data", "timestamp": "2026-12-06T16:06:48.240508300Z", "fieldErrors": {"bookId…` |
| 401 | UNAUTHORIZED | Gửi kèm Bearer token không hợp lệ | `GET /api/v1/public/books/39c8a8f0-85f7-4b4a-9b6a-d07996f26ebb` | token không hợp lệ | `{"status": 401, "code": "UNAUTHORIZED", "message": "not authenticated or invalid token", "timestamp": "2026-12-06T16:06:48.224442Z"}` |
| 404 | BOOK_NOT_FOUND | Sách không tồn tại | `GET /api/v1/public/books/00000000-0000-0000-0000-000000000000` | không gửi token | `{"status": 404, "code": "BOOK_NOT_FOUND", "message": "Book not found: 00000000-0000-0000-0000-000000000000", "timestamp": "2026-12-06T16:06:40.9757945…` |

## Đánh giá sách (công khai)

### GET `/api/v1/public/books/{bookId}/reviews`

Đánh giá công khai của một cuốn sách

| HTTP | Mã lỗi | Tình huống | Request đã gọi | Xác thực | Phản hồi (rút gọn) |
|---|---|---|---|---|---|
| 200 | — | Sách có đánh giá | `GET /api/v1/public/books/39c8a8f0-85f7-4b4a-9b6a-d07996f26ebb/reviews` | không gửi token | `{"content": [{"id": "6ff8fae9-4134-4844-a7c6-5f060bb336fa", "bookId": "39c8a8f0-85f7-4b4a-9b6a-d07996f26ebb", "userId": "b05f0dac-6f68-4143-a5dd-057cd…` |
| 400 | VALIDATION_FAILED | bookId không phải UUID | `GET /api/v1/public/books/abc/reviews` | không gửi token | `{"status": 400, "code": "VALIDATION_FAILED", "message": "invalid request data", "timestamp": "2026-12-06T16:06:48.271813900Z", "fieldErrors": {"bookId…` |
| 401 | UNAUTHORIZED | Gửi kèm Bearer token không hợp lệ | `GET /api/v1/public/books/39c8a8f0-85f7-4b4a-9b6a-d07996f26ebb/reviews` | token không hợp lệ | `{"status": 401, "code": "UNAUTHORIZED", "message": "not authenticated or invalid token", "timestamp": "2026-12-06T16:06:48.255013600Z"}` |
| 404 | BOOK_NOT_FOUND | Sách không tồn tại | `GET /api/v1/public/books/00000000-0000-0000-0000-000000000000/reviews` | không gửi token | `{"status": 404, "code": "BOOK_NOT_FOUND", "message": "Book not found: 00000000-0000-0000-0000-000000000000", "timestamp": "2026-12-06T16:06:47.1423133…` |

### GET `/api/v1/public/books/{bookId}/reviews/stats`

Thống kê điểm đánh giá của sách

| HTTP | Mã lỗi | Tình huống | Request đã gọi | Xác thực | Phản hồi (rút gọn) |
|---|---|---|---|---|---|
| 200 | — | Sách có đánh giá | `GET /api/v1/public/books/39c8a8f0-85f7-4b4a-9b6a-d07996f26ebb/reviews/stats` | không gửi token | `{"averageRating": 4.0, "totalReviews": 1, "ratingDistribution": {"5": 0, "4": 1, "3": 0, "2": 0, "1": 0}}` |
| 400 | VALIDATION_FAILED | bookId không phải UUID | `GET /api/v1/public/books/abc/reviews/stats` | không gửi token | `{"status": 400, "code": "VALIDATION_FAILED", "message": "invalid request data", "timestamp": "2026-12-06T16:06:48.302505400Z", "fieldErrors": {"bookId…` |
| 401 | UNAUTHORIZED | Gửi kèm Bearer token không hợp lệ | `GET /api/v1/public/books/39c8a8f0-85f7-4b4a-9b6a-d07996f26ebb/reviews/stats` | token không hợp lệ | `{"status": 401, "code": "UNAUTHORIZED", "message": "not authenticated or invalid token", "timestamp": "2026-12-06T16:06:48.286276400Z"}` |
| 404 | BOOK_NOT_FOUND | Sách không tồn tại | `GET /api/v1/public/books/00000000-0000-0000-0000-000000000000/reviews/stats` | không gửi token | `{"status": 404, "code": "BOOK_NOT_FOUND", "message": "Book not found: 00000000-0000-0000-0000-000000000000", "timestamp": "2026-12-06T16:06:47.1657155…` |

## Hồ sơ cá nhân

### GET `/api/v1/users/me`

Thông tin người dùng đang đăng nhập

| HTTP | Mã lỗi | Tình huống | Request đã gọi | Xác thực | Phản hồi (rút gọn) |
|---|---|---|---|---|---|
| 200 | — | Xem hồ sơ | `GET /api/v1/users/me` | token bạn đọc | `{"id": "b05f0dac-6f68-4143-a5dd-057cdd526355", "fullName": "Người dùng reader", "email": "reader-5282ae@example.com", "role": "USER"}` |
| 401 | UNAUTHORIZED | Không gửi token | `GET /api/v1/users/me` | không gửi token | `{"status": 401, "code": "UNAUTHORIZED", "message": "not authenticated or invalid token", "timestamp": "2026-12-06T16:06:48.316235300Z"}` |
| 403 | ACCOUNT_DISABLED | Tài khoản đã bị khóa | `GET /api/v1/users/me` | token tài khoản bị khóa | `{"status": 403, "code": "ACCOUNT_DISABLED", "message": "account is disabled", "timestamp": "2026-12-06T16:06:48.335056700Z"}` |

### PATCH `/api/v1/users/me`

Cập nhật họ tên của tôi

| HTTP | Mã lỗi | Tình huống | Request đã gọi | Xác thực | Phản hồi (rút gọn) |
|---|---|---|---|---|---|
| 200 | — | Đổi họ tên | `PATCH /api/v1/users/me` | token bạn đọc | `{"id": "b05f0dac-6f68-4143-a5dd-057cdd526355", "fullName": "Nguyễn Văn Đọc", "email": "reader-5282ae@example.com", "role": "USER"}` |
| 400 | VALIDATION_FAILED | Thiếu trường bắt buộc | `PATCH /api/v1/users/me` | token bạn đọc | `{"status": 400, "code": "VALIDATION_FAILED", "message": "invalid request data", "timestamp": "2026-12-06T16:06:48.381218Z", "fieldErrors": {"fullName"…` |
| 401 | UNAUTHORIZED | Không gửi token | `PATCH /api/v1/users/me` | không gửi token | `{"status": 401, "code": "UNAUTHORIZED", "message": "not authenticated or invalid token", "timestamp": "2026-12-06T16:06:48.347518700Z"}` |
| 403 | ACCOUNT_DISABLED | Tài khoản đã bị khóa | `PATCH /api/v1/users/me` | token tài khoản bị khóa | `{"status": 403, "code": "ACCOUNT_DISABLED", "message": "account is disabled", "timestamp": "2026-12-06T16:06:48.365159Z"}` |

### PUT `/api/v1/users/me/password`

Đổi mật khẩu (thu hồi các phiên khác)

| HTTP | Mã lỗi | Tình huống | Request đã gọi | Xác thực | Phản hồi (rút gọn) |
|---|---|---|---|---|---|
| 200 | — | Đổi mật khẩu đúng | `PUT /api/v1/users/me/password` | token bạn đọc khác | `{"message": "Password changed. Other sessions have been signed out."}` |
| 400 | PASSWORD_MISMATCH | Mật khẩu hiện tại sai | `PUT /api/v1/users/me/password` | token bạn đọc | `{"status": 400, "code": "PASSWORD_MISMATCH", "message": "current password is incorrect", "timestamp": "2026-12-06T16:06:39.771161500Z"}` |
| 400 | VALIDATION_FAILED | Thiếu trường bắt buộc | `PUT /api/v1/users/me/password` | token bạn đọc | `{"status": 400, "code": "VALIDATION_FAILED", "message": "invalid request data", "timestamp": "2026-12-06T16:06:48.443955300Z", "fieldErrors": {"curren…` |
| 401 | UNAUTHORIZED | Không gửi token | `PUT /api/v1/users/me/password` | không gửi token | `{"status": 401, "code": "UNAUTHORIZED", "message": "not authenticated or invalid token", "timestamp": "2026-12-06T16:06:48.393160600Z"}` |
| 403 | ACCOUNT_DISABLED | Tài khoản đã bị khóa | `PUT /api/v1/users/me/password` | token tài khoản bị khóa | `{"status": 403, "code": "ACCOUNT_DISABLED", "message": "account is disabled", "timestamp": "2026-12-06T16:06:48.413473500Z"}` |
| 409 | GOOGLE_ACCOUNT_ONLY | Tài khoản chỉ đăng nhập bằng Google | `PUT /api/v1/users/me/password` | token tài khoản Google | `{"status": 409, "code": "GOOGLE_ACCOUNT_ONLY", "message": "this account signs in with Google", "timestamp": "2026-12-06T16:06:39.600806100Z"}` |

## Mượn trả (bạn đọc)

### GET `/api/v1/users/me/loans`

Lịch sử mượn của tôi (lọc theo trạng thái)

| HTTP | Mã lỗi | Tình huống | Request đã gọi | Xác thực | Phản hồi (rút gọn) |
|---|---|---|---|---|---|
| 200 | — | Lọc lượt đang mượn | `GET /api/v1/users/me/loans?status=ACTIVE` | token bạn đọc | `{"content": [{"id": "3e8f07ac-58ac-4b47-acae-aee5bfe64242", "bookId": "39c8a8f0-85f7-4b4a-9b6a-d07996f26ebb", "bookTitle": "Kiến trúc SOA 5282ae (tái …` |
| 400 | VALIDATION_FAILED | status không hợp lệ | `GET /api/v1/users/me/loans?status=abc` | token bạn đọc | `{"status": 400, "code": "VALIDATION_FAILED", "message": "invalid request data", "timestamp": "2026-12-06T16:06:48.492717900Z", "fieldErrors": {"status…` |
| 401 | UNAUTHORIZED | Không gửi token | `GET /api/v1/users/me/loans` | không gửi token | `{"status": 401, "code": "UNAUTHORIZED", "message": "not authenticated or invalid token", "timestamp": "2026-12-06T16:06:48.470529700Z"}` |
| 403 | ACCOUNT_DISABLED | Tài khoản đã bị khóa | `GET /api/v1/users/me/loans` | token tài khoản bị khóa | `{"status": 403, "code": "ACCOUNT_DISABLED", "message": "account is disabled", "timestamp": "2026-12-06T16:06:48.488337Z"}` |

### POST `/api/v1/users/me/loans`

Mượn một cuốn sách

| HTTP | Mã lỗi | Tình huống | Request đã gọi | Xác thực | Phản hồi (rút gọn) |
|---|---|---|---|---|---|
| 201 | — | Sách còn bản | `POST /api/v1/users/me/loans` | token bạn đọc | `{"id": "3e8f07ac-58ac-4b47-acae-aee5bfe64242", "bookId": "39c8a8f0-85f7-4b4a-9b6a-d07996f26ebb", "bookTitle": "Kiến trúc SOA 5282ae (tái bản)", "userI…` |
| 400 | VALIDATION_FAILED | Thiếu trường bắt buộc | `POST /api/v1/users/me/loans` | token bạn đọc | `{"status": 400, "code": "VALIDATION_FAILED", "message": "invalid request data", "timestamp": "2026-12-06T16:06:48.538585Z", "fieldErrors": {"bookId": …` |
| 401 | UNAUTHORIZED | Không gửi token | `POST /api/v1/users/me/loans` | không gửi token | `{"status": 401, "code": "UNAUTHORIZED", "message": "not authenticated or invalid token", "timestamp": "2026-12-06T16:06:48.515967Z"}` |
| 403 | ACCOUNT_DISABLED | Tài khoản đã bị khóa | `POST /api/v1/users/me/loans` | token tài khoản bị khóa | `{"status": 403, "code": "ACCOUNT_DISABLED", "message": "account is disabled", "timestamp": "2026-12-06T16:06:48.534744900Z"}` |
| 404 | BOOK_NOT_FOUND | Sách không tồn tại | `POST /api/v1/users/me/loans` | token bạn đọc | `{"status": 404, "code": "BOOK_NOT_FOUND", "message": "Book not found: 00000000-0000-0000-0000-000000000000", "timestamp": "2026-12-06T16:06:41.4126536…` |
| 409 | LOAN_ALREADY_OPEN | Đang mượn cuốn này | `POST /api/v1/users/me/loans` | token bạn đọc | `{"status": 409, "code": "LOAN_ALREADY_OPEN", "message": "user already has an open loan for this book", "timestamp": "2026-12-06T16:06:41.402606500Z"}` |
| 422 | BOOK_RETIRED | Sách đã ngừng lưu hành | `POST /api/v1/users/me/loans` | token bạn đọc | `{"status": 422, "code": "BOOK_RETIRED", "message": "retired books cannot be borrowed", "timestamp": "2026-12-06T16:06:40.725176600Z"}` |
| 422 | NO_COPIES_AVAILABLE | Sách đã hết bản | `POST /api/v1/users/me/loans` | token bạn đọc | `{"status": 422, "code": "NO_COPIES_AVAILABLE", "message": "no available copies", "timestamp": "2026-12-06T16:06:40.849039700Z"}` |

### PUT `/api/v1/users/me/loans/{loanId}/return-request`

Gửi yêu cầu trả sách

| HTTP | Mã lỗi | Tình huống | Request đã gọi | Xác thực | Phản hồi (rút gọn) |
|---|---|---|---|---|---|
| 200 | — | Gửi yêu cầu trả | `PUT /api/v1/users/me/loans/3e8f07ac-58ac-4b47-acae-aee5bfe64242/return-request` | token bạn đọc | `{"id": "3e8f07ac-58ac-4b47-acae-aee5bfe64242", "bookId": "39c8a8f0-85f7-4b4a-9b6a-d07996f26ebb", "bookTitle": "Kiến trúc SOA 5282ae (tái bản)", "userI…` |
| 400 | VALIDATION_FAILED | loanId không phải UUID | `PUT /api/v1/users/me/loans/abc/return-request` | token bạn đọc | `{"status": 400, "code": "VALIDATION_FAILED", "message": "invalid request data", "timestamp": "2026-12-06T16:06:48.596533200Z", "fieldErrors": {"loanId…` |
| 401 | UNAUTHORIZED | Không gửi token | `PUT /api/v1/users/me/loans/3e8f07ac-58ac-4b47-acae-aee5bfe64242/return-request` | không gửi token | `{"status": 401, "code": "UNAUTHORIZED", "message": "not authenticated or invalid token", "timestamp": "2026-12-06T16:06:48.562131200Z"}` |
| 403 | ACCOUNT_DISABLED | Tài khoản đã bị khóa | `PUT /api/v1/users/me/loans/3e8f07ac-58ac-4b47-acae-aee5bfe64242/return-request` | token tài khoản bị khóa | `{"status": 403, "code": "ACCOUNT_DISABLED", "message": "account is disabled", "timestamp": "2026-12-06T16:06:48.581533Z"}` |
| 404 | LOAN_NOT_FOUND | Lượt mượn của người khác | `PUT /api/v1/users/me/loans/3e8f07ac-58ac-4b47-acae-aee5bfe64242/return-request` | token bạn đọc khác | `{"status": 404, "code": "LOAN_NOT_FOUND", "message": "Loan not found: 3e8f07ac-58ac-4b47-acae-aee5bfe64242", "timestamp": "2026-12-06T16:06:45.6927471…` |
| 409 | LOAN_ALREADY_CLOSED | Lượt mượn đã đóng | `PUT /api/v1/users/me/loans/3e8f07ac-58ac-4b47-acae-aee5bfe64242/return-request` | token bạn đọc | `{"status": 409, "code": "LOAN_ALREADY_CLOSED", "message": "loan is already closed", "timestamp": "2026-12-06T16:06:45.999236600Z"}` |

### POST `/api/v1/users/me/loans/{loanId}/renewals`

Gia hạn lượt mượn (tối đa 1 lần)

| HTTP | Mã lỗi | Tình huống | Request đã gọi | Xác thực | Phản hồi (rút gọn) |
|---|---|---|---|---|---|
| 201 | — | Gia hạn lần đầu | `POST /api/v1/users/me/loans/3e8f07ac-58ac-4b47-acae-aee5bfe64242/renewals` | token bạn đọc | `{"id": "3e8f07ac-58ac-4b47-acae-aee5bfe64242", "bookId": "39c8a8f0-85f7-4b4a-9b6a-d07996f26ebb", "bookTitle": "Kiến trúc SOA 5282ae (tái bản)", "userI…` |
| 400 | VALIDATION_FAILED | loanId không phải UUID | `POST /api/v1/users/me/loans/abc/renewals` | token bạn đọc | `{"status": 400, "code": "VALIDATION_FAILED", "message": "invalid request data", "timestamp": "2026-12-06T16:06:48.643295600Z", "fieldErrors": {"loanId…` |
| 401 | UNAUTHORIZED | Không gửi token | `POST /api/v1/users/me/loans/3e8f07ac-58ac-4b47-acae-aee5bfe64242/renewals` | không gửi token | `{"status": 401, "code": "UNAUTHORIZED", "message": "not authenticated or invalid token", "timestamp": "2026-12-06T16:06:48.609226400Z"}` |
| 403 | ACCOUNT_DISABLED | Tài khoản đã bị khóa | `POST /api/v1/users/me/loans/3e8f07ac-58ac-4b47-acae-aee5bfe64242/renewals` | token tài khoản bị khóa | `{"status": 403, "code": "ACCOUNT_DISABLED", "message": "account is disabled", "timestamp": "2026-12-06T16:06:48.627227300Z"}` |
| 404 | LOAN_NOT_FOUND | Lượt mượn không tồn tại | `POST /api/v1/users/me/loans/00000000-0000-0000-0000-000000000000/renewals` | token bạn đọc | `{"status": 404, "code": "LOAN_NOT_FOUND", "message": "Loan not found: 00000000-0000-0000-0000-000000000000", "timestamp": "2026-12-06T16:06:46.091771Z…` |
| 409 | LOAN_NOT_RENEWABLE | Lượt mượn đã đóng | `POST /api/v1/users/me/loans/3e8f07ac-58ac-4b47-acae-aee5bfe64242/renewals` | token bạn đọc | `{"status": 409, "code": "LOAN_NOT_RENEWABLE", "message": "only active loans can be renewed", "timestamp": "2026-12-06T16:06:46.037281200Z"}` |
| 409 | RENEWAL_LIMIT_REACHED | Đã hết lượt gia hạn | `POST /api/v1/users/me/loans/3e8f07ac-58ac-4b47-acae-aee5bfe64242/renewals` | token bạn đọc | `{"status": 409, "code": "RENEWAL_LIMIT_REACHED", "message": "loan renewal limit reached", "timestamp": "2026-12-06T16:06:41.510084300Z"}` |

## Quyền đọc & cấp link canary

### GET `/api/v1/users/me/books/{bookId}/reading-access`

Kiểm tra quyền đọc/preview của sách

| HTTP | Mã lỗi | Tình huống | Request đã gọi | Xác thực | Phản hồi (rút gọn) |
|---|---|---|---|---|---|
| 200 | — | Đang mượn sách | `GET /api/v1/users/me/books/39c8a8f0-85f7-4b4a-9b6a-d07996f26ebb/reading-access` | token bạn đọc | `{"canRead": true, "canPreview": true, "loanId": "3e8f07ac-58ac-4b47-acae-aee5bfe64242", "dueAt": "2027-01-03T16:06:41.359068Z", "hasFullFile": true, "…` |
| 400 | VALIDATION_FAILED | bookId không phải UUID | `GET /api/v1/users/me/books/abc/reading-access` | token bạn đọc | `{"status": 400, "code": "VALIDATION_FAILED", "message": "invalid request data", "timestamp": "2026-12-06T16:06:48.688435600Z", "fieldErrors": {"bookId…` |
| 401 | UNAUTHORIZED | Không gửi token | `GET /api/v1/users/me/books/39c8a8f0-85f7-4b4a-9b6a-d07996f26ebb/reading-access` | không gửi token | `{"status": 401, "code": "UNAUTHORIZED", "message": "not authenticated or invalid token", "timestamp": "2026-12-06T16:06:48.655759800Z"}` |
| 403 | ACCOUNT_DISABLED | Tài khoản đã bị khóa | `GET /api/v1/users/me/books/39c8a8f0-85f7-4b4a-9b6a-d07996f26ebb/reading-access` | token tài khoản bị khóa | `{"status": 403, "code": "ACCOUNT_DISABLED", "message": "account is disabled", "timestamp": "2026-12-06T16:06:48.674031500Z"}` |
| 404 | BOOK_NOT_FOUND | Sách không tồn tại | `GET /api/v1/users/me/books/00000000-0000-0000-0000-000000000000/reading-access` | token bạn đọc | `{"status": 404, "code": "BOOK_NOT_FOUND", "message": "Book not found: 00000000-0000-0000-0000-000000000000", "timestamp": "2026-12-06T16:06:41.5315509…` |

### POST `/api/v1/users/me/books/{bookId}/reading-links`

Cấp link đọc PDF có canary token

| HTTP | Mã lỗi | Tình huống | Request đã gọi | Xác thực | Phản hồi (rút gọn) |
|---|---|---|---|---|---|
| 201 | — | Đủ quyền đọc | `POST /api/v1/users/me/books/39c8a8f0-85f7-4b4a-9b6a-d07996f26ebb/reading-links` | token bạn đọc | `{"url": "/api/v1/reader/files/<canary-token>", "expiresAt": "2026-12-06T16:36:41.587712800Z", "tokenSuffix": "qsU_AH", "watermarkText": "reader-5282ae…` |
| 400 | VALIDATION_FAILED | bookId không phải UUID | `POST /api/v1/users/me/books/abc/reading-links` | token bạn đọc | `{"status": 400, "code": "VALIDATION_FAILED", "message": "invalid request data", "timestamp": "2026-12-06T16:06:48.724456Z", "fieldErrors": {"bookId": …` |
| 401 | UNAUTHORIZED | Không gửi token | `POST /api/v1/users/me/books/39c8a8f0-85f7-4b4a-9b6a-d07996f26ebb/reading-links` | không gửi token | `{"status": 401, "code": "UNAUTHORIZED", "message": "not authenticated or invalid token", "timestamp": "2026-12-06T16:06:48.701769400Z"}` |
| 403 | ACCOUNT_DISABLED | Tài khoản đã bị khóa | `POST /api/v1/users/me/books/39c8a8f0-85f7-4b4a-9b6a-d07996f26ebb/reading-links` | token tài khoản bị khóa | `{"status": 403, "code": "ACCOUNT_DISABLED", "message": "account is disabled", "timestamp": "2026-12-06T16:06:48.720070600Z"}` |
| 403 | LOAN_REQUIRED | Chưa mượn sách | `POST /api/v1/users/me/books/39c8a8f0-85f7-4b4a-9b6a-d07996f26ebb/reading-links` | token bạn đọc | `{"status": 403, "code": "LOAN_REQUIRED", "message": "an active loan is required to read this book", "timestamp": "2026-12-06T16:06:41.347673400Z"}` |
| 404 | BOOK_NOT_FOUND | Sách không tồn tại | `POST /api/v1/users/me/books/00000000-0000-0000-0000-000000000000/reading-links` | token bạn đọc | `{"status": 404, "code": "BOOK_NOT_FOUND", "message": "Book not found: 00000000-0000-0000-0000-000000000000", "timestamp": "2026-12-06T16:06:41.5545357…` |
| 409 | BOOK_FILE_NOT_AVAILABLE | Sách chưa có tệp PREVIEW | `POST /api/v1/users/me/books/39c8a8f0-85f7-4b4a-9b6a-d07996f26ebb/reading-links` | token bạn đọc | `{"status": 409, "code": "BOOK_FILE_NOT_AVAILABLE", "message": "this book has no PDF for the requested purpose", "timestamp": "2026-12-06T16:06:40.9884…` |
| 429 | RATE_LIMITED | Quá 10 lần/phút | `POST /api/v1/users/me/books/39c8a8f0-85f7-4b4a-9b6a-d07996f26ebb/reading-links` | token bạn đọc khác | `{"status": 429, "code": "RATE_LIMITED", "message": "too many requests; try again later", "timestamp": "2026-12-06T16:06:45.640912600Z"}` |

### POST `/api/v1/users/me/books/{bookId}/external-previews`

Cấp canary cho bản đọc thử Google Books

| HTTP | Mã lỗi | Tình huống | Request đã gọi | Xác thực | Phản hồi (rút gọn) |
|---|---|---|---|---|---|
| 201 | — | chưa tái hiện được | — | — | — |
| 400 | VALIDATION_FAILED | bookId không phải UUID | `POST /api/v1/users/me/books/abc/external-previews` | token bạn đọc | `{"status": 400, "code": "VALIDATION_FAILED", "message": "invalid request data", "timestamp": "2026-12-06T16:06:51.606212Z", "fieldErrors": {"bookId": …` |
| 401 | UNAUTHORIZED | Không gửi token | `POST /api/v1/users/me/books/39c8a8f0-85f7-4b4a-9b6a-d07996f26ebb/external-previews` | không gửi token | `{"status": 401, "code": "UNAUTHORIZED", "message": "not authenticated or invalid token", "timestamp": "2026-12-06T16:06:51.573115200Z"}` |
| 403 | ACCOUNT_DISABLED | Tài khoản đã bị khóa | `POST /api/v1/users/me/books/39c8a8f0-85f7-4b4a-9b6a-d07996f26ebb/external-previews` | token tài khoản bị khóa | `{"status": 403, "code": "ACCOUNT_DISABLED", "message": "account is disabled", "timestamp": "2026-12-06T16:06:51.590546100Z"}` |
| 403 | PREVIEW_QUOTA_EXHAUSTED | chưa tái hiện được | — | — | — |
| 404 | BOOK_NOT_FOUND | chưa tái hiện được | — | — | — |
| 429 | RATE_LIMITED | chưa tái hiện được | — | — | — |

## Đọc PDF bằng canary token

### GET `/api/v1/reader/files/{token}`

Stream PDF theo canary token

| HTTP | Mã lỗi | Tình huống | Request đã gọi | Xác thực | Phản hồi (rút gọn) |
|---|---|---|---|---|---|
| 200 | — | Token còn hạn, tải toàn bộ | `GET /api/v1/reader/files/<canary-token>` | không gửi token | `{"binary": true, "headers": {"Content-Type": "application/pdf", "Content-Length": "310", "Content-Disposition": "inline; filename*=UTF-8''giao-trinh.p…` |
| 200 | — | Token còn hạn, tải toàn bộ | `GET /api/v1/reader/files/<canary-token>` | không gửi token | `{"binary": true, "headers": {"Content-Type": "application/pdf", "Content-Length": "310", "Content-Disposition": "inline; filename*=UTF-8''giao-trinh.p…` |
| 206 | — | Tải 10 byte đầu | `GET /api/v1/reader/files/<canary-token> (Range: bytes=0-9)` | không gửi token | `{"binary": true, "headers": {"Content-Type": "application/pdf", "Content-Range": "bytes 0-9/310", "Content-Length": "10", "Content-Disposition": "inli…` |
| 206 | — | Tải 10 byte đầu | `GET /api/v1/reader/files/<canary-token> (Range: bytes=0-9)` | không gửi token | `{"binary": true, "headers": {"Content-Type": "application/pdf", "Content-Range": "bytes 0-9/310", "Content-Length": "10", "Content-Disposition": "inli…` |
| 401 | UNAUTHORIZED | Gửi kèm Bearer token không hợp lệ | `GET /api/v1/reader/files/<canary-token>` | token không hợp lệ | `{"status": 401, "code": "UNAUTHORIZED", "message": "not authenticated or invalid token", "timestamp": "2026-12-06T16:06:48.747991500Z"}` |
| 403 | CANARY_ACCESS_FORBIDDEN | Sách đã ngừng lưu hành | `GET /api/v1/reader/files/<canary-token>` | không gửi token | `{"status": 403, "code": "CANARY_ACCESS_FORBIDDEN", "message": "you are no longer allowed to read this book", "timestamp": "2026-12-06T16:06:42.4599474…` |
| 404 | CANARY_TOKEN_NOT_FOUND | Token không tồn tại | `GET /api/v1/reader/files/<canary-token>` | không gửi token | `{"status": 404, "code": "CANARY_TOKEN_NOT_FOUND", "message": "reading link not found", "timestamp": "2026-12-06T16:06:41.675168600Z"}` |
| 410 | CANARY_FILE_UNAVAILABLE | Tệp PDF không còn trên đĩa | `GET /api/v1/reader/files/<canary-token>` | không gửi token | `{"status": 410, "code": "CANARY_FILE_UNAVAILABLE", "message": "the stored PDF is no longer available", "timestamp": "2026-12-06T16:06:42.567038200Z"}` |
| 410 | CANARY_TOKEN_EXPIRED | Token đã hết hạn | `GET /api/v1/reader/files/<canary-token>` | không gửi token | `{"status": 410, "code": "CANARY_TOKEN_EXPIRED", "message": "reading link has expired", "timestamp": "2026-12-06T16:06:42.397239100Z"}` |
| 410 | CANARY_TOKEN_REVOKED | Token đã bị thu hồi | `GET /api/v1/reader/files/<canary-token>` | không gửi token | `{"status": 410, "code": "CANARY_TOKEN_REVOKED", "message": "reading link has been revoked", "timestamp": "2026-12-06T16:06:42.088879800Z"}` |
| 429 | RATE_LIMITED | Quá 120 request/phút | `GET /api/v1/reader/files/<canary-token>` | không gửi token | `{"status": 429, "code": "RATE_LIMITED", "message": "too many requests; try again later", "timestamp": "2026-12-06T16:06:45.359030200Z"}` |

### POST `/api/v1/reader/files/{token}/events`

Ghi sự kiện đọc (mở/đóng/tải lại/đáng ngờ)

| HTTP | Mã lỗi | Tình huống | Request đã gọi | Xác thực | Phản hồi (rút gọn) |
|---|---|---|---|---|---|
| 204 | — | Sự kiện mở sách | `POST /api/v1/reader/files/<canary-token>/events` | không gửi token | `(không có body)` |
| 204 | — | Sự kiện mở sách | `POST /api/v1/reader/files/<canary-token>/events` | không gửi token | `(không có body)` |
| 400 | VALIDATION_FAILED | Loại sự kiện không hợp lệ | `POST /api/v1/reader/files/<canary-token>/events` | không gửi token | `{"status": 400, "code": "VALIDATION_FAILED", "message": "invalid request data", "timestamp": "2026-12-06T16:06:41.731927700Z"}` |
| 401 | UNAUTHORIZED | Gửi kèm Bearer token không hợp lệ | `POST /api/v1/reader/files/<canary-token>/events` | token không hợp lệ | `{"status": 401, "code": "UNAUTHORIZED", "message": "not authenticated or invalid token", "timestamp": "2026-12-06T16:06:48.764321500Z"}` |

## Đánh giá sách (bạn đọc)

### POST `/api/v1/users/me/reviews`

Viết đánh giá sách đã mượn và đã trả

| HTTP | Mã lỗi | Tình huống | Request đã gọi | Xác thực | Phản hồi (rút gọn) |
|---|---|---|---|---|---|
| 201 | — | Đủ điều kiện | `POST /api/v1/users/me/reviews` | token bạn đọc | `{"id": "6ff8fae9-4134-4844-a7c6-5f060bb336fa", "bookId": "39c8a8f0-85f7-4b4a-9b6a-d07996f26ebb", "userId": "b05f0dac-6f68-4143-a5dd-057cdd526355", "us…` |
| 400 | VALIDATION_FAILED | Thiếu trường bắt buộc | `POST /api/v1/users/me/reviews` | token bạn đọc | `{"status": 400, "code": "VALIDATION_FAILED", "message": "invalid request data", "timestamp": "2026-12-06T16:06:48.803456600Z", "fieldErrors": {"rating…` |
| 401 | UNAUTHORIZED | Không gửi token | `POST /api/v1/users/me/reviews` | không gửi token | `{"status": 401, "code": "UNAUTHORIZED", "message": "not authenticated or invalid token", "timestamp": "2026-12-06T16:06:48.778905500Z"}` |
| 403 | ACCOUNT_DISABLED | Tài khoản đã bị khóa | `POST /api/v1/users/me/reviews` | token tài khoản bị khóa | `{"status": 403, "code": "ACCOUNT_DISABLED", "message": "account is disabled", "timestamp": "2026-12-06T16:06:48.797403300Z"}` |
| 403 | REVIEW_NOT_ELIGIBLE | Chưa từng trả cuốn sách | `POST /api/v1/users/me/reviews` | token bạn đọc | `{"status": 403, "code": "REVIEW_NOT_ELIGIBLE", "message": "You must borrow and return this book before reviewing", "timestamp": "2026-12-06T16:06:46.7…` |
| 404 | BOOK_NOT_FOUND | Sách không tồn tại | `POST /api/v1/users/me/reviews` | token bạn đọc | `{"status": 404, "code": "BOOK_NOT_FOUND", "message": "Book not found: 00000000-0000-0000-0000-000000000000", "timestamp": "2026-12-06T16:06:46.7972272…` |
| 409 | REVIEW_ALREADY_EXISTS | Đã đánh giá cuốn này | `POST /api/v1/users/me/reviews` | token bạn đọc | `{"status": 409, "code": "REVIEW_ALREADY_EXISTS", "message": "You have already reviewed this book", "timestamp": "2026-12-06T16:06:46.860476100Z"}` |
| 422 | COMMENT_LENGTH_INVALID | Bình luận ngắn hơn 10 ký tự | `POST /api/v1/users/me/reviews` | token bạn đọc | `{"status": 422, "code": "COMMENT_LENGTH_INVALID", "message": "Comment must be between 10 and 1000 characters", "timestamp": "2026-12-06T16:06:46.73993…` |

### GET `/api/v1/users/me/reviews`

Danh sách đánh giá của tôi

| HTTP | Mã lỗi | Tình huống | Request đã gọi | Xác thực | Phản hồi (rút gọn) |
|---|---|---|---|---|---|
| 200 | — | Đánh giá của tôi cho một cuốn sách | `GET /api/v1/users/me/reviews?bookId=39c8a8f0-85f7-4b4a-9b6a-d07996f26ebb` | token bạn đọc | `{"content": [{"id": "6ff8fae9-4134-4844-a7c6-5f060bb336fa", "bookId": "39c8a8f0-85f7-4b4a-9b6a-d07996f26ebb", "userId": "b05f0dac-6f68-4143-a5dd-057cd…` |
| 400 | VALIDATION_FAILED | bookId không hợp lệ | `GET /api/v1/users/me/reviews?bookId=abc` | token bạn đọc | `{"status": 400, "code": "VALIDATION_FAILED", "message": "invalid request data", "timestamp": "2026-12-06T16:06:48.874384100Z", "fieldErrors": {"bookId…` |
| 401 | UNAUTHORIZED | Không gửi token | `GET /api/v1/users/me/reviews` | không gửi token | `{"status": 401, "code": "UNAUTHORIZED", "message": "not authenticated or invalid token", "timestamp": "2026-12-06T16:06:48.823944500Z"}` |
| 403 | ACCOUNT_DISABLED | Tài khoản đã bị khóa | `GET /api/v1/users/me/reviews` | token tài khoản bị khóa | `{"status": 403, "code": "ACCOUNT_DISABLED", "message": "account is disabled", "timestamp": "2026-12-06T16:06:48.844345200Z"}` |

### GET `/api/v1/users/me/books/{bookId}/review-eligibility`

Kiểm tra điều kiện viết đánh giá

| HTTP | Mã lỗi | Tình huống | Request đã gọi | Xác thực | Phản hồi (rút gọn) |
|---|---|---|---|---|---|
| 200 | — | Đã mượn và đã trả | `GET /api/v1/users/me/books/39c8a8f0-85f7-4b4a-9b6a-d07996f26ebb/review-eligibility` | token bạn đọc | `{"eligible": true, "alreadyReviewed": false, "reason": null}` |
| 400 | VALIDATION_FAILED | bookId không phải UUID | `GET /api/v1/users/me/books/abc/review-eligibility` | token bạn đọc | `{"status": 400, "code": "VALIDATION_FAILED", "message": "invalid request data", "timestamp": "2026-12-06T16:06:48.916269Z", "fieldErrors": {"bookId": …` |
| 401 | UNAUTHORIZED | Không gửi token | `GET /api/v1/users/me/books/39c8a8f0-85f7-4b4a-9b6a-d07996f26ebb/review-eligibility` | không gửi token | `{"status": 401, "code": "UNAUTHORIZED", "message": "not authenticated or invalid token", "timestamp": "2026-12-06T16:06:48.901643Z"}` |
| 403 | ACCOUNT_DISABLED | Tài khoản đã bị khóa | `GET /api/v1/users/me/books/39c8a8f0-85f7-4b4a-9b6a-d07996f26ebb/review-eligibility` | token tài khoản bị khóa | `{"status": 403, "code": "ACCOUNT_DISABLED", "message": "account is disabled", "timestamp": "2026-12-06T16:06:48.908946300Z"}` |
| 404 | BOOK_NOT_FOUND | Sách không tồn tại | `GET /api/v1/users/me/books/00000000-0000-0000-0000-000000000000/review-eligibility` | token bạn đọc | `{"status": 404, "code": "BOOK_NOT_FOUND", "message": "Book not found: 00000000-0000-0000-0000-000000000000", "timestamp": "2026-12-06T16:06:46.7051888…` |

### PUT `/api/v1/users/me/reviews/{reviewId}`

Sửa đánh giá của tôi

| HTTP | Mã lỗi | Tình huống | Request đã gọi | Xác thực | Phản hồi (rút gọn) |
|---|---|---|---|---|---|
| 200 | — | Chủ đánh giá sửa | `PUT /api/v1/users/me/reviews/6ff8fae9-4134-4844-a7c6-5f060bb336fa` | token bạn đọc | `{"id": "6ff8fae9-4134-4844-a7c6-5f060bb336fa", "bookId": "39c8a8f0-85f7-4b4a-9b6a-d07996f26ebb", "userId": "b05f0dac-6f68-4143-a5dd-057cdd526355", "us…` |
| 400 | VALIDATION_FAILED | reviewId không phải UUID | `PUT /api/v1/users/me/reviews/abc` | token bạn đọc | `{"status": 400, "code": "VALIDATION_FAILED", "message": "invalid request data", "timestamp": "2026-12-06T16:06:48.964587400Z", "fieldErrors": {"review…` |
| 401 | UNAUTHORIZED | Không gửi token | `PUT /api/v1/users/me/reviews/00000000-0000-0000-0000-000000000000` | không gửi token | `{"status": 401, "code": "UNAUTHORIZED", "message": "not authenticated or invalid token", "timestamp": "2026-12-06T16:06:48.931790100Z"}` |
| 403 | ACCOUNT_DISABLED | Tài khoản đã bị khóa | `PUT /api/v1/users/me/reviews/00000000-0000-0000-0000-000000000000` | token tài khoản bị khóa | `{"status": 403, "code": "ACCOUNT_DISABLED", "message": "account is disabled", "timestamp": "2026-12-06T16:06:48.949654100Z"}` |
| 403 | REVIEW_FORBIDDEN | Sửa đánh giá của người khác | `PUT /api/v1/users/me/reviews/6ff8fae9-4134-4844-a7c6-5f060bb336fa` | token bạn đọc khác | `{"status": 403, "code": "REVIEW_FORBIDDEN", "message": "You are not allowed to modify this review", "timestamp": "2026-12-06T16:06:46.984881800Z"}` |
| 404 | REVIEW_NOT_FOUND | Đánh giá không tồn tại | `PUT /api/v1/users/me/reviews/00000000-0000-0000-0000-000000000000` | token bạn đọc | `{"status": 404, "code": "REVIEW_NOT_FOUND", "message": "Review not found: 00000000-0000-0000-0000-000000000000", "timestamp": "2026-12-06T16:06:47.045…` |
| 422 | COMMENT_LENGTH_INVALID | Bình luận ngắn hơn 10 ký tự | `PUT /api/v1/users/me/reviews/6ff8fae9-4134-4844-a7c6-5f060bb336fa` | token bạn đọc | `{"status": 422, "code": "COMMENT_LENGTH_INVALID", "message": "Comment must be between 10 and 1000 characters", "timestamp": "2026-12-06T16:06:46.95289…` |
| 422 | REVIEW_INACTIVE | Đánh giá đang bị ẩn | `PUT /api/v1/users/me/reviews/6ff8fae9-4134-4844-a7c6-5f060bb336fa` | token bạn đọc | `{"status": 422, "code": "REVIEW_INACTIVE", "message": "cannot update an inactive or hidden review", "timestamp": "2026-12-06T16:06:47.226123300Z"}` |

### DELETE `/api/v1/users/me/reviews/{reviewId}`

Xóa đánh giá của tôi

| HTTP | Mã lỗi | Tình huống | Request đã gọi | Xác thực | Phản hồi (rút gọn) |
|---|---|---|---|---|---|
| 204 | — | Chủ đánh giá xóa | `DELETE /api/v1/users/me/reviews/6ff8fae9-4134-4844-a7c6-5f060bb336fa` | token bạn đọc | `(không có body)` |
| 204 | — | Chủ đánh giá xóa | `DELETE /api/v1/users/me/reviews/6ff8fae9-4134-4844-a7c6-5f060bb336fa` | token bạn đọc | `(không có body)` |
| 400 | VALIDATION_FAILED | reviewId không phải UUID | `DELETE /api/v1/users/me/reviews/abc` | token bạn đọc | `{"status": 400, "code": "VALIDATION_FAILED", "message": "invalid request data", "timestamp": "2026-12-06T16:06:49.030683100Z", "fieldErrors": {"review…` |
| 401 | UNAUTHORIZED | Không gửi token | `DELETE /api/v1/users/me/reviews/00000000-0000-0000-0000-000000000000` | không gửi token | `{"status": 401, "code": "UNAUTHORIZED", "message": "not authenticated or invalid token", "timestamp": "2026-12-06T16:06:49.007359Z"}` |
| 403 | ACCOUNT_DISABLED | Tài khoản đã bị khóa | `DELETE /api/v1/users/me/reviews/00000000-0000-0000-0000-000000000000` | token tài khoản bị khóa | `{"status": 403, "code": "ACCOUNT_DISABLED", "message": "account is disabled", "timestamp": "2026-12-06T16:06:49.026108100Z"}` |
| 403 | REVIEW_FORBIDDEN | Xóa đánh giá của người khác | `DELETE /api/v1/users/me/reviews/6ff8fae9-4134-4844-a7c6-5f060bb336fa` | token bạn đọc khác | `{"status": 403, "code": "REVIEW_FORBIDDEN", "message": "You are not allowed to modify this review", "timestamp": "2026-12-06T16:06:47.018737100Z"}` |
| 404 | REVIEW_NOT_FOUND | Đánh giá không tồn tại | `DELETE /api/v1/users/me/reviews/00000000-0000-0000-0000-000000000000` | token bạn đọc | `{"status": 404, "code": "REVIEW_NOT_FOUND", "message": "Review not found: 00000000-0000-0000-0000-000000000000", "timestamp": "2026-12-06T16:06:47.075…` |

## Sự kiện bảo mật (bạn đọc)

### POST `/api/v1/security-events`

Báo một sự kiện bảo mật từ trình duyệt

| HTTP | Mã lỗi | Tình huống | Request đã gọi | Xác thực | Phản hồi (rút gọn) |
|---|---|---|---|---|---|
| 202 | — | Trình duyệt báo thao tác in | `POST /api/v1/security-events` | token bạn đọc | `{"id": "0f1ab181-2513-4a65-8bf4-702e5ccd161b", "userId": "b05f0dac-6f68-4143-a5dd-057cdd526355", "userEmail": "reader-5282ae@example.com", "eventType"…` |
| 400 | VALIDATION_FAILED | Thiếu trường bắt buộc | `POST /api/v1/security-events` | token bạn đọc | `{"status": 400, "code": "VALIDATION_FAILED", "message": "invalid request data", "timestamp": "2026-12-06T16:06:49.088281700Z", "fieldErrors": {"severi…` |
| 401 | UNAUTHORIZED | Không gửi token | `POST /api/v1/security-events` | không gửi token | `{"status": 401, "code": "UNAUTHORIZED", "message": "not authenticated or invalid token", "timestamp": "2026-12-06T16:06:49.054482200Z"}` |
| 403 | ACCOUNT_DISABLED | Tài khoản đã bị khóa | `POST /api/v1/security-events` | token tài khoản bị khóa | `{"status": 403, "code": "ACCOUNT_DISABLED", "message": "account is disabled", "timestamp": "2026-12-06T16:06:49.072317Z"}` |

## Quản trị — Sách

### GET `/api/v1/admin/books`

Danh sách sách cho quản trị

| HTTP | Mã lỗi | Tình huống | Request đã gọi | Xác thực | Phản hồi (rút gọn) |
|---|---|---|---|---|---|
| 200 | — | Tìm theo tên | `GET /api/v1/admin/books?q=5282ae` | token ADMIN | `{"content": [{"id": "39c8a8f0-85f7-4b4a-9b6a-d07996f26ebb", "isbn13": "9780005407406", "title": "Kiến trúc SOA 5282ae (tái bản)", "subtitle": null, "d…` |
| 401 | UNAUTHORIZED | Không gửi token | `GET /api/v1/admin/books` | không gửi token | `{"status": 401, "code": "UNAUTHORIZED", "message": "not authenticated or invalid token", "timestamp": "2026-12-06T16:06:49.101196800Z"}` |
| 403 | ACCOUNT_DISABLED | Tài khoản đã bị khóa | `GET /api/v1/admin/books` | token tài khoản bị khóa | `{"status": 403, "code": "ACCOUNT_DISABLED", "message": "account is disabled", "timestamp": "2026-12-06T16:06:49.119003100Z"}` |
| 403 | FORBIDDEN | Token không có quyền ADMIN | `GET /api/v1/admin/books` | token bạn đọc | `{"status": 403, "code": "FORBIDDEN", "message": "access denied", "timestamp": "2026-12-06T16:06:49.122243700Z"}` |

### POST `/api/v1/admin/books`

Thêm sách mới

| HTTP | Mã lỗi | Tình huống | Request đã gọi | Xác thực | Phản hồi (rút gọn) |
|---|---|---|---|---|---|
| 201 | — | Đủ thông tin hợp lệ | `POST /api/v1/admin/books` | token ADMIN | `{"id": "39c8a8f0-85f7-4b4a-9b6a-d07996f26ebb", "isbn13": "9780005407406", "title": "Kiến trúc SOA 5282ae", "subtitle": null, "description": null, "lan…` |
| 400 | VALIDATION_FAILED | Thiếu trường bắt buộc | `POST /api/v1/admin/books` | token ADMIN | `{"status": 400, "code": "VALIDATION_FAILED", "message": "invalid request data", "timestamp": "2026-12-06T16:06:49.196416600Z"}` |
| 401 | UNAUTHORIZED | Không gửi token | `POST /api/v1/admin/books` | không gửi token | `{"status": 401, "code": "UNAUTHORIZED", "message": "not authenticated or invalid token", "timestamp": "2026-12-06T16:06:49.146721900Z"}` |
| 403 | ACCOUNT_DISABLED | Tài khoản đã bị khóa | `POST /api/v1/admin/books` | token tài khoản bị khóa | `{"status": 403, "code": "ACCOUNT_DISABLED", "message": "account is disabled", "timestamp": "2026-12-06T16:06:49.166056400Z"}` |
| 403 | FORBIDDEN | Token không có quyền ADMIN | `POST /api/v1/admin/books` | token bạn đọc | `{"status": 403, "code": "FORBIDDEN", "message": "access denied", "timestamp": "2026-12-06T16:06:49.171547800Z"}` |
| 409 | ISBN13_ALREADY_EXISTS | ISBN-13 đã thuộc sách khác | `POST /api/v1/admin/books` | token ADMIN | `{"status": 409, "code": "ISBN13_ALREADY_EXISTS", "message": "a book with this isbn13 already exists", "timestamp": "2026-12-06T16:06:40.476987900Z"}` |
| 422 | ISBN13_INVALID | ISBN-13 không phải 13 chữ số | `POST /api/v1/admin/books` | token ADMIN | `{"status": 422, "code": "ISBN13_INVALID", "message": "isbn13 must be exactly 13 digits", "timestamp": "2026-12-06T16:06:40.480927600Z"}` |
| 422 | PUBLISHED_YEAR_INVALID | Năm xuất bản ngoài khoảng | `POST /api/v1/admin/books` | token ADMIN | `{"status": 422, "code": "PUBLISHED_YEAR_INVALID", "message": "publishedYear is out of range", "timestamp": "2026-12-06T16:06:40.485396100Z"}` |

### PUT `/api/v1/admin/books/{bookId}`

Cập nhật thông tin sách

| HTTP | Mã lỗi | Tình huống | Request đã gọi | Xác thực | Phản hồi (rút gọn) |
|---|---|---|---|---|---|
| 200 | — | Cập nhật thông tin | `PUT /api/v1/admin/books/39c8a8f0-85f7-4b4a-9b6a-d07996f26ebb` | token ADMIN | `{"id": "39c8a8f0-85f7-4b4a-9b6a-d07996f26ebb", "isbn13": "9780005407406", "title": "Kiến trúc SOA 5282ae (tái bản)", "subtitle": null, "description": …` |
| 400 | VALIDATION_FAILED | bookId không phải UUID | `PUT /api/v1/admin/books/abc` | token ADMIN | `{"status": 400, "code": "VALIDATION_FAILED", "message": "invalid request data", "timestamp": "2026-12-06T16:06:49.243388100Z", "fieldErrors": {"bookId…` |
| 401 | UNAUTHORIZED | Không gửi token | `PUT /api/v1/admin/books/39c8a8f0-85f7-4b4a-9b6a-d07996f26ebb` | không gửi token | `{"status": 401, "code": "UNAUTHORIZED", "message": "not authenticated or invalid token", "timestamp": "2026-12-06T16:06:49.208908200Z"}` |
| 403 | ACCOUNT_DISABLED | Tài khoản đã bị khóa | `PUT /api/v1/admin/books/39c8a8f0-85f7-4b4a-9b6a-d07996f26ebb` | token tài khoản bị khóa | `{"status": 403, "code": "ACCOUNT_DISABLED", "message": "account is disabled", "timestamp": "2026-12-06T16:06:49.214281700Z"}` |
| 403 | FORBIDDEN | Token không có quyền ADMIN | `PUT /api/v1/admin/books/39c8a8f0-85f7-4b4a-9b6a-d07996f26ebb` | token bạn đọc | `{"status": 403, "code": "FORBIDDEN", "message": "access denied", "timestamp": "2026-12-06T16:06:49.218615900Z"}` |
| 404 | BOOK_NOT_FOUND | Sách không tồn tại | `PUT /api/v1/admin/books/00000000-0000-0000-0000-000000000000` | token ADMIN | `{"status": 404, "code": "BOOK_NOT_FOUND", "message": "Book not found: 00000000-0000-0000-0000-000000000000", "timestamp": "2026-12-06T16:06:40.5994065…` |
| 409 | ISBN13_ALREADY_EXISTS | ISBN-13 đã thuộc sách khác | `PUT /api/v1/admin/books/d12fcd01-26b8-4d3e-897b-a1df311871eb` | token ADMIN | `{"status": 409, "code": "ISBN13_ALREADY_EXISTS", "message": "a book with this isbn13 already exists", "timestamp": "2026-12-06T16:06:40.509944600Z"}` |
| 422 | ISBN13_INVALID | ISBN-13 không phải 13 chữ số | `PUT /api/v1/admin/books/d12fcd01-26b8-4d3e-897b-a1df311871eb` | token ADMIN | `{"status": 422, "code": "ISBN13_INVALID", "message": "isbn13 must be exactly 13 digits", "timestamp": "2026-12-06T16:06:40.542692700Z"}` |
| 422 | PUBLISHED_YEAR_INVALID | Năm xuất bản ngoài khoảng | `PUT /api/v1/admin/books/d12fcd01-26b8-4d3e-897b-a1df311871eb` | token ADMIN | `{"status": 422, "code": "PUBLISHED_YEAR_INVALID", "message": "publishedYear is out of range", "timestamp": "2026-12-06T16:06:40.549882500Z"}` |

### PATCH `/api/v1/admin/books/{bookId}`

Ngừng lưu hành hoặc kích hoạt lại sách

| HTTP | Mã lỗi | Tình huống | Request đã gọi | Xác thực | Phản hồi (rút gọn) |
|---|---|---|---|---|---|
| 200 | — | Ngừng lưu hành | `PATCH /api/v1/admin/books/39c8a8f0-85f7-4b4a-9b6a-d07996f26ebb` | token ADMIN | `{"id": "39c8a8f0-85f7-4b4a-9b6a-d07996f26ebb", "isbn13": "9780005407406", "title": "Kiến trúc SOA 5282ae (tái bản)", "subtitle": null, "description": …` |
| 400 | VALIDATION_FAILED | bookId không phải UUID | `PATCH /api/v1/admin/books/abc` | token ADMIN | `{"status": 400, "code": "VALIDATION_FAILED", "message": "invalid request data", "timestamp": "2026-12-06T16:06:49.334896800Z", "fieldErrors": {"bookId…` |
| 401 | UNAUTHORIZED | Không gửi token | `PATCH /api/v1/admin/books/39c8a8f0-85f7-4b4a-9b6a-d07996f26ebb` | không gửi token | `{"status": 401, "code": "UNAUTHORIZED", "message": "not authenticated or invalid token", "timestamp": "2026-12-06T16:06:49.286481Z"}` |
| 403 | ACCOUNT_DISABLED | Tài khoản đã bị khóa | `PATCH /api/v1/admin/books/39c8a8f0-85f7-4b4a-9b6a-d07996f26ebb` | token tài khoản bị khóa | `{"status": 403, "code": "ACCOUNT_DISABLED", "message": "account is disabled", "timestamp": "2026-12-06T16:06:49.304332500Z"}` |
| 403 | FORBIDDEN | Token không có quyền ADMIN | `PATCH /api/v1/admin/books/39c8a8f0-85f7-4b4a-9b6a-d07996f26ebb` | token bạn đọc | `{"status": 403, "code": "FORBIDDEN", "message": "access denied", "timestamp": "2026-12-06T16:06:49.319847600Z"}` |
| 404 | BOOK_NOT_FOUND | Sách không tồn tại | `PATCH /api/v1/admin/books/00000000-0000-0000-0000-000000000000` | token ADMIN | `{"status": 404, "code": "BOOK_NOT_FOUND", "message": "Book not found: 00000000-0000-0000-0000-000000000000", "timestamp": "2026-12-06T16:06:40.7844451…` |

### PATCH `/api/v1/admin/books/{bookId}/copies`

Điều chỉnh số bản và số bản còn

| HTTP | Mã lỗi | Tình huống | Request đã gọi | Xác thực | Phản hồi (rút gọn) |
|---|---|---|---|---|---|
| 200 | — | Số bản hợp lệ | `PATCH /api/v1/admin/books/39c8a8f0-85f7-4b4a-9b6a-d07996f26ebb/copies` | token ADMIN | `{"id": "39c8a8f0-85f7-4b4a-9b6a-d07996f26ebb", "isbn13": "9780005407406", "title": "Kiến trúc SOA 5282ae (tái bản)", "subtitle": null, "description": …` |
| 400 | VALIDATION_FAILED | bookId không phải UUID | `PATCH /api/v1/admin/books/abc/copies` | token ADMIN | `{"status": 400, "code": "VALIDATION_FAILED", "message": "invalid request data", "timestamp": "2026-12-06T16:06:49.414685200Z", "fieldErrors": {"bookId…` |
| 401 | UNAUTHORIZED | Không gửi token | `PATCH /api/v1/admin/books/39c8a8f0-85f7-4b4a-9b6a-d07996f26ebb/copies` | không gửi token | `{"status": 401, "code": "UNAUTHORIZED", "message": "not authenticated or invalid token", "timestamp": "2026-12-06T16:06:49.363429900Z"}` |
| 403 | ACCOUNT_DISABLED | Tài khoản đã bị khóa | `PATCH /api/v1/admin/books/39c8a8f0-85f7-4b4a-9b6a-d07996f26ebb/copies` | token tài khoản bị khóa | `{"status": 403, "code": "ACCOUNT_DISABLED", "message": "account is disabled", "timestamp": "2026-12-06T16:06:49.382066700Z"}` |
| 403 | FORBIDDEN | Token không có quyền ADMIN | `PATCH /api/v1/admin/books/39c8a8f0-85f7-4b4a-9b6a-d07996f26ebb/copies` | token bạn đọc | `{"status": 403, "code": "FORBIDDEN", "message": "access denied", "timestamp": "2026-12-06T16:06:49.397459600Z"}` |
| 404 | BOOK_NOT_FOUND | Sách không tồn tại | `PATCH /api/v1/admin/books/00000000-0000-0000-0000-000000000000/copies` | token ADMIN | `{"status": 404, "code": "BOOK_NOT_FOUND", "message": "Book not found: 00000000-0000-0000-0000-000000000000", "timestamp": "2026-12-06T16:06:40.6927146…` |
| 422 | INVALID_COPY_COUNTS | Số bản còn lớn hơn tổng số | `PATCH /api/v1/admin/books/39c8a8f0-85f7-4b4a-9b6a-d07996f26ebb/copies` | token ADMIN | `{"status": 422, "code": "INVALID_COPY_COUNTS", "message": "availableCopies must be between 0 and totalCopies", "timestamp": "2026-12-06T16:06:40.66186…` |

## Quản trị — Tệp PDF

### GET `/api/v1/admin/books/{bookId}/files`

Danh sách tệp PDF của sách

| HTTP | Mã lỗi | Tình huống | Request đã gọi | Xác thực | Phản hồi (rút gọn) |
|---|---|---|---|---|---|
| 200 | — | Danh sách tệp | `GET /api/v1/admin/books/39c8a8f0-85f7-4b4a-9b6a-d07996f26ebb/files` | token ADMIN | `[{"id": "f96dc062-2256-48cf-a5ae-a51c8718fe4c", "kind": "PREVIEW", "originalName": "giao-trinh.pdf", "contentType": "application/pdf", "sizeBytes": 31…` |
| 400 | VALIDATION_FAILED | bookId không phải UUID | `GET /api/v1/admin/books/abc/files` | token ADMIN | `{"status": 400, "code": "VALIDATION_FAILED", "message": "invalid request data", "timestamp": "2026-12-06T16:06:49.491025700Z", "fieldErrors": {"bookId…` |
| 401 | UNAUTHORIZED | Không gửi token | `GET /api/v1/admin/books/39c8a8f0-85f7-4b4a-9b6a-d07996f26ebb/files` | không gửi token | `{"status": 401, "code": "UNAUTHORIZED", "message": "not authenticated or invalid token", "timestamp": "2026-12-06T16:06:49.441688700Z"}` |
| 403 | ACCOUNT_DISABLED | Tài khoản đã bị khóa | `GET /api/v1/admin/books/39c8a8f0-85f7-4b4a-9b6a-d07996f26ebb/files` | token tài khoản bị khóa | `{"status": 403, "code": "ACCOUNT_DISABLED", "message": "account is disabled", "timestamp": "2026-12-06T16:06:49.460325500Z"}` |
| 403 | FORBIDDEN | Token không có quyền ADMIN | `GET /api/v1/admin/books/39c8a8f0-85f7-4b4a-9b6a-d07996f26ebb/files` | token bạn đọc | `{"status": 403, "code": "FORBIDDEN", "message": "access denied", "timestamp": "2026-12-06T16:06:49.476159Z"}` |
| 404 | BOOK_NOT_FOUND | Sách không tồn tại | `GET /api/v1/admin/books/00000000-0000-0000-0000-000000000000/files` | token ADMIN | `{"status": 404, "code": "BOOK_NOT_FOUND", "message": "Book not found: 00000000-0000-0000-0000-000000000000", "timestamp": "2026-12-06T16:06:41.2252211…` |

### POST `/api/v1/admin/books/{bookId}/files`

Upload PDF preview/full (multipart)

| HTTP | Mã lỗi | Tình huống | Request đã gọi | Xác thực | Phản hồi (rút gọn) |
|---|---|---|---|---|---|
| 201 | — | PDF hợp lệ | `POST /api/v1/admin/books/39c8a8f0-85f7-4b4a-9b6a-d07996f26ebb/files` | token ADMIN | `{"id": "5915ba25-52ba-4218-a15c-e27465f5f3a4", "kind": "FULL", "originalName": "giao-trinh.pdf", "contentType": "application/pdf", "sizeBytes": 310, "…` |
| 400 | VALIDATION_FAILED | Thiếu phần kind | `POST /api/v1/admin/books/39c8a8f0-85f7-4b4a-9b6a-d07996f26ebb/files` | token ADMIN | `{"status": 400, "code": "VALIDATION_FAILED", "message": "invalid request data", "timestamp": "2026-12-06T16:06:49.555679900Z", "fieldErrors": {"kind":…` |
| 401 | UNAUTHORIZED | Không gửi token | `POST /api/v1/admin/books/39c8a8f0-85f7-4b4a-9b6a-d07996f26ebb/files` | không gửi token | `{"status": 401, "code": "UNAUTHORIZED", "message": "not authenticated or invalid token", "timestamp": "2026-12-06T16:06:49.503773100Z"}` |
| 403 | ACCOUNT_DISABLED | Tài khoản đã bị khóa | `POST /api/v1/admin/books/39c8a8f0-85f7-4b4a-9b6a-d07996f26ebb/files` | token tài khoản bị khóa | `{"status": 403, "code": "ACCOUNT_DISABLED", "message": "account is disabled", "timestamp": "2026-12-06T16:06:49.522691900Z"}` |
| 403 | FORBIDDEN | Token không có quyền ADMIN | `POST /api/v1/admin/books/39c8a8f0-85f7-4b4a-9b6a-d07996f26ebb/files` | token bạn đọc | `{"status": 403, "code": "FORBIDDEN", "message": "access denied", "timestamp": "2026-12-06T16:06:49.537604600Z"}` |
| 404 | BOOK_NOT_FOUND | Sách không tồn tại | `POST /api/v1/admin/books/00000000-0000-0000-0000-000000000000/files` | token ADMIN | `{"status": 404, "code": "BOOK_NOT_FOUND", "message": "Book not found: 00000000-0000-0000-0000-000000000000", "timestamp": "2026-12-06T16:06:41.1753801…` |
| 413 | BOOK_FILE_TOO_LARGE | Tệp vượt giới hạn (lúc thử đặt 1 MB) | `POST /api/v1/admin/books/39c8a8f0-85f7-4b4a-9b6a-d07996f26ebb/files` | token ADMIN | `{"status": 413, "code": "BOOK_FILE_TOO_LARGE", "message": "file exceeds the allowed size", "timestamp": "2026-12-06T16:06:41.148919300Z"}` |
| 415 | BOOK_FILE_TYPE_UNSUPPORTED | Tệp không phải PDF | `POST /api/v1/admin/books/39c8a8f0-85f7-4b4a-9b6a-d07996f26ebb/files` | token ADMIN | `{"status": 415, "code": "BOOK_FILE_TYPE_UNSUPPORTED", "message": "only application/pdf is accepted", "timestamp": "2026-12-06T16:06:41.113799Z"}` |
| 422 | BOOK_FILE_INVALID | Nội dung không đọc được như PDF | `POST /api/v1/admin/books/39c8a8f0-85f7-4b4a-9b6a-d07996f26ebb/files` | token ADMIN | `{"status": 422, "code": "BOOK_FILE_INVALID", "message": "file is not a valid PDF", "timestamp": "2026-12-06T16:06:41.131851100Z"}` |

### DELETE `/api/v1/admin/books/{bookId}/files/{fileId}`

Lưu trữ tệp PDF

| HTTP | Mã lỗi | Tình huống | Request đã gọi | Xác thực | Phản hồi (rút gọn) |
|---|---|---|---|---|---|
| 204 | — | Lưu trữ tệp | `DELETE /api/v1/admin/books/39c8a8f0-85f7-4b4a-9b6a-d07996f26ebb/files/f96dc062-2256-48cf-a5ae-a51c8718fe4c` | token ADMIN | `(không có body)` |
| 204 | — | Lưu trữ tệp | `DELETE /api/v1/admin/books/39c8a8f0-85f7-4b4a-9b6a-d07996f26ebb/files/f96dc062-2256-48cf-a5ae-a51c8718fe4c` | token ADMIN | `(không có body)` |
| 400 | VALIDATION_FAILED | bookId không phải UUID | `DELETE /api/v1/admin/books/abc/files/5915ba25-52ba-4218-a15c-e27465f5f3a4` | token ADMIN | `{"status": 400, "code": "VALIDATION_FAILED", "message": "invalid request data", "timestamp": "2026-12-06T16:06:49.631675600Z", "fieldErrors": {"bookId…` |
| 401 | UNAUTHORIZED | Không gửi token | `DELETE /api/v1/admin/books/39c8a8f0-85f7-4b4a-9b6a-d07996f26ebb/files/5915ba25-52ba-4218-a15c-e27465f5f3a4` | không gửi token | `{"status": 401, "code": "UNAUTHORIZED", "message": "not authenticated or invalid token", "timestamp": "2026-12-06T16:06:49.581509800Z"}` |
| 403 | ACCOUNT_DISABLED | Tài khoản đã bị khóa | `DELETE /api/v1/admin/books/39c8a8f0-85f7-4b4a-9b6a-d07996f26ebb/files/5915ba25-52ba-4218-a15c-e27465f5f3a4` | token tài khoản bị khóa | `{"status": 403, "code": "ACCOUNT_DISABLED", "message": "account is disabled", "timestamp": "2026-12-06T16:06:49.599901Z"}` |
| 403 | FORBIDDEN | Token không có quyền ADMIN | `DELETE /api/v1/admin/books/39c8a8f0-85f7-4b4a-9b6a-d07996f26ebb/files/5915ba25-52ba-4218-a15c-e27465f5f3a4` | token bạn đọc | `{"status": 403, "code": "FORBIDDEN", "message": "access denied", "timestamp": "2026-12-06T16:06:49.614341500Z"}` |
| 404 | BOOK_FILE_NOT_FOUND | Tệp không tồn tại | `DELETE /api/v1/admin/books/39c8a8f0-85f7-4b4a-9b6a-d07996f26ebb/files/00000000-0000-0000-0000-000000000000` | token ADMIN | `{"status": 404, "code": "BOOK_FILE_NOT_FOUND", "message": "book file not found", "timestamp": "2026-12-06T16:06:41.310485100Z"}` |

### GET `/api/v1/admin/books/{bookId}/files/{fileId}/content`

Tải nội dung PDF để kiểm tra

| HTTP | Mã lỗi | Tình huống | Request đã gọi | Xác thực | Phản hồi (rút gọn) |
|---|---|---|---|---|---|
| 200 | — | Tải tệp đang hoạt động | `GET /api/v1/admin/books/39c8a8f0-85f7-4b4a-9b6a-d07996f26ebb/files/5915ba25-52ba-4218-a15c-e27465f5f3a4/content` | token ADMIN | `{"binary": true, "headers": {"Content-Type": "application/pdf", "Content-Length": "310", "Content-Disposition": "inline; filename*=UTF-8''giao-trinh.p…` |
| 200 | — | Tải tệp đang hoạt động | `GET /api/v1/admin/books/39c8a8f0-85f7-4b4a-9b6a-d07996f26ebb/files/5915ba25-52ba-4218-a15c-e27465f5f3a4/content` | token ADMIN | `{"binary": true, "headers": {"Content-Type": "application/pdf", "Content-Length": "310", "Content-Disposition": "inline; filename*=UTF-8''giao-trinh.p…` |
| 400 | VALIDATION_FAILED | bookId không phải UUID | `GET /api/v1/admin/books/abc/files/5915ba25-52ba-4218-a15c-e27465f5f3a4/content` | token ADMIN | `{"status": 400, "code": "VALIDATION_FAILED", "message": "invalid request data", "timestamp": "2026-12-06T16:06:49.693682300Z", "fieldErrors": {"bookId…` |
| 401 | UNAUTHORIZED | Không gửi token | `GET /api/v1/admin/books/39c8a8f0-85f7-4b4a-9b6a-d07996f26ebb/files/5915ba25-52ba-4218-a15c-e27465f5f3a4/content` | không gửi token | `{"status": 401, "code": "UNAUTHORIZED", "message": "not authenticated or invalid token", "timestamp": "2026-12-06T16:06:49.643321300Z"}` |
| 403 | ACCOUNT_DISABLED | Tài khoản đã bị khóa | `GET /api/v1/admin/books/39c8a8f0-85f7-4b4a-9b6a-d07996f26ebb/files/5915ba25-52ba-4218-a15c-e27465f5f3a4/content` | token tài khoản bị khóa | `{"status": 403, "code": "ACCOUNT_DISABLED", "message": "account is disabled", "timestamp": "2026-12-06T16:06:49.648117800Z"}` |
| 403 | FORBIDDEN | Token không có quyền ADMIN | `GET /api/v1/admin/books/39c8a8f0-85f7-4b4a-9b6a-d07996f26ebb/files/5915ba25-52ba-4218-a15c-e27465f5f3a4/content` | token bạn đọc | `{"status": 403, "code": "FORBIDDEN", "message": "access denied", "timestamp": "2026-12-06T16:06:49.677179900Z"}` |
| 404 | BOOK_FILE_NOT_FOUND | Tệp không tồn tại | `GET /api/v1/admin/books/39c8a8f0-85f7-4b4a-9b6a-d07996f26ebb/files/00000000-0000-0000-0000-000000000000/content` | token ADMIN | `{"status": 404, "code": "BOOK_FILE_NOT_FOUND", "message": "book file not found", "timestamp": "2026-12-06T16:06:41.277194Z"}` |

## Quản trị — Danh mục

### GET `/api/v1/admin/categories`

Danh sách thể loại kèm số sách

| HTTP | Mã lỗi | Tình huống | Request đã gọi | Xác thực | Phản hồi (rút gọn) |
|---|---|---|---|---|---|
| 200 | — | Danh sách thể loại kèm số sách | `GET /api/v1/admin/categories` | token ADMIN | `[{"id": "657a83cc-9ae6-48c0-88f7-e69ec7453fad", "name": "Công nghệ 3751e4", "bookCount": 2}, {"id": "6c993cd1-d41f-4a48-8b8e-d275655964b5", "name": "C…` |
| 401 | UNAUTHORIZED | Không gửi token | `GET /api/v1/admin/categories` | không gửi token | `{"status": 401, "code": "UNAUTHORIZED", "message": "not authenticated or invalid token", "timestamp": "2026-12-06T16:06:49.706928900Z"}` |
| 403 | ACCOUNT_DISABLED | Tài khoản đã bị khóa | `GET /api/v1/admin/categories` | token tài khoản bị khóa | `{"status": 403, "code": "ACCOUNT_DISABLED", "message": "account is disabled", "timestamp": "2026-12-06T16:06:49.725936Z"}` |
| 403 | FORBIDDEN | Token không có quyền ADMIN | `GET /api/v1/admin/categories` | token bạn đọc | `{"status": 403, "code": "FORBIDDEN", "message": "access denied", "timestamp": "2026-12-06T16:06:49.755375600Z"}` |

### POST `/api/v1/admin/categories`

Thêm thể loại

| HTTP | Mã lỗi | Tình huống | Request đã gọi | Xác thực | Phản hồi (rút gọn) |
|---|---|---|---|---|---|
| 201 | — | Tên thể loại mới | `POST /api/v1/admin/categories` | token ADMIN | `{"id": "6c993cd1-d41f-4a48-8b8e-d275655964b5", "name": "Công nghệ 5282ae", "bookCount": 0}` |
| 400 | VALIDATION_FAILED | Thiếu trường bắt buộc | `POST /api/v1/admin/categories` | token ADMIN | `{"status": 400, "code": "VALIDATION_FAILED", "message": "invalid request data", "timestamp": "2026-12-06T16:06:49.793447800Z", "fieldErrors": {"name":…` |
| 401 | UNAUTHORIZED | Không gửi token | `POST /api/v1/admin/categories` | không gửi token | `{"status": 401, "code": "UNAUTHORIZED", "message": "not authenticated or invalid token", "timestamp": "2026-12-06T16:06:49.767956500Z"}` |
| 403 | ACCOUNT_DISABLED | Tài khoản đã bị khóa | `POST /api/v1/admin/categories` | token tài khoản bị khóa | `{"status": 403, "code": "ACCOUNT_DISABLED", "message": "account is disabled", "timestamp": "2026-12-06T16:06:49.785875800Z"}` |
| 403 | FORBIDDEN | Token không có quyền ADMIN | `POST /api/v1/admin/categories` | token bạn đọc | `{"status": 403, "code": "FORBIDDEN", "message": "access denied", "timestamp": "2026-12-06T16:06:49.789553500Z"}` |
| 409 | CATEGORY_ALREADY_EXISTS | Tên đã tồn tại | `POST /api/v1/admin/categories` | token ADMIN | `{"status": 409, "code": "CATEGORY_ALREADY_EXISTS", "message": "a category with this name already exists", "timestamp": "2026-12-06T16:06:40.121801900Z…` |

### PUT `/api/v1/admin/categories/{id}`

Đổi tên thể loại

| HTTP | Mã lỗi | Tình huống | Request đã gọi | Xác thực | Phản hồi (rút gọn) |
|---|---|---|---|---|---|
| 200 | — | Đổi tên | `PUT /api/v1/admin/categories/21d43ad2-000c-413c-a14b-a093b76ac44e` | token ADMIN | `{"id": "21d43ad2-000c-413c-a14b-a093b76ac44e", "name": "Tạm 2 5282ae", "bookCount": 0}` |
| 400 | VALIDATION_FAILED | id không phải UUID | `PUT /api/v1/admin/categories/abc` | token ADMIN | `{"status": 400, "code": "VALIDATION_FAILED", "message": "invalid request data", "timestamp": "2026-12-06T16:06:49.863055900Z", "fieldErrors": {"id": "…` |
| 401 | UNAUTHORIZED | Không gửi token | `PUT /api/v1/admin/categories/6c993cd1-d41f-4a48-8b8e-d275655964b5` | không gửi token | `{"status": 401, "code": "UNAUTHORIZED", "message": "not authenticated or invalid token", "timestamp": "2026-12-06T16:06:49.813482400Z"}` |
| 403 | ACCOUNT_DISABLED | Tài khoản đã bị khóa | `PUT /api/v1/admin/categories/6c993cd1-d41f-4a48-8b8e-d275655964b5` | token tài khoản bị khóa | `{"status": 403, "code": "ACCOUNT_DISABLED", "message": "account is disabled", "timestamp": "2026-12-06T16:06:49.832717900Z"}` |
| 403 | FORBIDDEN | Token không có quyền ADMIN | `PUT /api/v1/admin/categories/6c993cd1-d41f-4a48-8b8e-d275655964b5` | token bạn đọc | `{"status": 403, "code": "FORBIDDEN", "message": "access denied", "timestamp": "2026-12-06T16:06:49.847877800Z"}` |
| 404 | CATEGORY_NOT_FOUND | Thể loại không tồn tại | `PUT /api/v1/admin/categories/00000000-0000-0000-0000-000000000000` | token ADMIN | `{"status": 404, "code": "CATEGORY_NOT_FOUND", "message": "Category not found: 00000000-0000-0000-0000-000000000000", "timestamp": "2026-12-06T16:06:40…` |
| 409 | CATEGORY_ALREADY_EXISTS | Đổi sang tên đã tồn tại | `PUT /api/v1/admin/categories/21d43ad2-000c-413c-a14b-a093b76ac44e` | token ADMIN | `{"status": 409, "code": "CATEGORY_ALREADY_EXISTS", "message": "a category with this name already exists", "timestamp": "2026-12-06T16:06:40.172256900Z…` |

### DELETE `/api/v1/admin/categories/{id}`

Xóa thể loại rỗng

| HTTP | Mã lỗi | Tình huống | Request đã gọi | Xác thực | Phản hồi (rút gọn) |
|---|---|---|---|---|---|
| 204 | — | Xóa thể loại rỗng | `DELETE /api/v1/admin/categories/9391a608-9343-46a6-920a-f54a9c40e0d0` | token ADMIN | `(không có body)` |
| 204 | — | Xóa thể loại rỗng | `DELETE /api/v1/admin/categories/9391a608-9343-46a6-920a-f54a9c40e0d0` | token ADMIN | `(không có body)` |
| 400 | VALIDATION_FAILED | id không phải UUID | `DELETE /api/v1/admin/categories/abc` | token ADMIN | `{"status": 400, "code": "VALIDATION_FAILED", "message": "invalid request data", "timestamp": "2026-12-06T16:06:49.940124300Z", "fieldErrors": {"id": "…` |
| 401 | UNAUTHORIZED | Không gửi token | `DELETE /api/v1/admin/categories/6c993cd1-d41f-4a48-8b8e-d275655964b5` | không gửi token | `{"status": 401, "code": "UNAUTHORIZED", "message": "not authenticated or invalid token", "timestamp": "2026-12-06T16:06:49.891604700Z"}` |
| 403 | ACCOUNT_DISABLED | Tài khoản đã bị khóa | `DELETE /api/v1/admin/categories/6c993cd1-d41f-4a48-8b8e-d275655964b5` | token tài khoản bị khóa | `{"status": 403, "code": "ACCOUNT_DISABLED", "message": "account is disabled", "timestamp": "2026-12-06T16:06:49.910496Z"}` |
| 403 | FORBIDDEN | Token không có quyền ADMIN | `DELETE /api/v1/admin/categories/6c993cd1-d41f-4a48-8b8e-d275655964b5` | token bạn đọc | `{"status": 403, "code": "FORBIDDEN", "message": "access denied", "timestamp": "2026-12-06T16:06:49.917455300Z"}` |
| 404 | CATEGORY_NOT_FOUND | Thể loại không tồn tại | `DELETE /api/v1/admin/categories/00000000-0000-0000-0000-000000000000` | token ADMIN | `{"status": 404, "code": "CATEGORY_NOT_FOUND", "message": "Category not found: 00000000-0000-0000-0000-000000000000", "timestamp": "2026-12-06T16:06:40…` |
| 409 | CATEGORY_IN_USE | Thể loại còn sách | `DELETE /api/v1/admin/categories/6c993cd1-d41f-4a48-8b8e-d275655964b5` | token ADMIN | `{"status": 409, "code": "CATEGORY_IN_USE", "message": "category still has books; merge it into another category instead", "timestamp": "2026-12-06T16:…` |

### POST `/api/v1/admin/category-merges`

Gộp thể loại vào thể loại khác

| HTTP | Mã lỗi | Tình huống | Request đã gọi | Xác thực | Phản hồi (rút gọn) |
|---|---|---|---|---|---|
| 200 | — | Gộp hai thể loại | `POST /api/v1/admin/category-merges` | token ADMIN | `{"id": "6c993cd1-d41f-4a48-8b8e-d275655964b5", "name": "Công nghệ 5282ae", "bookCount": 0}` |
| 400 | VALIDATION_FAILED | Thiếu trường bắt buộc | `POST /api/v1/admin/category-merges` | token ADMIN | `{"status": 400, "code": "VALIDATION_FAILED", "message": "invalid request data", "timestamp": "2026-12-06T16:06:50.001725500Z", "fieldErrors": {"source…` |
| 401 | UNAUTHORIZED | Không gửi token | `POST /api/v1/admin/category-merges` | không gửi token | `{"status": 401, "code": "UNAUTHORIZED", "message": "not authenticated or invalid token", "timestamp": "2026-12-06T16:06:49.952073800Z"}` |
| 403 | ACCOUNT_DISABLED | Tài khoản đã bị khóa | `POST /api/v1/admin/category-merges` | token tài khoản bị khóa | `{"status": 403, "code": "ACCOUNT_DISABLED", "message": "account is disabled", "timestamp": "2026-12-06T16:06:49.970487200Z"}` |
| 403 | FORBIDDEN | Token không có quyền ADMIN | `POST /api/v1/admin/category-merges` | token bạn đọc | `{"status": 403, "code": "FORBIDDEN", "message": "access denied", "timestamp": "2026-12-06T16:06:49.985037600Z"}` |
| 404 | CATEGORY_NOT_FOUND | Thể loại nguồn không tồn tại | `POST /api/v1/admin/category-merges` | token ADMIN | `{"status": 404, "code": "CATEGORY_NOT_FOUND", "message": "Category not found: 00000000-0000-0000-0000-000000000000", "timestamp": "2026-12-06T16:06:40…` |
| 422 | CATEGORY_MERGE_SAME | Gộp vào chính nó | `POST /api/v1/admin/category-merges` | token ADMIN | `{"status": 422, "code": "CATEGORY_MERGE_SAME", "message": "cannot merge a category into itself", "timestamp": "2026-12-06T16:06:40.226339400Z"}` |

## Quản trị — Mượn/trả

### GET `/api/v1/admin/loans`

Danh sách lượt mượn (lọc theo trạng thái)

| HTTP | Mã lỗi | Tình huống | Request đã gọi | Xác thực | Phản hồi (rút gọn) |
|---|---|---|---|---|---|
| 200 | — | Danh sách lượt mượn | `GET /api/v1/admin/loans` | token ADMIN | `{"content": [{"id": "6253fd8c-1203-4c98-b80e-42bf6751c802", "bookId": "b17ae078-9e18-4a01-8b97-1c8df3a83c88", "bookTitle": "REST API c51b63", "userId"…` |
| 400 | VALIDATION_FAILED | status không hợp lệ | `GET /api/v1/admin/loans?status=abc` | token ADMIN | `{"status": 400, "code": "VALIDATION_FAILED", "message": "invalid request data", "timestamp": "2026-12-06T16:06:50.092817600Z", "fieldErrors": {"status…` |
| 401 | UNAUTHORIZED | Không gửi token | `GET /api/v1/admin/loans` | không gửi token | `{"status": 401, "code": "UNAUTHORIZED", "message": "not authenticated or invalid token", "timestamp": "2026-12-06T16:06:50.013261800Z"}` |
| 403 | ACCOUNT_DISABLED | Tài khoản đã bị khóa | `GET /api/v1/admin/loans` | token tài khoản bị khóa | `{"status": 403, "code": "ACCOUNT_DISABLED", "message": "account is disabled", "timestamp": "2026-12-06T16:06:50.032665300Z"}` |
| 403 | FORBIDDEN | Token không có quyền ADMIN | `GET /api/v1/admin/loans` | token bạn đọc | `{"status": 403, "code": "FORBIDDEN", "message": "access denied", "timestamp": "2026-12-06T16:06:50.063243Z"}` |

### GET `/api/v1/admin/loans/{loanId}`

Chi tiết lượt mượn

| HTTP | Mã lỗi | Tình huống | Request đã gọi | Xác thực | Phản hồi (rút gọn) |
|---|---|---|---|---|---|
| 200 | — | Lượt mượn tồn tại | `GET /api/v1/admin/loans/3e8f07ac-58ac-4b47-acae-aee5bfe64242` | token ADMIN | `{"id": "3e8f07ac-58ac-4b47-acae-aee5bfe64242", "bookId": "39c8a8f0-85f7-4b4a-9b6a-d07996f26ebb", "bookTitle": "Kiến trúc SOA 5282ae (tái bản)", "userI…` |
| 400 | VALIDATION_FAILED | loanId không phải UUID | `GET /api/v1/admin/loans/abc` | token ADMIN | `{"status": 400, "code": "VALIDATION_FAILED", "message": "invalid request data", "timestamp": "2026-12-06T16:06:50.155358800Z", "fieldErrors": {"loanId…` |
| 401 | UNAUTHORIZED | Không gửi token | `GET /api/v1/admin/loans/3e8f07ac-58ac-4b47-acae-aee5bfe64242` | không gửi token | `{"status": 401, "code": "UNAUTHORIZED", "message": "not authenticated or invalid token", "timestamp": "2026-12-06T16:06:50.104895900Z"}` |
| 403 | ACCOUNT_DISABLED | Tài khoản đã bị khóa | `GET /api/v1/admin/loans/3e8f07ac-58ac-4b47-acae-aee5bfe64242` | token tài khoản bị khóa | `{"status": 403, "code": "ACCOUNT_DISABLED", "message": "account is disabled", "timestamp": "2026-12-06T16:06:50.123679200Z"}` |
| 403 | FORBIDDEN | Token không có quyền ADMIN | `GET /api/v1/admin/loans/3e8f07ac-58ac-4b47-acae-aee5bfe64242` | token bạn đọc | `{"status": 403, "code": "FORBIDDEN", "message": "access denied", "timestamp": "2026-12-06T16:06:50.138709500Z"}` |
| 404 | LOAN_NOT_FOUND | Lượt mượn không tồn tại | `GET /api/v1/admin/loans/00000000-0000-0000-0000-000000000000` | token ADMIN | `{"status": 404, "code": "LOAN_NOT_FOUND", "message": "Loan not found: 00000000-0000-0000-0000-000000000000", "timestamp": "2026-12-06T16:06:46.2761092…` |

### PATCH `/api/v1/admin/loans/{loanId}`

Xác nhận trả sách, báo mất hoặc thu hồi sách đã mất

| HTTP | Mã lỗi | Tình huống | Request đã gọi | Xác thực | Phản hồi (rút gọn) |
|---|---|---|---|---|---|
| 200 | — | Xác nhận đã trả | `PATCH /api/v1/admin/loans/3e8f07ac-58ac-4b47-acae-aee5bfe64242` | token ADMIN | `{"id": "3e8f07ac-58ac-4b47-acae-aee5bfe64242", "bookId": "39c8a8f0-85f7-4b4a-9b6a-d07996f26ebb", "bookTitle": "Kiến trúc SOA 5282ae (tái bản)", "userI…` |
| 400 | VALIDATION_FAILED | Trạng thái do hệ thống tự chuyển | `PATCH /api/v1/admin/loans/3e8f07ac-58ac-4b47-acae-aee5bfe64242` | token ADMIN | `{"status": 400, "code": "VALIDATION_FAILED", "message": "invalid request data", "timestamp": "2026-12-06T16:06:45.887839600Z"}` |
| 401 | UNAUTHORIZED | Không gửi token | `PATCH /api/v1/admin/loans/3e8f07ac-58ac-4b47-acae-aee5bfe64242` | không gửi token | `{"status": 401, "code": "UNAUTHORIZED", "message": "not authenticated or invalid token", "timestamp": "2026-12-06T16:06:50.157020200Z"}` |
| 403 | ACCOUNT_DISABLED | Tài khoản đã bị khóa | `PATCH /api/v1/admin/loans/3e8f07ac-58ac-4b47-acae-aee5bfe64242` | token tài khoản bị khóa | `{"status": 403, "code": "ACCOUNT_DISABLED", "message": "account is disabled", "timestamp": "2026-12-06T16:06:50.185504700Z"}` |
| 403 | FORBIDDEN | Token không có quyền ADMIN | `PATCH /api/v1/admin/loans/3e8f07ac-58ac-4b47-acae-aee5bfe64242` | token bạn đọc | `{"status": 403, "code": "FORBIDDEN", "message": "access denied", "timestamp": "2026-12-06T16:06:50.200311100Z"}` |
| 404 | LOAN_NOT_FOUND | Lượt mượn không tồn tại | `PATCH /api/v1/admin/loans/00000000-0000-0000-0000-000000000000` | token ADMIN | `{"status": 404, "code": "LOAN_NOT_FOUND", "message": "Loan not found: 00000000-0000-0000-0000-000000000000", "timestamp": "2026-12-06T16:06:46.2134374…` |
| 409 | LOAN_ALREADY_CLOSED | Lượt mượn đã đóng | `PATCH /api/v1/admin/loans/3e8f07ac-58ac-4b47-acae-aee5bfe64242` | token ADMIN | `{"status": 409, "code": "LOAN_ALREADY_CLOSED", "message": "loan is already closed", "timestamp": "2026-12-06T16:06:45.982576900Z"}` |
| 422 | ALL_COPIES_ALREADY_AVAILABLE | Số bản còn đã bằng tổng số | `PATCH /api/v1/admin/loans/3e8f07ac-58ac-4b47-acae-aee5bfe64242` | token ADMIN | `{"status": 422, "code": "ALL_COPIES_ALREADY_AVAILABLE", "message": "all copies are already available", "timestamp": "2026-12-06T16:06:45.836686600Z"}` |
| 422 | NO_BORROWED_COPY | Không còn bản đang mượn để trừ | `PATCH /api/v1/admin/loans/3e8f07ac-58ac-4b47-acae-aee5bfe64242` | token ADMIN | `{"status": 422, "code": "NO_BORROWED_COPY", "message": "no borrowed copy exists to write off", "timestamp": "2026-12-06T16:06:45.848410200Z"}` |

### DELETE `/api/v1/admin/loans/{loanId}/return-request`

Từ chối yêu cầu trả sách

| HTTP | Mã lỗi | Tình huống | Request đã gọi | Xác thực | Phản hồi (rút gọn) |
|---|---|---|---|---|---|
| 200 | — | Từ chối yêu cầu trả | `DELETE /api/v1/admin/loans/3e8f07ac-58ac-4b47-acae-aee5bfe64242/return-request` | token ADMIN | `{"id": "3e8f07ac-58ac-4b47-acae-aee5bfe64242", "bookId": "39c8a8f0-85f7-4b4a-9b6a-d07996f26ebb", "bookTitle": "Kiến trúc SOA 5282ae (tái bản)", "userI…` |
| 400 | VALIDATION_FAILED | loanId không phải UUID | `DELETE /api/v1/admin/loans/abc/return-request` | token ADMIN | `{"status": 400, "code": "VALIDATION_FAILED", "message": "invalid request data", "timestamp": "2026-12-06T16:06:50.284045500Z", "fieldErrors": {"loanId…` |
| 401 | UNAUTHORIZED | Không gửi token | `DELETE /api/v1/admin/loans/3e8f07ac-58ac-4b47-acae-aee5bfe64242/return-request` | không gửi token | `{"status": 401, "code": "UNAUTHORIZED", "message": "not authenticated or invalid token", "timestamp": "2026-12-06T16:06:50.234875Z"}` |
| 403 | ACCOUNT_DISABLED | Tài khoản đã bị khóa | `DELETE /api/v1/admin/loans/3e8f07ac-58ac-4b47-acae-aee5bfe64242/return-request` | token tài khoản bị khóa | `{"status": 403, "code": "ACCOUNT_DISABLED", "message": "account is disabled", "timestamp": "2026-12-06T16:06:50.263441300Z"}` |
| 403 | FORBIDDEN | Token không có quyền ADMIN | `DELETE /api/v1/admin/loans/3e8f07ac-58ac-4b47-acae-aee5bfe64242/return-request` | token bạn đọc | `{"status": 403, "code": "FORBIDDEN", "message": "access denied", "timestamp": "2026-12-06T16:06:50.279712300Z"}` |
| 404 | LOAN_NOT_FOUND | Lượt mượn không tồn tại | `DELETE /api/v1/admin/loans/00000000-0000-0000-0000-000000000000/return-request` | token ADMIN | `{"status": 404, "code": "LOAN_NOT_FOUND", "message": "Loan not found: 00000000-0000-0000-0000-000000000000", "timestamp": "2026-12-06T16:06:46.2457382…` |
| 409 | LOAN_NOT_PENDING_RETURN | Lượt mượn không chờ trả | `DELETE /api/v1/admin/loans/3e8f07ac-58ac-4b47-acae-aee5bfe64242/return-request` | token ADMIN | `{"status": 409, "code": "LOAN_NOT_PENDING_RETURN", "message": "only pending-return loans can be rejected", "timestamp": "2026-12-06T16:06:45.766906400…` |

### POST `/api/v1/admin/loans/overdue-scans`

Quét và đánh dấu các lượt mượn quá hạn

| HTTP | Mã lỗi | Tình huống | Request đã gọi | Xác thực | Phản hồi (rút gọn) |
|---|---|---|---|---|---|
| 200 | — | Có một lượt quá hạn | `POST /api/v1/admin/loans/overdue-scans` | token ADMIN | `{"updated": 1}` |
| 401 | UNAUTHORIZED | Không gửi token | `POST /api/v1/admin/loans/overdue-scans` | không gửi token | `{"status": 401, "code": "UNAUTHORIZED", "message": "not authenticated or invalid token", "timestamp": "2026-12-06T16:06:50.306618600Z"}` |
| 403 | ACCOUNT_DISABLED | Tài khoản đã bị khóa | `POST /api/v1/admin/loans/overdue-scans` | token tài khoản bị khóa | `{"status": 403, "code": "ACCOUNT_DISABLED", "message": "account is disabled", "timestamp": "2026-12-06T16:06:50.325003700Z"}` |
| 403 | FORBIDDEN | Token không có quyền ADMIN | `POST /api/v1/admin/loans/overdue-scans` | token bạn đọc | `{"status": 403, "code": "FORBIDDEN", "message": "access denied", "timestamp": "2026-12-06T16:06:50.340411300Z"}` |

### GET `/api/v1/admin/users/{userId}/loans`

Lịch sử mượn của một người dùng

| HTTP | Mã lỗi | Tình huống | Request đã gọi | Xác thực | Phản hồi (rút gọn) |
|---|---|---|---|---|---|
| 200 | — | Lịch sử mượn | `GET /api/v1/admin/users/b05f0dac-6f68-4143-a5dd-057cdd526355/loans` | token ADMIN | `{"content": [{"id": "3e8f07ac-58ac-4b47-acae-aee5bfe64242", "bookId": "39c8a8f0-85f7-4b4a-9b6a-d07996f26ebb", "bookTitle": "Kiến trúc SOA 5282ae (tái …` |
| 400 | VALIDATION_FAILED | userId không phải UUID | `GET /api/v1/admin/users/abc/loans` | token ADMIN | `{"status": 400, "code": "VALIDATION_FAILED", "message": "invalid request data", "timestamp": "2026-12-06T16:06:50.403173500Z", "fieldErrors": {"userId…` |
| 401 | UNAUTHORIZED | Không gửi token | `GET /api/v1/admin/users/b05f0dac-6f68-4143-a5dd-057cdd526355/loans` | không gửi token | `{"status": 401, "code": "UNAUTHORIZED", "message": "not authenticated or invalid token", "timestamp": "2026-12-06T16:06:50.352426100Z"}` |
| 403 | ACCOUNT_DISABLED | Tài khoản đã bị khóa | `GET /api/v1/admin/users/b05f0dac-6f68-4143-a5dd-057cdd526355/loans` | token tài khoản bị khóa | `{"status": 403, "code": "ACCOUNT_DISABLED", "message": "account is disabled", "timestamp": "2026-12-06T16:06:50.373174800Z"}` |
| 403 | FORBIDDEN | Token không có quyền ADMIN | `GET /api/v1/admin/users/b05f0dac-6f68-4143-a5dd-057cdd526355/loans` | token bạn đọc | `{"status": 403, "code": "FORBIDDEN", "message": "access denied", "timestamp": "2026-12-06T16:06:50.377077Z"}` |

## Quản trị — Người dùng

### GET `/api/v1/admin/users`

Tìm kiếm người dùng (lọc trạng thái, vai trò)

| HTTP | Mã lỗi | Tình huống | Request đã gọi | Xác thực | Phản hồi (rút gọn) |
|---|---|---|---|---|---|
| 200 | — | Tìm bạn đọc | `GET /api/v1/admin/users?q=5282ae&role=USER` | token ADMIN | `{"content": [{"id": "b05f0dac-6f68-4143-a5dd-057cdd526355", "email": "reader-5282ae@example.com", "fullName": "Nguyễn Văn Đọc", "role": "USER", "statu…` |
| 400 | VALIDATION_FAILED | status không hợp lệ | `GET /api/v1/admin/users?status=abc` | token ADMIN | `{"status": 400, "code": "VALIDATION_FAILED", "message": "invalid request data", "timestamp": "2026-12-06T16:06:50.478243400Z", "fieldErrors": {"status…` |
| 401 | UNAUTHORIZED | Không gửi token | `GET /api/v1/admin/users` | không gửi token | `{"status": 401, "code": "UNAUTHORIZED", "message": "not authenticated or invalid token", "timestamp": "2026-12-06T16:06:50.428236400Z"}` |
| 403 | ACCOUNT_DISABLED | Tài khoản đã bị khóa | `GET /api/v1/admin/users` | token tài khoản bị khóa | `{"status": 403, "code": "ACCOUNT_DISABLED", "message": "account is disabled", "timestamp": "2026-12-06T16:06:50.447321300Z"}` |
| 403 | FORBIDDEN | Token không có quyền ADMIN | `GET /api/v1/admin/users` | token bạn đọc | `{"status": 403, "code": "FORBIDDEN", "message": "access denied", "timestamp": "2026-12-06T16:06:50.461841300Z"}` |

### GET `/api/v1/admin/users/{userId}`

Chi tiết người dùng

| HTTP | Mã lỗi | Tình huống | Request đã gọi | Xác thực | Phản hồi (rút gọn) |
|---|---|---|---|---|---|
| 200 | — | Người dùng tồn tại | `GET /api/v1/admin/users/b05f0dac-6f68-4143-a5dd-057cdd526355` | token ADMIN | `{"id": "b05f0dac-6f68-4143-a5dd-057cdd526355", "email": "reader-5282ae@example.com", "fullName": "Nguyễn Văn Đọc", "role": "USER", "status": "ACTIVE",…` |
| 400 | VALIDATION_FAILED | userId không phải UUID | `GET /api/v1/admin/users/abc` | token ADMIN | `{"status": 400, "code": "VALIDATION_FAILED", "message": "invalid request data", "timestamp": "2026-12-06T16:06:50.527896200Z", "fieldErrors": {"userId…` |
| 401 | UNAUTHORIZED | Không gửi token | `GET /api/v1/admin/users/b05f0dac-6f68-4143-a5dd-057cdd526355` | không gửi token | `{"status": 401, "code": "UNAUTHORIZED", "message": "not authenticated or invalid token", "timestamp": "2026-12-06T16:06:50.490903500Z"}` |
| 403 | ACCOUNT_DISABLED | Tài khoản đã bị khóa | `GET /api/v1/admin/users/b05f0dac-6f68-4143-a5dd-057cdd526355` | token tài khoản bị khóa | `{"status": 403, "code": "ACCOUNT_DISABLED", "message": "account is disabled", "timestamp": "2026-12-06T16:06:50.508755900Z"}` |
| 403 | FORBIDDEN | Token không có quyền ADMIN | `GET /api/v1/admin/users/b05f0dac-6f68-4143-a5dd-057cdd526355` | token bạn đọc | `{"status": 403, "code": "FORBIDDEN", "message": "access denied", "timestamp": "2026-12-06T16:06:50.524100100Z"}` |
| 404 | USER_NOT_FOUND | Người dùng không tồn tại | `GET /api/v1/admin/users/00000000-0000-0000-0000-000000000000` | token ADMIN | `{"status": 404, "code": "USER_NOT_FOUND", "message": "user not found", "timestamp": "2026-12-06T16:06:47.582686600Z"}` |

### PATCH `/api/v1/admin/users/{userId}`

Khóa/mở khóa tài khoản hoặc đổi vai trò

| HTTP | Mã lỗi | Tình huống | Request đã gọi | Xác thực | Phản hồi (rút gọn) |
|---|---|---|---|---|---|
| 200 | — | Khóa tài khoản | `PATCH /api/v1/admin/users/b7d4d55d-60bd-4ea0-a4e1-63fab1f6b28d` | token ADMIN | `{"id": "b7d4d55d-60bd-4ea0-a4e1-63fab1f6b28d", "email": "banned-5282ae@example.com", "fullName": "Người dùng banned", "role": "USER", "status": "SUSPE…` |
| 400 | VALIDATION_FAILED | Không gửi trường nào | `PATCH /api/v1/admin/users/4b76534f-5f84-4a8e-9315-59cd526ed651` | token ADMIN | `{"status": 400, "code": "VALIDATION_FAILED", "message": "invalid request data", "timestamp": "2026-12-06T16:06:47.673004300Z"}` |
| 401 | UNAUTHORIZED | Không gửi token | `PATCH /api/v1/admin/users/b05f0dac-6f68-4143-a5dd-057cdd526355` | không gửi token | `{"status": 401, "code": "UNAUTHORIZED", "message": "not authenticated or invalid token", "timestamp": "2026-12-06T16:06:50.529523600Z"}` |
| 403 | ACCOUNT_DISABLED | Tài khoản đã bị khóa | `PATCH /api/v1/admin/users/b05f0dac-6f68-4143-a5dd-057cdd526355` | token tài khoản bị khóa | `{"status": 403, "code": "ACCOUNT_DISABLED", "message": "account is disabled", "timestamp": "2026-12-06T16:06:50.556844700Z"}` |
| 403 | ADMIN_HIERARCHY_FORBIDDEN | chưa tái hiện được | — | — | — |
| 403 | FORBIDDEN | Token không có quyền ADMIN | `PATCH /api/v1/admin/users/b05f0dac-6f68-4143-a5dd-057cdd526355` | token bạn đọc | `{"status": 403, "code": "FORBIDDEN", "message": "access denied", "timestamp": "2026-12-06T16:06:50.585958Z"}` |
| 404 | USER_NOT_FOUND | Người dùng không tồn tại | `PATCH /api/v1/admin/users/00000000-0000-0000-0000-000000000000` | token ADMIN | `{"status": 404, "code": "USER_NOT_FOUND", "message": "user not found", "timestamp": "2026-12-06T16:06:47.891817200Z"}` |
| 422 | CANNOT_DEMOTE_LAST_ACTIVE_ADMIN | chưa tái hiện được | — | — | — |
| 422 | CANNOT_DEMOTE_SELF | Tự hạ quyền chính mình | `PATCH /api/v1/admin/users/f6293a1b-86b2-4019-bfe0-77a988a2afcd` | token ADMIN | `{"status": 422, "code": "CANNOT_DEMOTE_SELF", "message": "admins cannot demote their own account", "timestamp": "2026-12-06T16:06:47.642976700Z"}` |
| 422 | CANNOT_SUSPEND_LAST_ACTIVE_ADMIN | chưa tái hiện được | — | — | — |
| 422 | CANNOT_SUSPEND_SELF | Tự khóa chính mình | `PATCH /api/v1/admin/users/f6293a1b-86b2-4019-bfe0-77a988a2afcd` | token ADMIN | `{"status": 422, "code": "CANNOT_SUSPEND_SELF", "message": "admins cannot suspend their own account", "timestamp": "2026-12-06T16:06:47.613148200Z"}` |

## Quản trị — Thống kê

### GET `/api/v1/admin/stats/overview`

Số liệu tổng quan bảng điều khiển

| HTTP | Mã lỗi | Tình huống | Request đã gọi | Xác thực | Phản hồi (rút gọn) |
|---|---|---|---|---|---|
| 200 | — | Số liệu tổng quan | `GET /api/v1/admin/stats/overview` | token ADMIN | `{"totalUsers": 18, "totalAdmins": 3, "activeBooks": 6, "totalCopies": 18, "availableCopies": 15, "loansByStatus": {"ACTIVE": 0, "PENDING_RETURN": 0, "…` |
| 401 | UNAUTHORIZED | Không gửi token | `GET /api/v1/admin/stats/overview` | không gửi token | `{"status": 401, "code": "UNAUTHORIZED", "message": "not authenticated or invalid token", "timestamp": "2026-12-06T16:06:50.630934200Z"}` |
| 403 | ACCOUNT_DISABLED | Tài khoản đã bị khóa | `GET /api/v1/admin/stats/overview` | token tài khoản bị khóa | `{"status": 403, "code": "ACCOUNT_DISABLED", "message": "account is disabled", "timestamp": "2026-12-06T16:06:50.650141600Z"}` |
| 403 | FORBIDDEN | Token không có quyền ADMIN | `GET /api/v1/admin/stats/overview` | token bạn đọc | `{"status": 403, "code": "FORBIDDEN", "message": "access denied", "timestamp": "2026-12-06T16:06:50.664248500Z"}` |

## Quản trị — Canary

### GET `/api/v1/admin/canary-tokens`

Danh sách canary token (lọc, phân trang)

| HTTP | Mã lỗi | Tình huống | Request đã gọi | Xác thực | Phản hồi (rút gọn) |
|---|---|---|---|---|---|
| 200 | — | Lọc token còn hạn của sách | `GET /api/v1/admin/canary-tokens?status=ACTIVE&bookId=39c8a8f0-85f7-4b4a-9b6a-d07996f26ebb` | token ADMIN | `{"content": [{"id": "2893194f-537c-4a98-996c-8f61c52a076a", "tokenPrefix": "cnr_qsU_AH", "book": {"id": "39c8a8f0-85f7-4b4a-9b6a-d07996f26ebb", "title…` |
| 400 | VALIDATION_FAILED | bookId không hợp lệ | `GET /api/v1/admin/canary-tokens?bookId=abc` | token ADMIN | `{"status": 400, "code": "VALIDATION_FAILED", "message": "invalid request data", "timestamp": "2026-12-06T16:06:50.727768900Z", "fieldErrors": {"bookId…` |
| 401 | UNAUTHORIZED | Không gửi token | `GET /api/v1/admin/canary-tokens` | không gửi token | `{"status": 401, "code": "UNAUTHORIZED", "message": "not authenticated or invalid token", "timestamp": "2026-12-06T16:06:50.677890100Z"}` |
| 403 | ACCOUNT_DISABLED | Tài khoản đã bị khóa | `GET /api/v1/admin/canary-tokens` | token tài khoản bị khóa | `{"status": 403, "code": "ACCOUNT_DISABLED", "message": "account is disabled", "timestamp": "2026-12-06T16:06:50.696545500Z"}` |
| 403 | FORBIDDEN | Token không có quyền ADMIN | `GET /api/v1/admin/canary-tokens` | token bạn đọc | `{"status": 403, "code": "FORBIDDEN", "message": "access denied", "timestamp": "2026-12-06T16:06:50.711728600Z"}` |

### GET `/api/v1/admin/canary-tokens/groups`

Token gom nhóm theo người đọc và sách

| HTTP | Mã lỗi | Tình huống | Request đã gọi | Xác thực | Phản hồi (rút gọn) |
|---|---|---|---|---|---|
| 200 | — | Gom theo người đọc và sách | `GET /api/v1/admin/canary-tokens/groups` | token ADMIN | `{"content": [{"book": {"id": "15f6b177-b0d0-4da1-b931-8f5206388d32", "title": "Kiến trúc SOA 3751e4 (tái bản)"}, "user": {"id": "dde85bd2-8254-4614-ab…` |
| 400 | VALIDATION_FAILED | bookId không hợp lệ | `GET /api/v1/admin/canary-tokens/groups?bookId=abc` | token ADMIN | `{"status": 400, "code": "VALIDATION_FAILED", "message": "invalid request data", "timestamp": "2026-12-06T16:06:50.790006500Z", "fieldErrors": {"bookId…` |
| 401 | UNAUTHORIZED | Không gửi token | `GET /api/v1/admin/canary-tokens/groups` | không gửi token | `{"status": 401, "code": "UNAUTHORIZED", "message": "not authenticated or invalid token", "timestamp": "2026-12-06T16:06:50.740376400Z"}` |
| 403 | ACCOUNT_DISABLED | Tài khoản đã bị khóa | `GET /api/v1/admin/canary-tokens/groups` | token tài khoản bị khóa | `{"status": 403, "code": "ACCOUNT_DISABLED", "message": "account is disabled", "timestamp": "2026-12-06T16:06:50.760166900Z"}` |
| 403 | FORBIDDEN | Token không có quyền ADMIN | `GET /api/v1/admin/canary-tokens/groups` | token bạn đọc | `{"status": 403, "code": "FORBIDDEN", "message": "access denied", "timestamp": "2026-12-06T16:06:50.774508700Z"}` |

### GET `/api/v1/admin/canary-tokens/{tokenId}`

Chi tiết canary token và cờ rủi ro

| HTTP | Mã lỗi | Tình huống | Request đã gọi | Xác thực | Phản hồi (rút gọn) |
|---|---|---|---|---|---|
| 200 | — | Token tồn tại | `GET /api/v1/admin/canary-tokens/2893194f-537c-4a98-996c-8f61c52a076a` | token ADMIN | `{"summary": {"id": "2893194f-537c-4a98-996c-8f61c52a076a", "tokenPrefix": "cnr_qsU_AH", "book": {"id": "39c8a8f0-85f7-4b4a-9b6a-d07996f26ebb", "title"…` |
| 400 | VALIDATION_FAILED | tokenId không phải UUID | `GET /api/v1/admin/canary-tokens/abc` | token ADMIN | `{"status": 400, "code": "VALIDATION_FAILED", "message": "invalid request data", "timestamp": "2026-12-06T16:06:50.852828600Z", "fieldErrors": {"tokenI…` |
| 401 | UNAUTHORIZED | Không gửi token | `GET /api/v1/admin/canary-tokens/2893194f-537c-4a98-996c-8f61c52a076a` | không gửi token | `{"status": 401, "code": "UNAUTHORIZED", "message": "not authenticated or invalid token", "timestamp": "2026-12-06T16:06:50.792223600Z"}` |
| 403 | ACCOUNT_DISABLED | Tài khoản đã bị khóa | `GET /api/v1/admin/canary-tokens/2893194f-537c-4a98-996c-8f61c52a076a` | token tài khoản bị khóa | `{"status": 403, "code": "ACCOUNT_DISABLED", "message": "account is disabled", "timestamp": "2026-12-06T16:06:50.821219300Z"}` |
| 403 | FORBIDDEN | Token không có quyền ADMIN | `GET /api/v1/admin/canary-tokens/2893194f-537c-4a98-996c-8f61c52a076a` | token bạn đọc | `{"status": 403, "code": "FORBIDDEN", "message": "access denied", "timestamp": "2026-12-06T16:06:50.836776100Z"}` |
| 404 | CANARY_TOKEN_NOT_FOUND | Token không tồn tại | `GET /api/v1/admin/canary-tokens/00000000-0000-0000-0000-000000000000` | token ADMIN | `{"status": 404, "code": "CANARY_TOKEN_NOT_FOUND", "message": "reading link not found", "timestamp": "2026-12-06T16:06:41.952124200Z"}` |

### PATCH `/api/v1/admin/canary-tokens/{tokenId}`

Thu hồi một canary token

| HTTP | Mã lỗi | Tình huống | Request đã gọi | Xác thực | Phản hồi (rút gọn) |
|---|---|---|---|---|---|
| 200 | — | Thu hồi token | `PATCH /api/v1/admin/canary-tokens/2893194f-537c-4a98-996c-8f61c52a076a` | token ADMIN | `{"summary": {"id": "2893194f-537c-4a98-996c-8f61c52a076a", "tokenPrefix": "cnr_qsU_AH", "book": {"id": "39c8a8f0-85f7-4b4a-9b6a-d07996f26ebb", "title"…` |
| 400 | VALIDATION_FAILED | Trạng thái khác REVOKED | `PATCH /api/v1/admin/canary-tokens/2893194f-537c-4a98-996c-8f61c52a076a` | token ADMIN | `{"status": 400, "code": "VALIDATION_FAILED", "message": "invalid request data", "timestamp": "2026-12-06T16:06:42.049452200Z", "fieldErrors": {"status…` |
| 401 | UNAUTHORIZED | Không gửi token | `PATCH /api/v1/admin/canary-tokens/2893194f-537c-4a98-996c-8f61c52a076a` | không gửi token | `{"status": 401, "code": "UNAUTHORIZED", "message": "not authenticated or invalid token", "timestamp": "2026-12-06T16:06:50.865095900Z"}` |
| 403 | ACCOUNT_DISABLED | Tài khoản đã bị khóa | `PATCH /api/v1/admin/canary-tokens/2893194f-537c-4a98-996c-8f61c52a076a` | token tài khoản bị khóa | `{"status": 403, "code": "ACCOUNT_DISABLED", "message": "account is disabled", "timestamp": "2026-12-06T16:06:50.883303800Z"}` |
| 403 | FORBIDDEN | Token không có quyền ADMIN | `PATCH /api/v1/admin/canary-tokens/2893194f-537c-4a98-996c-8f61c52a076a` | token bạn đọc | `{"status": 403, "code": "FORBIDDEN", "message": "access denied", "timestamp": "2026-12-06T16:06:50.898722300Z"}` |
| 404 | CANARY_TOKEN_NOT_FOUND | Token không tồn tại | `PATCH /api/v1/admin/canary-tokens/00000000-0000-0000-0000-000000000000` | token ADMIN | `{"status": 404, "code": "CANARY_TOKEN_NOT_FOUND", "message": "reading link not found", "timestamp": "2026-12-06T16:06:42.044529900Z"}` |

### GET `/api/v1/admin/canary-tokens/{tokenId}/accesses`

Lịch sử truy cập của token

| HTTP | Mã lỗi | Tình huống | Request đã gọi | Xác thực | Phản hồi (rút gọn) |
|---|---|---|---|---|---|
| 200 | — | Token đã được đọc | `GET /api/v1/admin/canary-tokens/2893194f-537c-4a98-996c-8f61c52a076a/accesses` | token ADMIN | `{"content": [{"id": 256, "accessedAt": "2026-12-06T16:06:41.645731Z", "ipHash": "ce7099dac5b4b73bb777dc8f53fd2b5a72e8bfc3c889c051ebed77c51e935b9a", "u…` |
| 400 | VALIDATION_FAILED | tokenId không phải UUID | `GET /api/v1/admin/canary-tokens/abc/accesses` | token ADMIN | `{"status": 400, "code": "VALIDATION_FAILED", "message": "invalid request data", "timestamp": "2026-12-06T16:06:50.992214700Z", "fieldErrors": {"tokenI…` |
| 401 | UNAUTHORIZED | Không gửi token | `GET /api/v1/admin/canary-tokens/2893194f-537c-4a98-996c-8f61c52a076a/accesses` | không gửi token | `{"status": 401, "code": "UNAUTHORIZED", "message": "not authenticated or invalid token", "timestamp": "2026-12-06T16:06:50.931478900Z"}` |
| 403 | ACCOUNT_DISABLED | Tài khoản đã bị khóa | `GET /api/v1/admin/canary-tokens/2893194f-537c-4a98-996c-8f61c52a076a/accesses` | token tài khoản bị khóa | `{"status": 403, "code": "ACCOUNT_DISABLED", "message": "account is disabled", "timestamp": "2026-12-06T16:06:50.961069500Z"}` |
| 403 | FORBIDDEN | Token không có quyền ADMIN | `GET /api/v1/admin/canary-tokens/2893194f-537c-4a98-996c-8f61c52a076a/accesses` | token bạn đọc | `{"status": 403, "code": "FORBIDDEN", "message": "access denied", "timestamp": "2026-12-06T16:06:50.976698Z"}` |
| 404 | CANARY_TOKEN_NOT_FOUND | Token không tồn tại | `GET /api/v1/admin/canary-tokens/00000000-0000-0000-0000-000000000000/accesses` | token ADMIN | `{"status": 404, "code": "CANARY_TOKEN_NOT_FOUND", "message": "reading link not found", "timestamp": "2026-12-06T16:06:41.983105200Z"}` |

### GET `/api/v1/admin/canary-tokens/{tokenId}/events`

Dòng thời gian sự kiện đọc của token

| HTTP | Mã lỗi | Tình huống | Request đã gọi | Xác thực | Phản hồi (rút gọn) |
|---|---|---|---|---|---|
| 200 | — | Token có sự kiện | `GET /api/v1/admin/canary-tokens/2893194f-537c-4a98-996c-8f61c52a076a/events` | token ADMIN | `{"content": [{"id": 3, "occurredAt": "2026-12-06T16:06:41.703054Z", "event": "OPEN", "detail": "mở trình đọc", "ipAddress": "127.0.0.1"}], "empty": fa…` |
| 400 | VALIDATION_FAILED | tokenId không phải UUID | `GET /api/v1/admin/canary-tokens/abc/events` | token ADMIN | `{"status": 400, "code": "VALIDATION_FAILED", "message": "invalid request data", "timestamp": "2026-12-06T16:06:51.054170300Z", "fieldErrors": {"tokenI…` |
| 401 | UNAUTHORIZED | Không gửi token | `GET /api/v1/admin/canary-tokens/2893194f-537c-4a98-996c-8f61c52a076a/events` | không gửi token | `{"status": 401, "code": "UNAUTHORIZED", "message": "not authenticated or invalid token", "timestamp": "2026-12-06T16:06:51.003939800Z"}` |
| 403 | ACCOUNT_DISABLED | Tài khoản đã bị khóa | `GET /api/v1/admin/canary-tokens/2893194f-537c-4a98-996c-8f61c52a076a/events` | token tài khoản bị khóa | `{"status": 403, "code": "ACCOUNT_DISABLED", "message": "account is disabled", "timestamp": "2026-12-06T16:06:51.021480200Z"}` |
| 403 | FORBIDDEN | Token không có quyền ADMIN | `GET /api/v1/admin/canary-tokens/2893194f-537c-4a98-996c-8f61c52a076a/events` | token bạn đọc | `{"status": 403, "code": "FORBIDDEN", "message": "access denied", "timestamp": "2026-12-06T16:06:51.037371200Z"}` |
| 404 | CANARY_TOKEN_NOT_FOUND | Token không tồn tại | `GET /api/v1/admin/canary-tokens/00000000-0000-0000-0000-000000000000/events` | token ADMIN | `{"status": 404, "code": "CANARY_TOKEN_NOT_FOUND", "message": "reading link not found", "timestamp": "2026-12-06T16:06:42.014190600Z"}` |

### GET `/api/v1/admin/canary-tokens/matches`

Tra cứu theo token, URL hoặc tiền tố

| HTTP | Mã lỗi | Tình huống | Request đã gọi | Xác thực | Phản hồi (rút gọn) |
|---|---|---|---|---|---|
| 200 | — | Tra theo token đầy đủ | `GET /api/v1/admin/canary-tokens/matches?value=<canary-token>` | token ADMIN | `{"matched": true, "matchType": "TOKEN", "tokens": [{"id": "2893194f-537c-4a98-996c-8f61c52a076a", "tokenPrefix": "cnr_qsU_AH", "book": {"id": "39c8a8f…` |
| 400 | VALIDATION_FAILED | Tiền tố ngắn hơn 6 ký tự | `GET /api/v1/admin/canary-tokens/matches?value=ab` | token ADMIN | `{"status": 400, "code": "VALIDATION_FAILED", "message": "invalid request data", "timestamp": "2026-12-06T16:06:41.918912900Z"}` |
| 401 | UNAUTHORIZED | Không gửi token | `GET /api/v1/admin/canary-tokens/matches` | không gửi token | `{"status": 401, "code": "UNAUTHORIZED", "message": "not authenticated or invalid token", "timestamp": "2026-12-06T16:06:51.056386300Z"}` |
| 403 | ACCOUNT_DISABLED | Tài khoản đã bị khóa | `GET /api/v1/admin/canary-tokens/matches` | token tài khoản bị khóa | `{"status": 403, "code": "ACCOUNT_DISABLED", "message": "account is disabled", "timestamp": "2026-12-06T16:06:51.060807100Z"}` |
| 403 | FORBIDDEN | Token không có quyền ADMIN | `GET /api/v1/admin/canary-tokens/matches` | token bạn đọc | `{"status": 403, "code": "FORBIDDEN", "message": "access denied", "timestamp": "2026-12-06T16:06:51.068116900Z"}` |

### POST `/api/v1/admin/canary-token-revocations`

Thu hồi mọi token của một người dùng

| HTTP | Mã lỗi | Tình huống | Request đã gọi | Xác thực | Phản hồi (rút gọn) |
|---|---|---|---|---|---|
| 200 | — | Thu hồi mọi token của bạn đọc | `POST /api/v1/admin/canary-token-revocations` | token ADMIN | `{"revoked": 4}` |
| 400 | VALIDATION_FAILED | Thiếu trường bắt buộc | `POST /api/v1/admin/canary-token-revocations` | token ADMIN | `{"status": 400, "code": "VALIDATION_FAILED", "message": "invalid request data", "timestamp": "2026-12-06T16:06:51.098723300Z", "fieldErrors": {"userId…` |
| 401 | UNAUTHORIZED | Không gửi token | `POST /api/v1/admin/canary-token-revocations` | không gửi token | `{"status": 401, "code": "UNAUTHORIZED", "message": "not authenticated or invalid token", "timestamp": "2026-12-06T16:06:51.071411400Z"}` |
| 403 | ACCOUNT_DISABLED | Tài khoản đã bị khóa | `POST /api/v1/admin/canary-token-revocations` | token tài khoản bị khóa | `{"status": 403, "code": "ACCOUNT_DISABLED", "message": "account is disabled", "timestamp": "2026-12-06T16:06:51.081043300Z"}` |
| 403 | FORBIDDEN | Token không có quyền ADMIN | `POST /api/v1/admin/canary-token-revocations` | token bạn đọc | `{"status": 403, "code": "FORBIDDEN", "message": "access denied", "timestamp": "2026-12-06T16:06:51.090346100Z"}` |

## Quản trị — Sự kiện bảo mật

### GET `/api/v1/admin/security-events`

Danh sách sự kiện bảo mật (lọc, phân trang)

| HTTP | Mã lỗi | Tình huống | Request đã gọi | Xác thực | Phản hồi (rút gọn) |
|---|---|---|---|---|---|
| 200 | — | Lọc theo mức độ và người dùng | `GET /api/v1/admin/security-events?severity=MEDIUM&userId=b05f0dac-6f68-4143-a5dd-057cdd526355` | token ADMIN | `{"content": [{"id": "0f1ab181-2513-4a65-8bf4-702e5ccd161b", "userId": "b05f0dac-6f68-4143-a5dd-057cdd526355", "userEmail": "reader-5282ae@example.com"…` |
| 400 | VALIDATION_FAILED | eventType không hợp lệ | `GET /api/v1/admin/security-events?eventType=abc` | token ADMIN | `{"status": 400, "code": "VALIDATION_FAILED", "message": "invalid request data", "timestamp": "2026-12-06T16:06:51.159966Z", "fieldErrors": {"eventType…` |
| 401 | UNAUTHORIZED | Không gửi token | `GET /api/v1/admin/security-events` | không gửi token | `{"status": 401, "code": "UNAUTHORIZED", "message": "not authenticated or invalid token", "timestamp": "2026-12-06T16:06:51.102519900Z"}` |
| 403 | ACCOUNT_DISABLED | Tài khoản đã bị khóa | `GET /api/v1/admin/security-events` | token tài khoản bị khóa | `{"status": 403, "code": "ACCOUNT_DISABLED", "message": "account is disabled", "timestamp": "2026-12-06T16:06:51.109566800Z"}` |
| 403 | FORBIDDEN | Token không có quyền ADMIN | `GET /api/v1/admin/security-events` | token bạn đọc | `{"status": 403, "code": "FORBIDDEN", "message": "access denied", "timestamp": "2026-12-06T16:06:51.129302800Z"}` |

## Quản trị — Kiểm duyệt đánh giá

### GET `/api/v1/admin/reviews`

Danh sách toàn bộ đánh giá

| HTTP | Mã lỗi | Tình huống | Request đã gọi | Xác thực | Phản hồi (rút gọn) |
|---|---|---|---|---|---|
| 200 | — | Danh sách đánh giá | `GET /api/v1/admin/reviews` | token ADMIN | `{"content": [{"id": "6ff8fae9-4134-4844-a7c6-5f060bb336fa", "bookId": "39c8a8f0-85f7-4b4a-9b6a-d07996f26ebb", "userId": "b05f0dac-6f68-4143-a5dd-057cd…` |
| 401 | UNAUTHORIZED | Không gửi token | `GET /api/v1/admin/reviews` | không gửi token | `{"status": 401, "code": "UNAUTHORIZED", "message": "not authenticated or invalid token", "timestamp": "2026-12-06T16:06:51.162687300Z"}` |
| 403 | ACCOUNT_DISABLED | Tài khoản đã bị khóa | `GET /api/v1/admin/reviews` | token tài khoản bị khóa | `{"status": 403, "code": "ACCOUNT_DISABLED", "message": "account is disabled", "timestamp": "2026-12-06T16:06:51.168797200Z"}` |
| 403 | FORBIDDEN | Token không có quyền ADMIN | `GET /api/v1/admin/reviews` | token bạn đọc | `{"status": 403, "code": "FORBIDDEN", "message": "access denied", "timestamp": "2026-12-06T16:06:51.190516300Z"}` |

### PATCH `/api/v1/admin/reviews/{reviewId}`

Ẩn hoặc khôi phục đánh giá

| HTTP | Mã lỗi | Tình huống | Request đã gọi | Xác thực | Phản hồi (rút gọn) |
|---|---|---|---|---|---|
| 204 | — | Ẩn đánh giá | `PATCH /api/v1/admin/reviews/6ff8fae9-4134-4844-a7c6-5f060bb336fa` | token ADMIN | `(không có body)` |
| 204 | — | Ẩn đánh giá | `PATCH /api/v1/admin/reviews/6ff8fae9-4134-4844-a7c6-5f060bb336fa` | token ADMIN | `(không có body)` |
| 400 | VALIDATION_FAILED | Trạng thái không đổi được bằng tay | `PATCH /api/v1/admin/reviews/6ff8fae9-4134-4844-a7c6-5f060bb336fa` | token ADMIN | `{"status": 400, "code": "VALIDATION_FAILED", "message": "invalid request data", "timestamp": "2026-12-06T16:06:47.272209Z"}` |
| 401 | UNAUTHORIZED | Không gửi token | `PATCH /api/v1/admin/reviews/00000000-0000-0000-0000-000000000000` | không gửi token | `{"status": 401, "code": "UNAUTHORIZED", "message": "not authenticated or invalid token", "timestamp": "2026-12-06T16:06:51.217390800Z"}` |
| 403 | ACCOUNT_DISABLED | Tài khoản đã bị khóa | `PATCH /api/v1/admin/reviews/00000000-0000-0000-0000-000000000000` | token tài khoản bị khóa | `{"status": 403, "code": "ACCOUNT_DISABLED", "message": "account is disabled", "timestamp": "2026-12-06T16:06:51.229252500Z"}` |
| 403 | FORBIDDEN | Token không có quyền ADMIN | `PATCH /api/v1/admin/reviews/00000000-0000-0000-0000-000000000000` | token bạn đọc | `{"status": 403, "code": "FORBIDDEN", "message": "access denied", "timestamp": "2026-12-06T16:06:51.238563800Z"}` |
| 404 | REVIEW_NOT_FOUND | Đánh giá không tồn tại | `PATCH /api/v1/admin/reviews/00000000-0000-0000-0000-000000000000` | token ADMIN | `{"status": 404, "code": "REVIEW_NOT_FOUND", "message": "Review not found: 00000000-0000-0000-0000-000000000000", "timestamp": "2026-12-06T16:06:47.367…` |

### DELETE `/api/v1/admin/reviews/{reviewId}`

Xóa đánh giá

| HTTP | Mã lỗi | Tình huống | Request đã gọi | Xác thực | Phản hồi (rút gọn) |
|---|---|---|---|---|---|
| 204 | — | Admin xóa | `DELETE /api/v1/admin/reviews/5b1b892b-fed1-469e-a86e-50cc5493873b` | token ADMIN | `(không có body)` |
| 204 | — | Admin xóa | `DELETE /api/v1/admin/reviews/5b1b892b-fed1-469e-a86e-50cc5493873b` | token ADMIN | `(không có body)` |
| 400 | VALIDATION_FAILED | reviewId không phải UUID | `DELETE /api/v1/admin/reviews/abc` | token ADMIN | `{"status": 400, "code": "VALIDATION_FAILED", "message": "invalid request data", "timestamp": "2026-12-06T16:06:51.282740400Z", "fieldErrors": {"review…` |
| 401 | UNAUTHORIZED | Không gửi token | `DELETE /api/v1/admin/reviews/00000000-0000-0000-0000-000000000000` | không gửi token | `{"status": 401, "code": "UNAUTHORIZED", "message": "not authenticated or invalid token", "timestamp": "2026-12-06T16:06:51.265015700Z"}` |
| 403 | ACCOUNT_DISABLED | Tài khoản đã bị khóa | `DELETE /api/v1/admin/reviews/00000000-0000-0000-0000-000000000000` | token tài khoản bị khóa | `{"status": 403, "code": "ACCOUNT_DISABLED", "message": "account is disabled", "timestamp": "2026-12-06T16:06:51.270758600Z"}` |
| 403 | FORBIDDEN | Token không có quyền ADMIN | `DELETE /api/v1/admin/reviews/00000000-0000-0000-0000-000000000000` | token bạn đọc | `{"status": 403, "code": "FORBIDDEN", "message": "access denied", "timestamp": "2026-12-06T16:06:51.276471500Z"}` |
| 404 | REVIEW_NOT_FOUND | Đánh giá không tồn tại | `DELETE /api/v1/admin/reviews/00000000-0000-0000-0000-000000000000` | token ADMIN | `{"status": 404, "code": "REVIEW_NOT_FOUND", "message": "Review not found: 00000000-0000-0000-0000-000000000000", "timestamp": "2026-12-06T16:06:47.396…` |

## Quản trị — Điều tra rò rỉ

### POST `/api/v1/admin/leak-investigations`

Xếp hạng nghi vấn rò rỉ (Re(w) + nhận định AI)

| HTTP | Mã lỗi | Tình huống | Request đã gọi | Xác thực | Phản hồi (rút gọn) |
|---|---|---|---|---|---|
| 200 | — | chưa tái hiện được | — | — | — |
| 201 | minh_hoa | chưa tái hiện được | — | — | — |
| 400 | VALIDATION_FAILED | JSON sai cú pháp | `POST /api/v1/admin/leak-investigations` | token ADMIN | `{"status": 400, "code": "VALIDATION_FAILED", "message": "invalid request data", "timestamp": "2026-12-06T16:06:51.389979400Z"}` |
| 401 | UNAUTHORIZED | Không gửi token | `POST /api/v1/admin/leak-investigations` | không gửi token | `{"status": 401, "code": "UNAUTHORIZED", "message": "not authenticated or invalid token", "timestamp": "2026-12-06T16:06:51.309654700Z"}` |
| 403 | ACCOUNT_DISABLED | Tài khoản đã bị khóa | `POST /api/v1/admin/leak-investigations` | token tài khoản bị khóa | `{"status": 403, "code": "ACCOUNT_DISABLED", "message": "account is disabled", "timestamp": "2026-12-06T16:06:51.328596700Z"}` |
| 403 | FORBIDDEN | Token không có quyền ADMIN | `POST /api/v1/admin/leak-investigations` | token bạn đọc | `{"status": 403, "code": "FORBIDDEN", "message": "access denied", "timestamp": "2026-12-06T16:06:51.360142800Z"}` |
| 404 | CANARY_TOKEN_NOT_FOUND | chưa tái hiện được | — | — | — |
| 429 | RATE_LIMITED | chưa tái hiện được | — | — | — |
| 502 | AI_SERVICE_AUTH_FAILED | chưa tái hiện được | — | — | — |
| 502 | AI_SERVICE_ERROR | chưa tái hiện được | — | — | — |
| 503 | AI_ANALYSIS_UNAVAILABLE | chưa tái hiện được | — | — | — |
| 503 | AI_SERVICE_NOT_CONFIGURED | chưa tái hiện được | — | — | — |
| 503 | AI_SERVICE_UNREACHABLE | chưa tái hiện được | — | — | — |

### GET `/api/v1/admin/leak-investigations`

Lịch sử điều tra rò rỉ (phân trang)

| HTTP | Mã lỗi | Tình huống | Request đã gọi | Xác thực | Phản hồi (rút gọn) |
|---|---|---|---|---|---|
| 200 | — | chưa tái hiện được | — | — | — |
| 400 | VALIDATION_FAILED | bookId không hợp lệ | `GET /api/v1/admin/leak-investigations?bookId=abc` | token ADMIN | `{"status": 400, "code": "VALIDATION_FAILED", "message": "invalid request data", "timestamp": "2026-12-06T16:06:51.452427300Z", "fieldErrors": {"bookId…` |
| 401 | UNAUTHORIZED | Không gửi token | `GET /api/v1/admin/leak-investigations` | không gửi token | `{"status": 401, "code": "UNAUTHORIZED", "message": "not authenticated or invalid token", "timestamp": "2026-12-06T16:06:51.402853800Z"}` |
| 403 | ACCOUNT_DISABLED | Tài khoản đã bị khóa | `GET /api/v1/admin/leak-investigations` | token tài khoản bị khóa | `{"status": 403, "code": "ACCOUNT_DISABLED", "message": "account is disabled", "timestamp": "2026-12-06T16:06:51.421841900Z"}` |
| 403 | FORBIDDEN | Token không có quyền ADMIN | `GET /api/v1/admin/leak-investigations` | token bạn đọc | `{"status": 403, "code": "FORBIDDEN", "message": "access denied", "timestamp": "2026-12-06T16:06:51.426325400Z"}` |

### GET `/api/v1/admin/leak-investigations/{id}`

Chi tiết một lần điều tra rò rỉ

| HTTP | Mã lỗi | Tình huống | Request đã gọi | Xác thực | Phản hồi (rút gọn) |
|---|---|---|---|---|---|
| 200 | — | chưa tái hiện được | — | — | — |
| 400 | VALIDATION_FAILED | id không phải UUID | `GET /api/v1/admin/leak-investigations/abc` | token ADMIN | `{"status": 400, "code": "VALIDATION_FAILED", "message": "invalid request data", "timestamp": "2026-12-06T16:06:51.514211800Z", "fieldErrors": {"id": "…` |
| 401 | UNAUTHORIZED | Không gửi token | `GET /api/v1/admin/leak-investigations/6c993cd1-d41f-4a48-8b8e-d275655964b5` | không gửi token | `{"status": 401, "code": "UNAUTHORIZED", "message": "not authenticated or invalid token", "timestamp": "2026-12-06T16:06:51.464409Z"}` |
| 403 | ACCOUNT_DISABLED | Tài khoản đã bị khóa | `GET /api/v1/admin/leak-investigations/6c993cd1-d41f-4a48-8b8e-d275655964b5` | token tài khoản bị khóa | `{"status": 403, "code": "ACCOUNT_DISABLED", "message": "account is disabled", "timestamp": "2026-12-06T16:06:51.468826500Z"}` |
| 403 | FORBIDDEN | Token không có quyền ADMIN | `GET /api/v1/admin/leak-investigations/6c993cd1-d41f-4a48-8b8e-d275655964b5` | token bạn đọc | `{"status": 403, "code": "FORBIDDEN", "message": "access denied", "timestamp": "2026-12-06T16:06:51.498226100Z"}` |
| 404 | LEAK_INVESTIGATION_NOT_FOUND | chưa tái hiện được | — | — | — |

### POST `/api/v1/admin/watermark-readings`

Đọc chữ watermark trên ảnh rò bằng AI và tìm token khớp

| HTTP | Mã lỗi | Tình huống | Request đã gọi | Xác thực | Phản hồi (rút gọn) |
|---|---|---|---|---|---|
| 200 | — | chưa tái hiện được | — | — | — |
| 400 | VALIDATION_FAILED | chưa tái hiện được | — | — | — |
| 401 | UNAUTHORIZED | Không gửi token | `POST /api/v1/admin/watermark-readings` | không gửi token | `{"status": 401, "code": "UNAUTHORIZED", "message": "not authenticated or invalid token", "timestamp": "2026-12-06T16:06:51.527642400Z"}` |
| 403 | ACCOUNT_DISABLED | Tài khoản đã bị khóa | `POST /api/v1/admin/watermark-readings` | token tài khoản bị khóa | `{"status": 403, "code": "ACCOUNT_DISABLED", "message": "account is disabled", "timestamp": "2026-12-06T16:06:51.545844400Z"}` |
| 403 | FORBIDDEN | Token không có quyền ADMIN | `POST /api/v1/admin/watermark-readings` | token bạn đọc | `{"status": 403, "code": "FORBIDDEN", "message": "access denied", "timestamp": "2026-12-06T16:06:51.560472100Z"}` |
| 429 | RATE_LIMITED | chưa tái hiện được | — | — | — |
| 502 | AI_SERVICE_AUTH_FAILED | chưa tái hiện được | — | — | — |
| 502 | AI_SERVICE_ERROR | chưa tái hiện được | — | — | — |
| 503 | AI_ANALYSIS_UNAVAILABLE | chưa tái hiện được | — | — | — |
| 503 | AI_SERVICE_NOT_CONFIGURED | chưa tái hiện được | — | — | — |
| 503 | AI_SERVICE_UNREACHABLE | chưa tái hiện được | — | — | — |

## Đọc thử PDF

### GET `/api/v1/public/books/{bookId}/preview/source`

Sách có bản đọc thử PDF hay không

| HTTP | Mã lỗi | Tình huống | Request đã gọi | Xác thực | Phản hồi (rút gọn) |
|---|---|---|---|---|---|
| 200 | — | chưa tái hiện được | — | — | — |
| 400 | VALIDATION_FAILED | bookId không phải UUID | `GET /api/v1/public/books/abc/preview/source` | không gửi token | `{"status": 400, "code": "VALIDATION_FAILED", "message": "invalid request data", "timestamp": "2026-12-06T16:06:51.634824300Z", "fieldErrors": {"bookId…` |
| 401 | UNAUTHORIZED | Gửi kèm Bearer token không hợp lệ | `GET /api/v1/public/books/39c8a8f0-85f7-4b4a-9b6a-d07996f26ebb/preview/source` | token không hợp lệ | `{"status": 401, "code": "UNAUTHORIZED", "message": "not authenticated or invalid token", "timestamp": "2026-12-06T16:06:51.618424300Z"}` |
| 404 | BOOK_NOT_FOUND | chưa tái hiện được | — | — | — |

### POST `/api/v1/public/books/{bookId}/preview/sessions`

Bắt đầu phiên đọc thử PDF

| HTTP | Mã lỗi | Tình huống | Request đã gọi | Xác thực | Phản hồi (rút gọn) |
|---|---|---|---|---|---|
| 201 | — | chưa tái hiện được | — | — | — |
| 400 | VALIDATION_FAILED | bookId không phải UUID | `POST /api/v1/public/books/abc/preview/sessions` | không gửi token | `{"status": 400, "code": "VALIDATION_FAILED", "message": "invalid request data", "timestamp": "2026-12-06T16:06:51.666308700Z", "fieldErrors": {"bookId…` |
| 401 | UNAUTHORIZED | Gửi kèm Bearer token không hợp lệ | `POST /api/v1/public/books/39c8a8f0-85f7-4b4a-9b6a-d07996f26ebb/preview/sessions` | token không hợp lệ | `{"status": 401, "code": "UNAUTHORIZED", "message": "not authenticated or invalid token", "timestamp": "2026-12-06T16:06:51.649499500Z"}` |
| 403 | ACCOUNT_DISABLED | chưa tái hiện được | — | — | — |
| 403 | PREVIEW_QUOTA_EXHAUSTED | chưa tái hiện được | — | — | — |
| 404 | BOOK_NOT_FOUND | chưa tái hiện được | — | — | — |
| 404 | PREVIEW_UNAVAILABLE | chưa tái hiện được | — | — | — |
| 429 | RATE_LIMITED | chưa tái hiện được | — | — | — |
| 500 | PREVIEW_PDF_ERROR | chưa tái hiện được | — | — | — |

### GET `/api/v1/public/books/{bookId}/preview/pages/{pageNumber}`

Tải một trang đọc thử (ảnh PNG đã đánh dấu)

| HTTP | Mã lỗi | Tình huống | Request đã gọi | Xác thực | Phản hồi (rút gọn) |
|---|---|---|---|---|---|
| 200 | — | chưa tái hiện được | — | — | — |
| 400 | VALIDATION_FAILED | bookId không phải UUID | `GET /api/v1/public/books/abc/preview/pages/x` | không gửi token | `{"status": 400, "code": "VALIDATION_FAILED", "message": "invalid request data", "timestamp": "2026-12-06T16:06:51.697415300Z", "fieldErrors": {"bookId…` |
| 401 | UNAUTHORIZED | Gửi kèm Bearer token không hợp lệ | `GET /api/v1/public/books/39c8a8f0-85f7-4b4a-9b6a-d07996f26ebb/preview/pages/x` | token không hợp lệ | `{"status": 401, "code": "UNAUTHORIZED", "message": "not authenticated or invalid token", "timestamp": "2026-12-06T16:06:51.680559900Z"}` |
| 403 | FORBIDDEN | chưa tái hiện được | — | — | — |
| 404 | BOOK_NOT_FOUND | chưa tái hiện được | — | — | — |
| 404 | PREVIEW_PAGE_NOT_FOUND | chưa tái hiện được | — | — | — |
| 410 | PREVIEW_EXPIRED | chưa tái hiện được | — | — | — |
| 500 | PREVIEW_PDF_ERROR | chưa tái hiện được | — | — | — |

### POST `/api/v1/public/books/{bookId}/preview/events`

Ghi sự kiện trong phiên đọc thử

| HTTP | Mã lỗi | Tình huống | Request đã gọi | Xác thực | Phản hồi (rút gọn) |
|---|---|---|---|---|---|
| 204 | — | chưa tái hiện được | — | — | — |
| 400 | VALIDATION_FAILED | chưa tái hiện được | — | — | — |
| 401 | UNAUTHORIZED | Gửi kèm Bearer token không hợp lệ | `POST /api/v1/public/books/39c8a8f0-85f7-4b4a-9b6a-d07996f26ebb/preview/events` | token không hợp lệ | `{"status": 401, "code": "UNAUTHORIZED", "message": "not authenticated or invalid token", "timestamp": "2026-12-06T16:06:51.712028300Z"}` |
| 403 | FORBIDDEN | chưa tái hiện được | — | — | — |
| 410 | PREVIEW_EXPIRED | chưa tái hiện được | — | — | — |

## Báo cáo rò rỉ (bạn đọc)

### POST `/api/v1/public/complaints`

Gửi báo cáo nội dung bị rò rỉ kèm ảnh bằng chứng

| HTTP | Mã lỗi | Tình huống | Request đã gọi | Xác thực | Phản hồi (rút gọn) |
|---|---|---|---|---|---|
| 201 | — | chưa tái hiện được | — | — | — |
| 400 | COMPLAINT_IMAGE_INVALID | chưa tái hiện được | — | — | — |
| 400 | VALIDATION_FAILED | Thiếu phần kind | `POST /api/v1/public/complaints` | không gửi token | `{"status": 400, "code": "VALIDATION_FAILED", "message": "invalid request data", "timestamp": "2026-12-06T16:06:51.746337500Z", "fieldErrors": {"email"…` |
| 401 | UNAUTHORIZED | Gửi kèm Bearer token không hợp lệ | `POST /api/v1/public/complaints` | token không hợp lệ | `{"status": 401, "code": "UNAUTHORIZED", "message": "not authenticated or invalid token", "timestamp": "2026-12-06T16:06:51.728692900Z"}` |
| 413 | BOOK_FILE_TOO_LARGE | chưa tái hiện được | — | — | — |
| 429 | COMPLAINT_TOO_MANY_PENDING | chưa tái hiện được | — | — | — |
| 429 | RATE_LIMITED | chưa tái hiện được | — | — | — |

### GET `/api/v1/public/complaints/{code}`

Tra trạng thái báo cáo bằng mã và email

| HTTP | Mã lỗi | Tình huống | Request đã gọi | Xác thực | Phản hồi (rút gọn) |
|---|---|---|---|---|---|
| 200 | — | chưa tái hiện được | — | — | — |
| 400 | VALIDATION_FAILED | chưa tái hiện được | — | — | — |
| 401 | UNAUTHORIZED | Gửi kèm Bearer token không hợp lệ | `GET /api/v1/public/complaints/x` | token không hợp lệ | `{"status": 401, "code": "UNAUTHORIZED", "message": "not authenticated or invalid token", "timestamp": "2026-12-06T16:06:51.758876400Z"}` |
| 404 | COMPLAINT_NOT_FOUND | chưa tái hiện được | — | — | — |

### GET `/api/v1/users/me/complaints`

Các báo cáo rò rỉ của tôi

| HTTP | Mã lỗi | Tình huống | Request đã gọi | Xác thực | Phản hồi (rút gọn) |
|---|---|---|---|---|---|
| 200 | — | chưa tái hiện được | — | — | — |
| 401 | UNAUTHORIZED | Không gửi token | `GET /api/v1/users/me/complaints` | không gửi token | `{"status": 401, "code": "UNAUTHORIZED", "message": "not authenticated or invalid token", "timestamp": "2026-12-06T16:06:51.775089400Z"}` |
| 403 | ACCOUNT_DISABLED | Tài khoản đã bị khóa | `GET /api/v1/users/me/complaints` | token tài khoản bị khóa | `{"status": 403, "code": "ACCOUNT_DISABLED", "message": "account is disabled", "timestamp": "2026-12-06T16:06:51.794434100Z"}` |

### PATCH `/api/v1/users/me/complaints`

Đánh dấu đã xem kết quả các báo cáo

| HTTP | Mã lỗi | Tình huống | Request đã gọi | Xác thực | Phản hồi (rút gọn) |
|---|---|---|---|---|---|
| 204 | — | chưa tái hiện được | — | — | — |
| 400 | VALIDATION_FAILED | Thiếu trường bắt buộc | `PATCH /api/v1/users/me/complaints` | token bạn đọc | `{"status": 400, "code": "VALIDATION_FAILED", "message": "invalid request data", "timestamp": "2026-12-06T16:06:51.839337500Z", "fieldErrors": {"unread…` |
| 401 | UNAUTHORIZED | Không gửi token | `PATCH /api/v1/users/me/complaints` | không gửi token | `{"status": 401, "code": "UNAUTHORIZED", "message": "not authenticated or invalid token", "timestamp": "2026-12-06T16:06:51.796727900Z"}` |
| 403 | ACCOUNT_DISABLED | Tài khoản đã bị khóa | `PATCH /api/v1/users/me/complaints` | token tài khoản bị khóa | `{"status": 403, "code": "ACCOUNT_DISABLED", "message": "account is disabled", "timestamp": "2026-12-06T16:06:51.823539500Z"}` |

### GET `/api/v1/users/me/complaints/unread-count`

Số báo cáo có kết quả mới chưa xem

| HTTP | Mã lỗi | Tình huống | Request đã gọi | Xác thực | Phản hồi (rút gọn) |
|---|---|---|---|---|---|
| 200 | — | chưa tái hiện được | — | — | — |
| 401 | UNAUTHORIZED | Không gửi token | `GET /api/v1/users/me/complaints/unread-count` | không gửi token | `{"status": 401, "code": "UNAUTHORIZED", "message": "not authenticated or invalid token", "timestamp": "2026-12-06T16:06:51.851628Z"}` |
| 403 | ACCOUNT_DISABLED | Tài khoản đã bị khóa | `GET /api/v1/users/me/complaints/unread-count` | token tài khoản bị khóa | `{"status": 403, "code": "ACCOUNT_DISABLED", "message": "account is disabled", "timestamp": "2026-12-06T16:06:51.855714600Z"}` |

## Quản trị — Báo cáo rò rỉ

### GET `/api/v1/admin/complaints`

Danh sách báo cáo rò rỉ (phân trang)

| HTTP | Mã lỗi | Tình huống | Request đã gọi | Xác thực | Phản hồi (rút gọn) |
|---|---|---|---|---|---|
| 200 | — | chưa tái hiện được | — | — | — |
| 400 | VALIDATION_FAILED | chưa tái hiện được | — | — | — |
| 401 | UNAUTHORIZED | Không gửi token | `GET /api/v1/admin/complaints` | không gửi token | `{"status": 401, "code": "UNAUTHORIZED", "message": "not authenticated or invalid token", "timestamp": "2026-12-06T16:06:51.867665200Z"}` |
| 403 | ACCOUNT_DISABLED | Tài khoản đã bị khóa | `GET /api/v1/admin/complaints` | token tài khoản bị khóa | `{"status": 403, "code": "ACCOUNT_DISABLED", "message": "account is disabled", "timestamp": "2026-12-06T16:06:51.885674600Z"}` |
| 403 | FORBIDDEN | Token không có quyền ADMIN | `GET /api/v1/admin/complaints` | token bạn đọc | `{"status": 403, "code": "FORBIDDEN", "message": "access denied", "timestamp": "2026-12-06T16:06:51.889402900Z"}` |

### GET `/api/v1/admin/complaints/{id}`

Chi tiết một báo cáo rò rỉ

| HTTP | Mã lỗi | Tình huống | Request đã gọi | Xác thực | Phản hồi (rút gọn) |
|---|---|---|---|---|---|
| 200 | — | chưa tái hiện được | — | — | — |
| 400 | VALIDATION_FAILED | id không phải UUID | `GET /api/v1/admin/complaints/abc` | token ADMIN | `{"status": 400, "code": "VALIDATION_FAILED", "message": "invalid request data", "timestamp": "2026-12-06T16:06:51.964941600Z", "fieldErrors": {"id": "…` |
| 401 | UNAUTHORIZED | Không gửi token | `GET /api/v1/admin/complaints/6c993cd1-d41f-4a48-8b8e-d275655964b5` | không gửi token | `{"status": 401, "code": "UNAUTHORIZED", "message": "not authenticated or invalid token", "timestamp": "2026-12-06T16:06:51.914067600Z"}` |
| 403 | ACCOUNT_DISABLED | Tài khoản đã bị khóa | `GET /api/v1/admin/complaints/6c993cd1-d41f-4a48-8b8e-d275655964b5` | token tài khoản bị khóa | `{"status": 403, "code": "ACCOUNT_DISABLED", "message": "account is disabled", "timestamp": "2026-12-06T16:06:51.934361100Z"}` |
| 403 | FORBIDDEN | Token không có quyền ADMIN | `GET /api/v1/admin/complaints/6c993cd1-d41f-4a48-8b8e-d275655964b5` | token bạn đọc | `{"status": 403, "code": "FORBIDDEN", "message": "access denied", "timestamp": "2026-12-06T16:06:51.938588700Z"}` |
| 404 | COMPLAINT_NOT_FOUND | chưa tái hiện được | — | — | — |

### PATCH `/api/v1/admin/complaints/{id}`

Xác nhận hoặc bác bỏ báo cáo rò rỉ

| HTTP | Mã lỗi | Tình huống | Request đã gọi | Xác thực | Phản hồi (rút gọn) |
|---|---|---|---|---|---|
| 200 | — | chưa tái hiện được | — | — | — |
| 400 | VALIDATION_FAILED | id không phải UUID | `PATCH /api/v1/admin/complaints/abc` | token ADMIN | `{"status": 400, "code": "VALIDATION_FAILED", "message": "invalid request data", "timestamp": "2026-12-06T16:06:52.015795300Z", "fieldErrors": {"id": "…` |
| 401 | UNAUTHORIZED | Không gửi token | `PATCH /api/v1/admin/complaints/6c993cd1-d41f-4a48-8b8e-d275655964b5` | không gửi token | `{"status": 401, "code": "UNAUTHORIZED", "message": "not authenticated or invalid token", "timestamp": "2026-12-06T16:06:51.976889300Z"}` |
| 403 | ACCOUNT_DISABLED | Tài khoản đã bị khóa | `PATCH /api/v1/admin/complaints/6c993cd1-d41f-4a48-8b8e-d275655964b5` | token tài khoản bị khóa | `{"status": 403, "code": "ACCOUNT_DISABLED", "message": "account is disabled", "timestamp": "2026-12-06T16:06:51.995880600Z"}` |
| 403 | FORBIDDEN | Token không có quyền ADMIN | `PATCH /api/v1/admin/complaints/6c993cd1-d41f-4a48-8b8e-d275655964b5` | token bạn đọc | `{"status": 403, "code": "FORBIDDEN", "message": "access denied", "timestamp": "2026-12-06T16:06:52.011314700Z"}` |
| 404 | COMPLAINT_NOT_FOUND | chưa tái hiện được | — | — | — |
| 409 | COMPLAINT_ALREADY_RESOLVED | chưa tái hiện được | — | — | — |

### GET `/api/v1/admin/complaints/{id}/image`

Tải ảnh bằng chứng của báo cáo

| HTTP | Mã lỗi | Tình huống | Request đã gọi | Xác thực | Phản hồi (rút gọn) |
|---|---|---|---|---|---|
| 200 | — | chưa tái hiện được | — | — | — |
| 400 | VALIDATION_FAILED | id không phải UUID | `GET /api/v1/admin/complaints/abc/image` | token ADMIN | `{"status": 400, "code": "VALIDATION_FAILED", "message": "invalid request data", "timestamp": "2026-12-06T16:06:52.102864700Z", "fieldErrors": {"id": "…` |
| 401 | UNAUTHORIZED | Không gửi token | `GET /api/v1/admin/complaints/6c993cd1-d41f-4a48-8b8e-d275655964b5/image` | không gửi token | `{"status": 401, "code": "UNAUTHORIZED", "message": "not authenticated or invalid token", "timestamp": "2026-12-06T16:06:52.053518600Z"}` |
| 403 | ACCOUNT_DISABLED | Tài khoản đã bị khóa | `GET /api/v1/admin/complaints/6c993cd1-d41f-4a48-8b8e-d275655964b5/image` | token tài khoản bị khóa | `{"status": 403, "code": "ACCOUNT_DISABLED", "message": "account is disabled", "timestamp": "2026-12-06T16:06:52.072684600Z"}` |
| 403 | FORBIDDEN | Token không có quyền ADMIN | `GET /api/v1/admin/complaints/6c993cd1-d41f-4a48-8b8e-d275655964b5/image` | token bạn đọc | `{"status": 403, "code": "FORBIDDEN", "message": "access denied", "timestamp": "2026-12-06T16:06:52.076835700Z"}` |
| 404 | COMPLAINT_NOT_FOUND | chưa tái hiện được | — | — | — |

## Quản trị — Truy vết ảnh đọc thử

### GET `/api/v1/admin/preview-sessions`

Nhật ký phiên đọc thử (phân trang)

| HTTP | Mã lỗi | Tình huống | Request đã gọi | Xác thực | Phản hồi (rút gọn) |
|---|---|---|---|---|---|
| 200 | — | chưa tái hiện được | — | — | — |
| 400 | VALIDATION_FAILED | chưa tái hiện được | — | — | — |
| 401 | UNAUTHORIZED | Không gửi token | `GET /api/v1/admin/preview-sessions` | không gửi token | `{"status": 401, "code": "UNAUTHORIZED", "message": "not authenticated or invalid token", "timestamp": "2026-12-06T16:06:52.114874300Z"}` |
| 403 | ACCOUNT_DISABLED | Tài khoản đã bị khóa | `GET /api/v1/admin/preview-sessions` | token tài khoản bị khóa | `{"status": 403, "code": "ACCOUNT_DISABLED", "message": "account is disabled", "timestamp": "2026-12-06T16:06:52.134204400Z"}` |
| 403 | FORBIDDEN | Token không có quyền ADMIN | `GET /api/v1/admin/preview-sessions` | token bạn đọc | `{"status": 403, "code": "FORBIDDEN", "message": "access denied", "timestamp": "2026-12-06T16:06:52.137607700Z"}` |

### GET `/api/v1/admin/canary-tokens/{tokenId}/preview-sessions`

Các phiên đọc thử gắn với một canary token

| HTTP | Mã lỗi | Tình huống | Request đã gọi | Xác thực | Phản hồi (rút gọn) |
|---|---|---|---|---|---|
| 200 | — | chưa tái hiện được | — | — | — |
| 400 | VALIDATION_FAILED | tokenId không phải UUID | `GET /api/v1/admin/canary-tokens/abc/preview-sessions` | token ADMIN | `{"status": 400, "code": "VALIDATION_FAILED", "message": "invalid request data", "timestamp": "2026-12-06T16:06:52.212030500Z", "fieldErrors": {"tokenI…` |
| 401 | UNAUTHORIZED | Không gửi token | `GET /api/v1/admin/canary-tokens/2893194f-537c-4a98-996c-8f61c52a076a/preview-sessions` | không gửi token | `{"status": 401, "code": "UNAUTHORIZED", "message": "not authenticated or invalid token", "timestamp": "2026-12-06T16:06:52.161664400Z"}` |
| 403 | ACCOUNT_DISABLED | Tài khoản đã bị khóa | `GET /api/v1/admin/canary-tokens/2893194f-537c-4a98-996c-8f61c52a076a/preview-sessions` | token tài khoản bị khóa | `{"status": 403, "code": "ACCOUNT_DISABLED", "message": "account is disabled", "timestamp": "2026-12-06T16:06:52.180113800Z"}` |
| 403 | FORBIDDEN | Token không có quyền ADMIN | `GET /api/v1/admin/canary-tokens/2893194f-537c-4a98-996c-8f61c52a076a/preview-sessions` | token bạn đọc | `{"status": 403, "code": "FORBIDDEN", "message": "access denied", "timestamp": "2026-12-06T16:06:52.183889900Z"}` |

### GET `/api/v1/admin/preview-sessions/{fingerprint}`

Tra phiên đọc thử theo vân tay 12 ký tự hex

| HTTP | Mã lỗi | Tình huống | Request đã gọi | Xác thực | Phản hồi (rút gọn) |
|---|---|---|---|---|---|
| 200 | — | chưa tái hiện được | — | — | — |
| 400 | PREVIEW_CODE_INVALID | chưa tái hiện được | — | — | — |
| 401 | UNAUTHORIZED | Không gửi token | `GET /api/v1/admin/preview-sessions/x` | không gửi token | `{"status": 401, "code": "UNAUTHORIZED", "message": "not authenticated or invalid token", "timestamp": "2026-12-06T16:06:52.224369Z"}` |
| 403 | ACCOUNT_DISABLED | Tài khoản đã bị khóa | `GET /api/v1/admin/preview-sessions/x` | token tài khoản bị khóa | `{"status": 403, "code": "ACCOUNT_DISABLED", "message": "account is disabled", "timestamp": "2026-12-06T16:06:52.242670400Z"}` |
| 403 | FORBIDDEN | Token không có quyền ADMIN | `GET /api/v1/admin/preview-sessions/x` | token bạn đọc | `{"status": 403, "code": "FORBIDDEN", "message": "access denied", "timestamp": "2026-12-06T16:06:52.246502100Z"}` |
| 404 | PREVIEW_SESSION_NOT_FOUND | chưa tái hiện được | — | — | — |

### POST `/api/v1/admin/preview-session-matches`

Tra phiên đọc thử từ ảnh PNG còn nguyên dấu nhận diện

| HTTP | Mã lỗi | Tình huống | Request đã gọi | Xác thực | Phản hồi (rút gọn) |
|---|---|---|---|---|---|
| 200 | — | chưa tái hiện được | — | — | — |
| 400 | PREVIEW_IMAGE_AMBIGUOUS | chưa tái hiện được | — | — | — |
| 400 | PREVIEW_IMAGE_INVALID | chưa tái hiện được | — | — | — |
| 401 | UNAUTHORIZED | Không gửi token | `POST /api/v1/admin/preview-session-matches` | không gửi token | `{"status": 401, "code": "UNAUTHORIZED", "message": "not authenticated or invalid token", "timestamp": "2026-12-06T16:06:52.269648100Z"}` |
| 403 | ACCOUNT_DISABLED | Tài khoản đã bị khóa | `POST /api/v1/admin/preview-session-matches` | token tài khoản bị khóa | `{"status": 403, "code": "ACCOUNT_DISABLED", "message": "account is disabled", "timestamp": "2026-12-06T16:06:52.287495500Z"}` |
| 403 | FORBIDDEN | Token không có quyền ADMIN | `POST /api/v1/admin/preview-session-matches` | token bạn đọc | `{"status": 403, "code": "FORBIDDEN", "message": "access denied", "timestamp": "2026-12-06T16:06:52.302456300Z"}` |
| 404 | PREVIEW_SESSION_NOT_FOUND | chưa tái hiện được | — | — | — |
| 413 | PREVIEW_IMAGE_TOO_LARGE | chưa tái hiện được | — | — | — |

### POST `/api/v1/admin/image-analyses`

Phân tích ảnh rò: đọc QR và đối chiếu dấu vô hình

| HTTP | Mã lỗi | Tình huống | Request đã gọi | Xác thực | Phản hồi (rút gọn) |
|---|---|---|---|---|---|
| 200 | — | chưa tái hiện được | — | — | — |
| 400 | PREVIEW_CODE_INVALID | chưa tái hiện được | — | — | — |
| 400 | PREVIEW_IMAGE_INVALID | chưa tái hiện được | — | — | — |
| 400 | VALIDATION_FAILED | chưa tái hiện được | — | — | — |
| 401 | UNAUTHORIZED | Không gửi token | `POST /api/v1/admin/image-analyses` | không gửi token | `{"status": 401, "code": "UNAUTHORIZED", "message": "not authenticated or invalid token", "timestamp": "2026-12-06T16:06:52.316124500Z"}` |
| 403 | ACCOUNT_DISABLED | Tài khoản đã bị khóa | `POST /api/v1/admin/image-analyses` | token tài khoản bị khóa | `{"status": 403, "code": "ACCOUNT_DISABLED", "message": "account is disabled", "timestamp": "2026-12-06T16:06:52.333853500Z"}` |
| 403 | FORBIDDEN | Token không có quyền ADMIN | `POST /api/v1/admin/image-analyses` | token bạn đọc | `{"status": 403, "code": "FORBIDDEN", "message": "access denied", "timestamp": "2026-12-06T16:06:52.350352500Z"}` |
| 404 | PREVIEW_PAGE_NOT_FOUND | chưa tái hiện được | — | — | — |
| 404 | PREVIEW_SESSION_NOT_FOUND | chưa tái hiện được | — | — | — |
| 413 | PREVIEW_IMAGE_TOO_LARGE | chưa tái hiện được | — | — | — |
| 500 | PREVIEW_ANALYSIS_ERROR | chưa tái hiện được | — | — | — |
| 503 | PREVIEW_ANALYSIS_BUSY | chưa tái hiện được | — | — | — |

### POST `/api/v1/admin/v6-leak-checks`

Kiểm tra ảnh rò bằng dấu V6 (nhận diện trang + Z-score)

| HTTP | Mã lỗi | Tình huống | Request đã gọi | Xác thực | Phản hồi (rút gọn) |
|---|---|---|---|---|---|
| 200 | — | chưa tái hiện được | — | — | — |
| 400 | PREVIEW_IMAGE_INVALID | chưa tái hiện được | — | — | — |
| 400 | VALIDATION_FAILED | chưa tái hiện được | — | — | — |
| 401 | UNAUTHORIZED | Không gửi token | `POST /api/v1/admin/v6-leak-checks` | không gửi token | `{"status": 401, "code": "UNAUTHORIZED", "message": "not authenticated or invalid token", "timestamp": "2026-12-06T16:06:52.362992800Z"}` |
| 403 | ACCOUNT_DISABLED | Tài khoản đã bị khóa | `POST /api/v1/admin/v6-leak-checks` | token tài khoản bị khóa | `{"status": 403, "code": "ACCOUNT_DISABLED", "message": "account is disabled", "timestamp": "2026-12-06T16:06:52.380576700Z"}` |
| 403 | FORBIDDEN | Token không có quyền ADMIN | `POST /api/v1/admin/v6-leak-checks` | token bạn đọc | `{"status": 403, "code": "FORBIDDEN", "message": "access denied", "timestamp": "2026-12-06T16:06:52.396097700Z"}` |
| 409 | — | chưa tái hiện được | — | — | — |
| 413 | PREVIEW_IMAGE_TOO_LARGE | chưa tái hiện được | — | — | — |
| 502 | — | chưa tái hiện được | — | — | — |
| 503 | — | chưa tái hiện được | — | — | — |
| 504 | — | chưa tái hiện được | — | — | — |

### GET `/api/v1/admin/books/{bookId}/pdf-versions/{pdfVersion}/pages/{pageNumber}`

Ảnh trang gốc để so với ảnh rò (theo sách, phiên bản PDF, trang)

| HTTP | Mã lỗi | Tình huống | Request đã gọi | Xác thực | Phản hồi (rút gọn) |
|---|---|---|---|---|---|
| 200 | — | chưa tái hiện được | — | — | — |
| 400 | VALIDATION_FAILED | bookId không phải UUID | `GET /api/v1/admin/books/abc/pdf-versions/x/pages/x` | token ADMIN | `{"status": 400, "code": "VALIDATION_FAILED", "message": "invalid request data", "timestamp": "2026-12-06T16:06:52.442380700Z", "fieldErrors": {"bookId…` |
| 401 | UNAUTHORIZED | Không gửi token | `GET /api/v1/admin/books/39c8a8f0-85f7-4b4a-9b6a-d07996f26ebb/pdf-versions/x/pages/x` | không gửi token | `{"status": 401, "code": "UNAUTHORIZED", "message": "not authenticated or invalid token", "timestamp": "2026-12-06T16:06:52.397525900Z"}` |
| 403 | ACCOUNT_DISABLED | Tài khoản đã bị khóa | `GET /api/v1/admin/books/39c8a8f0-85f7-4b4a-9b6a-d07996f26ebb/pdf-versions/x/pages/x` | token tài khoản bị khóa | `{"status": 403, "code": "ACCOUNT_DISABLED", "message": "account is disabled", "timestamp": "2026-12-06T16:06:52.411048400Z"}` |
| 403 | FORBIDDEN | Token không có quyền ADMIN | `GET /api/v1/admin/books/39c8a8f0-85f7-4b4a-9b6a-d07996f26ebb/pdf-versions/x/pages/x` | token bạn đọc | `{"status": 403, "code": "FORBIDDEN", "message": "access denied", "timestamp": "2026-12-06T16:06:52.415403500Z"}` |
| 404 | — | chưa tái hiện được | — | — | — |

### GET `/api/v1/admin/preview-sessions/{fingerprint}/pages/{pageNumber}`

Ảnh trang gốc của một phiên đọc thử

| HTTP | Mã lỗi | Tình huống | Request đã gọi | Xác thực | Phản hồi (rút gọn) |
|---|---|---|---|---|---|
| 200 | — | chưa tái hiện được | — | — | — |
| 400 | PREVIEW_CODE_INVALID | chưa tái hiện được | — | — | — |
| 401 | UNAUTHORIZED | Không gửi token | `GET /api/v1/admin/preview-sessions/x/pages/x` | không gửi token | `{"status": 401, "code": "UNAUTHORIZED", "message": "not authenticated or invalid token", "timestamp": "2026-12-06T16:06:52.454406600Z"}` |
| 403 | ACCOUNT_DISABLED | Tài khoản đã bị khóa | `GET /api/v1/admin/preview-sessions/x/pages/x` | token tài khoản bị khóa | `{"status": 403, "code": "ACCOUNT_DISABLED", "message": "account is disabled", "timestamp": "2026-12-06T16:06:52.473199500Z"}` |
| 403 | FORBIDDEN | Token không có quyền ADMIN | `GET /api/v1/admin/preview-sessions/x/pages/x` | token bạn đọc | `{"status": 403, "code": "FORBIDDEN", "message": "access denied", "timestamp": "2026-12-06T16:06:52.489020400Z"}` |
| 404 | PREVIEW_PAGE_NOT_FOUND | chưa tái hiện được | — | — | — |
| 404 | PREVIEW_SESSION_NOT_FOUND | chưa tái hiện được | — | — | — |
| 500 | PREVIEW_PDF_ERROR | chưa tái hiện được | — | — | — |

## Quản trị — Page-Matching

### POST `/api/v1/admin/page-matching/identifications`

Nhận diện tài liệu và số trang từ ảnh

| HTTP | Mã lỗi | Tình huống | Request đã gọi | Xác thực | Phản hồi (rút gọn) |
|---|---|---|---|---|---|
| 200 | — | chưa tái hiện được | — | — | — |
| 401 | UNAUTHORIZED | Không gửi token | `POST /api/v1/admin/page-matching/identifications` | không gửi token | `{"status": 401, "code": "UNAUTHORIZED", "message": "not authenticated or invalid token", "timestamp": "2026-12-06T16:06:52.501825900Z"}` |
| 403 | ACCOUNT_DISABLED | Tài khoản đã bị khóa | `POST /api/v1/admin/page-matching/identifications` | token tài khoản bị khóa | `{"status": 403, "code": "ACCOUNT_DISABLED", "message": "account is disabled", "timestamp": "2026-12-06T16:06:52.520710800Z"}` |
| 403 | FORBIDDEN | Token không có quyền ADMIN | `POST /api/v1/admin/page-matching/identifications` | token bạn đọc | `{"status": 403, "code": "FORBIDDEN", "message": "access denied", "timestamp": "2026-12-06T16:06:52.535957900Z"}` |
| 413 | — | chưa tái hiện được | — | — | — |
| 415 | — | chưa tái hiện được | — | — | — |
| 422 | — | chưa tái hiện được | — | — | — |
| 502 | — | chưa tái hiện được | — | — | — |
| 503 | — | chưa tái hiện được | — | — | — |
| 504 | — | chưa tái hiện được | — | — | — |

### POST `/api/v1/admin/page-matching/alignments`

Nhận diện trang và căn chỉnh ảnh về trang gốc

| HTTP | Mã lỗi | Tình huống | Request đã gọi | Xác thực | Phản hồi (rút gọn) |
|---|---|---|---|---|---|
| 200 | — | chưa tái hiện được | — | — | — |
| 401 | UNAUTHORIZED | Không gửi token | `POST /api/v1/admin/page-matching/alignments` | không gửi token | `{"status": 401, "code": "UNAUTHORIZED", "message": "not authenticated or invalid token", "timestamp": "2026-12-06T16:06:52.548631800Z"}` |
| 403 | ACCOUNT_DISABLED | Tài khoản đã bị khóa | `POST /api/v1/admin/page-matching/alignments` | token tài khoản bị khóa | `{"status": 403, "code": "ACCOUNT_DISABLED", "message": "account is disabled", "timestamp": "2026-12-06T16:06:52.567037700Z"}` |
| 403 | FORBIDDEN | Token không có quyền ADMIN | `POST /api/v1/admin/page-matching/alignments` | token bạn đọc | `{"status": 403, "code": "FORBIDDEN", "message": "access denied", "timestamp": "2026-12-06T16:06:52.582291400Z"}` |
| 413 | — | chưa tái hiện được | — | — | — |
| 415 | — | chưa tái hiện được | — | — | — |
| 422 | — | chưa tái hiện được | — | — | — |
| 502 | — | chưa tái hiện được | — | — | — |
| 503 | — | chưa tái hiện được | — | — | — |
| 504 | — | chưa tái hiện được | — | — | — |

### POST `/api/v1/admin/page-matching/qr-decodings`

Đọc mã QR nhìn thấy trên ảnh

| HTTP | Mã lỗi | Tình huống | Request đã gọi | Xác thực | Phản hồi (rút gọn) |
|---|---|---|---|---|---|
| 200 | — | chưa tái hiện được | — | — | — |
| 400 | PREVIEW_IMAGE_INVALID | chưa tái hiện được | — | — | — |
| 401 | UNAUTHORIZED | Không gửi token | `POST /api/v1/admin/page-matching/qr-decodings` | không gửi token | `{"status": 401, "code": "UNAUTHORIZED", "message": "not authenticated or invalid token", "timestamp": "2026-12-06T16:06:52.595980700Z"}` |
| 403 | ACCOUNT_DISABLED | Tài khoản đã bị khóa | `POST /api/v1/admin/page-matching/qr-decodings` | token tài khoản bị khóa | `{"status": 403, "code": "ACCOUNT_DISABLED", "message": "account is disabled", "timestamp": "2026-12-06T16:06:52.614398Z"}` |
| 403 | FORBIDDEN | Token không có quyền ADMIN | `POST /api/v1/admin/page-matching/qr-decodings` | token bạn đọc | `{"status": 403, "code": "FORBIDDEN", "message": "access denied", "timestamp": "2026-12-06T16:06:52.628403100Z"}` |
| 413 | PREVIEW_IMAGE_TOO_LARGE | chưa tái hiện được | — | — | — |

### POST `/api/v1/admin/page-matching/documents/{documentId}/pages/{pageNumber}/preprocessings`

Tiền xử lý ảnh đã căn chỉnh theo một phương pháp

| HTTP | Mã lỗi | Tình huống | Request đã gọi | Xác thực | Phản hồi (rút gọn) |
|---|---|---|---|---|---|
| 200 | — | chưa tái hiện được | — | — | — |
| 400 | VALIDATION_FAILED | chưa tái hiện được | — | — | — |
| 401 | UNAUTHORIZED | Không gửi token | `POST /api/v1/admin/page-matching/documents/x/pages/x/preprocessings` | không gửi token | `{"status": 401, "code": "UNAUTHORIZED", "message": "not authenticated or invalid token", "timestamp": "2026-12-06T16:06:52.641530900Z"}` |
| 403 | ACCOUNT_DISABLED | Tài khoản đã bị khóa | `POST /api/v1/admin/page-matching/documents/x/pages/x/preprocessings` | token tài khoản bị khóa | `{"status": 403, "code": "ACCOUNT_DISABLED", "message": "account is disabled", "timestamp": "2026-12-06T16:06:52.660513Z"}` |
| 403 | FORBIDDEN | Token không có quyền ADMIN | `POST /api/v1/admin/page-matching/documents/x/pages/x/preprocessings` | token bạn đọc | `{"status": 403, "code": "FORBIDDEN", "message": "access denied", "timestamp": "2026-12-06T16:06:52.676542700Z"}` |
| 404 | — | chưa tái hiện được | — | — | — |
| 413 | — | chưa tái hiện được | — | — | — |
| 415 | — | chưa tái hiện được | — | — | — |
| 422 | — | chưa tái hiện được | — | — | — |
| 502 | — | chưa tái hiện được | — | — | — |
| 503 | — | chưa tái hiện được | — | — | — |
| 504 | — | chưa tái hiện được | — | — | — |

### GET `/api/v1/admin/page-matching/documents/{documentId}/pages/{pageNumber}`

Ảnh trang chuẩn của tài liệu

| HTTP | Mã lỗi | Tình huống | Request đã gọi | Xác thực | Phản hồi (rút gọn) |
|---|---|---|---|---|---|
| 200 | — | chưa tái hiện được | — | — | — |
| 401 | UNAUTHORIZED | Không gửi token | `GET /api/v1/admin/page-matching/documents/x/pages/x` | không gửi token | `{"status": 401, "code": "UNAUTHORIZED", "message": "not authenticated or invalid token", "timestamp": "2026-12-06T16:06:52.702930900Z"}` |
| 403 | ACCOUNT_DISABLED | Tài khoản đã bị khóa | `GET /api/v1/admin/page-matching/documents/x/pages/x` | token tài khoản bị khóa | `{"status": 403, "code": "ACCOUNT_DISABLED", "message": "account is disabled", "timestamp": "2026-12-06T16:06:52.723290600Z"}` |
| 403 | FORBIDDEN | Token không có quyền ADMIN | `GET /api/v1/admin/page-matching/documents/x/pages/x` | token bạn đọc | `{"status": 403, "code": "FORBIDDEN", "message": "access denied", "timestamp": "2026-12-06T16:06:52.752415700Z"}` |
| 404 | — | chưa tái hiện được | — | — | — |
| 502 | — | chưa tái hiện được | — | — | — |
| 503 | — | chưa tái hiện được | — | — | — |
| 504 | — | chưa tái hiện được | — | — | — |

## Quản trị — Thử nghiệm V6 (chỉ profile dev)

### GET `/api/v1/admin/dev-v6/pages`

Danh sách trang có thể thử nghiệm V6

| HTTP | Mã lỗi | Tình huống | Request đã gọi | Xác thực | Phản hồi (rút gọn) |
|---|---|---|---|---|---|
| 200 | — | chưa tái hiện được | — | — | — |
| 401 | UNAUTHORIZED | Không gửi token | `GET /api/v1/admin/dev-v6/pages` | không gửi token | `{"status": 401, "code": "UNAUTHORIZED", "message": "not authenticated or invalid token", "timestamp": "2026-12-06T16:06:52.765556400Z"}` |
| 403 | ACCOUNT_DISABLED | Tài khoản đã bị khóa | `GET /api/v1/admin/dev-v6/pages` | token tài khoản bị khóa | `{"status": 403, "code": "ACCOUNT_DISABLED", "message": "account is disabled", "timestamp": "2026-12-06T16:06:52.783060900Z"}` |
| 403 | FORBIDDEN | Token không có quyền ADMIN | `GET /api/v1/admin/dev-v6/pages` | token bạn đọc | `{"status": 403, "code": "FORBIDDEN", "message": "access denied", "timestamp": "2026-12-06T16:06:52.786655700Z"}` |

### GET `/api/v1/admin/dev-v6/previews`

Các phiên thử nghiệm đã cấp cho một trang

| HTTP | Mã lỗi | Tình huống | Request đã gọi | Xác thực | Phản hồi (rút gọn) |
|---|---|---|---|---|---|
| 200 | — | chưa tái hiện được | — | — | — |
| 400 | VALIDATION_FAILED | bookId không hợp lệ | `GET /api/v1/admin/dev-v6/previews?bookId=abc` | token ADMIN | `{"status": 400, "code": "VALIDATION_FAILED", "message": "invalid request data", "timestamp": "2026-12-06T16:06:52.860727Z", "fieldErrors": {"bookId": …` |
| 401 | UNAUTHORIZED | Không gửi token | `GET /api/v1/admin/dev-v6/previews` | không gửi token | `{"status": 401, "code": "UNAUTHORIZED", "message": "not authenticated or invalid token", "timestamp": "2026-12-06T16:06:52.810802900Z"}` |
| 403 | ACCOUNT_DISABLED | Tài khoản đã bị khóa | `GET /api/v1/admin/dev-v6/previews` | token tài khoản bị khóa | `{"status": 403, "code": "ACCOUNT_DISABLED", "message": "account is disabled", "timestamp": "2026-12-06T16:06:52.828944400Z"}` |
| 403 | FORBIDDEN | Token không có quyền ADMIN | `GET /api/v1/admin/dev-v6/previews` | token bạn đọc | `{"status": 403, "code": "FORBIDDEN", "message": "access denied", "timestamp": "2026-12-06T16:06:52.845782500Z"}` |
| 404 | — | chưa tái hiện được | — | — | — |

### POST `/api/v1/admin/dev-v6/previews`

Cấp một phiên thử nghiệm V6 cho một trang

| HTTP | Mã lỗi | Tình huống | Request đã gọi | Xác thực | Phản hồi (rút gọn) |
|---|---|---|---|---|---|
| 201 | — | chưa tái hiện được | — | — | — |
| 400 | VALIDATION_FAILED | Thiếu trường bắt buộc | `POST /api/v1/admin/dev-v6/previews` | token ADMIN | `{"status": 400, "code": "VALIDATION_FAILED", "message": "invalid request data", "timestamp": "2026-12-06T16:06:52.922684800Z"}` |
| 401 | UNAUTHORIZED | Không gửi token | `POST /api/v1/admin/dev-v6/previews` | không gửi token | `{"status": 401, "code": "UNAUTHORIZED", "message": "not authenticated or invalid token", "timestamp": "2026-12-06T16:06:52.872781100Z"}` |
| 403 | ACCOUNT_DISABLED | Tài khoản đã bị khóa | `POST /api/v1/admin/dev-v6/previews` | token tài khoản bị khóa | `{"status": 403, "code": "ACCOUNT_DISABLED", "message": "account is disabled", "timestamp": "2026-12-06T16:06:52.891377500Z"}` |
| 403 | FORBIDDEN | Token không có quyền ADMIN | `POST /api/v1/admin/dev-v6/previews` | token bạn đọc | `{"status": 403, "code": "FORBIDDEN", "message": "access denied", "timestamp": "2026-12-06T16:06:52.895093400Z"}` |
| 404 | — | chưa tái hiện được | — | — | — |
| 409 | — | chưa tái hiện được | — | — | — |
| 503 | — | chưa tái hiện được | — | — | — |
| 504 | — | chưa tái hiện được | — | — | — |

### GET `/api/v1/admin/dev-v6/previews/{session}`

Ảnh trang đã nhúng dấu V6 của một phiên thử nghiệm

| HTTP | Mã lỗi | Tình huống | Request đã gọi | Xác thực | Phản hồi (rút gọn) |
|---|---|---|---|---|---|
| 200 | — | chưa tái hiện được | — | — | — |
| 400 | VALIDATION_FAILED | bookId không hợp lệ | `GET /api/v1/admin/dev-v6/previews/x?bookId=abc` | token ADMIN | `{"status": 400, "code": "VALIDATION_FAILED", "message": "invalid request data", "timestamp": "2026-12-06T16:06:52.999934100Z", "fieldErrors": {"bookId…` |
| 401 | UNAUTHORIZED | Không gửi token | `GET /api/v1/admin/dev-v6/previews/x` | không gửi token | `{"status": 401, "code": "UNAUTHORIZED", "message": "not authenticated or invalid token", "timestamp": "2026-12-06T16:06:52.934687200Z"}` |
| 403 | ACCOUNT_DISABLED | Tài khoản đã bị khóa | `GET /api/v1/admin/dev-v6/previews/x` | token tài khoản bị khóa | `{"status": 403, "code": "ACCOUNT_DISABLED", "message": "account is disabled", "timestamp": "2026-12-06T16:06:52.953785Z"}` |
| 403 | FORBIDDEN | Token không có quyền ADMIN | `GET /api/v1/admin/dev-v6/previews/x` | token bạn đọc | `{"status": 403, "code": "FORBIDDEN", "message": "access denied", "timestamp": "2026-12-06T16:06:52.969895300Z"}` |
| 404 | — | chưa tái hiện được | — | — | — |
| 503 | — | chưa tái hiện được | — | — | — |
| 504 | — | chưa tái hiện được | — | — | — |

### POST `/api/v1/admin/dev-v6/traces`

Truy vết ảnh chụp của một trang thử nghiệm bằng dấu V6

| HTTP | Mã lỗi | Tình huống | Request đã gọi | Xác thực | Phản hồi (rút gọn) |
|---|---|---|---|---|---|
| 200 | — | chưa tái hiện được | — | — | — |
| 400 | PREVIEW_IMAGE_INVALID | chưa tái hiện được | — | — | — |
| 400 | VALIDATION_FAILED | chưa tái hiện được | — | — | — |
| 401 | UNAUTHORIZED | Không gửi token | `POST /api/v1/admin/dev-v6/traces` | không gửi token | `{"status": 401, "code": "UNAUTHORIZED", "message": "not authenticated or invalid token", "timestamp": "2026-12-06T16:06:53.011708900Z"}` |
| 403 | ACCOUNT_DISABLED | Tài khoản đã bị khóa | `POST /api/v1/admin/dev-v6/traces` | token tài khoản bị khóa | `{"status": 403, "code": "ACCOUNT_DISABLED", "message": "account is disabled", "timestamp": "2026-12-06T16:06:53.032190Z"}` |
| 403 | FORBIDDEN | Token không có quyền ADMIN | `POST /api/v1/admin/dev-v6/traces` | token bạn đọc | `{"status": 403, "code": "FORBIDDEN", "message": "access denied", "timestamp": "2026-12-06T16:06:53.061059600Z"}` |
| 404 | — | chưa tái hiện được | — | — | — |
| 409 | — | chưa tái hiện được | — | — | — |
| 413 | PREVIEW_IMAGE_TOO_LARGE | chưa tái hiện được | — | — | — |
| 503 | — | chưa tái hiện được | — | — | — |
| 504 | — | chưa tái hiện được | — | — | — |
