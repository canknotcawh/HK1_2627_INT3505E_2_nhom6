# Minh chứng gọi API

Thu lúc 2026-11-30T06:58:46Z từ backend chạy với database tạm. File này được sinh tự động bởi `.tools/enrich_openapi.py`, không sửa tay.

- Số API: **75**; có ca thành công đã gọi thật: **74**.
- Số ca (HTTP status + mã lỗi): **436**; đã gọi thật: **430**; chưa tái hiện được: **6**.
- Token và mật khẩu đã được che; danh sách rút còn 2 phần tử. Phản hồi đầy đủ nằm trong `examples.json` và Swagger UI.

## Xác thực công khai

### POST `/api/v1/public/auth/register`

Đăng ký tài khoản bằng email (gửi OTP xác thực)

| HTTP | Mã lỗi | Tình huống | Request đã gọi | Xác thực | Phản hồi (rút gọn) |
|---|---|---|---|---|---|
| 200 | — | Đăng ký tài khoản mới | `POST /api/v1/public/auth/register` | không gửi token | `{"message": "Registration received. Check your email to verify the account."}` |
| 400 | VALIDATION_FAILED | Thiếu trường bắt buộc | `POST /api/v1/public/auth/register` | không gửi token | `{"status": 400, "code": "VALIDATION_FAILED", "message": "invalid request data", "timestamp": "2026-11-30T06:58:42.600134600Z", "fieldErrors": {"passwo…` |
| 401 | UNAUTHORIZED | Gửi kèm Bearer token không hợp lệ | `POST /api/v1/public/auth/register` | token không hợp lệ | `{"status": 401, "code": "UNAUTHORIZED", "message": "not authenticated or invalid token", "timestamp": "2026-11-30T06:58:42.583950100Z"}` |
| 409 | EMAIL_ALREADY_REGISTERED | Email đã đăng ký | `POST /api/v1/public/auth/register` | không gửi token | `{"status": 409, "code": "EMAIL_ALREADY_REGISTERED", "message": "email is already registered", "timestamp": "2026-11-30T06:58:32.257336100Z"}` |
| 503 | EMAIL_VERIFICATION_DELIVERY_FAILED | Mail server không hoạt động | `POST /api/v1/public/auth/register` | không gửi token | `{"status": 503, "code": "EMAIL_VERIFICATION_DELIVERY_FAILED", "message": "verification email could not be delivered; request a new email and try again…` |

### POST `/api/v1/public/auth/login`

Đăng nhập bằng email và mật khẩu

| HTTP | Mã lỗi | Tình huống | Request đã gọi | Xác thực | Phản hồi (rút gọn) |
|---|---|---|---|---|---|
| 200 | — | Đăng nhập đúng email và mật khẩu | `POST /api/v1/public/auth/login` | không gửi token | `{"accessToken": "<access-token>", "refreshToken": "<refresh-token>", "user": {"id": "3dd0b3a2-36c8-40b8-a85e-0a321a20a658", "fullName": "Người dùng ad…` |
| 400 | VALIDATION_FAILED | Thiếu trường bắt buộc | `POST /api/v1/public/auth/login` | không gửi token | `{"status": 400, "code": "VALIDATION_FAILED", "message": "invalid request data", "timestamp": "2026-11-30T06:58:42.631230600Z", "fieldErrors": {"passwo…` |
| 401 | UNAUTHORIZED | Sai mật khẩu | `POST /api/v1/public/auth/login` | không gửi token | `{"status": 401, "code": "UNAUTHORIZED", "message": "not authenticated or invalid token", "timestamp": "2026-11-30T06:58:34.156455900Z"}` |
| 403 | ACCOUNT_DISABLED | Tài khoản bị khóa | `POST /api/v1/public/auth/login` | không gửi token | `{"status": 403, "code": "ACCOUNT_DISABLED", "message": "account is disabled", "timestamp": "2026-11-30T06:58:42.386476800Z"}` |
| 403 | EMAIL_NOT_VERIFIED | Email chưa xác thực | `POST /api/v1/public/auth/login` | không gửi token | `{"status": 403, "code": "EMAIL_NOT_VERIFIED", "message": "verify your email before signing in", "timestamp": "2026-11-30T06:58:32.870350500Z"}` |
| 409 | GOOGLE_ACCOUNT_ONLY | Tài khoản chỉ đăng nhập bằng Google | `POST /api/v1/public/auth/login` | không gửi token | `{"status": 409, "code": "GOOGLE_ACCOUNT_ONLY", "message": "this account signs in with Google", "timestamp": "2026-11-30T06:58:34.663222800Z"}` |

### POST `/api/v1/public/auth/google`

Đăng nhập bằng Google ID token

| HTTP | Mã lỗi | Tình huống | Request đã gọi | Xác thực | Phản hồi (rút gọn) |
|---|---|---|---|---|---|
| 200 | — | ⚠ chưa tái hiện được | — | — | — |
| 400 | VALIDATION_FAILED | Thiếu trường bắt buộc | `POST /api/v1/public/auth/google` | không gửi token | `{"status": 400, "code": "VALIDATION_FAILED", "message": "invalid request data", "timestamp": "2026-11-30T06:58:42.661793700Z", "fieldErrors": {"idToke…` |
| 401 | UNAUTHORIZED | ID token không hợp lệ | `POST /api/v1/public/auth/google` | không gửi token | `{"status": 401, "code": "UNAUTHORIZED", "message": "not authenticated or invalid token", "timestamp": "2026-11-30T06:58:34.177796900Z"}` |
| 403 | ACCOUNT_DISABLED | ⚠ chưa tái hiện được | — | — | — |
| 409 | EMAIL_ALREADY_REGISTERED | ⚠ chưa tái hiện được | — | — | — |
| 409 | EMAIL_REGISTERED_WITH_PASSWORD | ⚠ chưa tái hiện được | — | — | — |

### POST `/api/v1/public/auth/refresh`

Đổi refresh token lấy cặp token mới

| HTTP | Mã lỗi | Tình huống | Request đã gọi | Xác thực | Phản hồi (rút gọn) |
|---|---|---|---|---|---|
| 200 | — | Refresh token còn hạn | `POST /api/v1/public/auth/refresh` | không gửi token | `{"accessToken": "<access-token>", "refreshToken": "<refresh-token>"}` |
| 400 | VALIDATION_FAILED | Thiếu trường bắt buộc | `POST /api/v1/public/auth/refresh` | không gửi token | `{"status": 400, "code": "VALIDATION_FAILED", "message": "invalid request data", "timestamp": "2026-11-30T06:58:42.693428900Z", "fieldErrors": {"refres…` |
| 401 | UNAUTHORIZED | Refresh token sai | `POST /api/v1/public/auth/refresh` | không gửi token | `{"status": 401, "code": "UNAUTHORIZED", "message": "not authenticated or invalid token", "timestamp": "2026-11-30T06:58:34.225196900Z"}` |

### POST `/api/v1/public/auth/logout`

Thu hồi refresh token (đăng xuất)

| HTTP | Mã lỗi | Tình huống | Request đã gọi | Xác thực | Phản hồi (rút gọn) |
|---|---|---|---|---|---|
| 204 | — | Đăng xuất | `POST /api/v1/public/auth/logout` | không gửi token | `(không có body)` |
| 204 | — | Đăng xuất | `POST /api/v1/public/auth/logout` | không gửi token | `(không có body)` |
| 400 | VALIDATION_FAILED | Thiếu trường bắt buộc | `POST /api/v1/public/auth/logout` | không gửi token | `{"status": 400, "code": "VALIDATION_FAILED", "message": "invalid request data", "timestamp": "2026-11-30T06:58:42.724421900Z", "fieldErrors": {"refres…` |
| 401 | UNAUTHORIZED | Gửi kèm Bearer token không hợp lệ | `POST /api/v1/public/auth/logout` | token không hợp lệ | `{"status": 401, "code": "UNAUTHORIZED", "message": "not authenticated or invalid token", "timestamp": "2026-11-30T06:58:42.707184Z"}` |

### POST `/api/v1/public/auth/password-reset/request`

Yêu cầu gửi email đặt lại mật khẩu

| HTTP | Mã lỗi | Tình huống | Request đã gọi | Xác thực | Phản hồi (rút gọn) |
|---|---|---|---|---|---|
| 200 | — | Email đã đăng ký | `POST /api/v1/public/auth/password-reset/request` | không gửi token | `{"message": "If the account is eligible, password reset instructions will be sent."}` |
| 400 | VALIDATION_FAILED | Thiếu trường bắt buộc | `POST /api/v1/public/auth/password-reset/request` | không gửi token | `{"status": 400, "code": "VALIDATION_FAILED", "message": "invalid request data", "timestamp": "2026-11-30T06:58:42.755812900Z", "fieldErrors": {"email"…` |
| 401 | UNAUTHORIZED | Gửi kèm Bearer token không hợp lệ | `POST /api/v1/public/auth/password-reset/request` | token không hợp lệ | `{"status": 401, "code": "UNAUTHORIZED", "message": "not authenticated or invalid token", "timestamp": "2026-11-30T06:58:42.739710800Z"}` |

### POST `/api/v1/public/auth/password-reset/confirm`

Đặt lại mật khẩu bằng token trong email

| HTTP | Mã lỗi | Tình huống | Request đã gọi | Xác thực | Phản hồi (rút gọn) |
|---|---|---|---|---|---|
| 200 | — | Token lấy từ email | `POST /api/v1/public/auth/password-reset/confirm` | không gửi token | `{"message": "Password has been reset. Please sign in again."}` |
| 400 | VALIDATION_FAILED | Thiếu trường bắt buộc | `POST /api/v1/public/auth/password-reset/confirm` | không gửi token | `{"status": 400, "code": "VALIDATION_FAILED", "message": "invalid request data", "timestamp": "2026-11-30T06:58:42.787564Z", "fieldErrors": {"token": "…` |
| 401 | UNAUTHORIZED | Token đặt lại sai | `POST /api/v1/public/auth/password-reset/confirm` | không gửi token | `{"status": 401, "code": "UNAUTHORIZED", "message": "not authenticated or invalid token", "timestamp": "2026-11-30T06:58:34.302703800Z"}` |

### POST `/api/v1/public/auth/email-verification/confirm`

Xác thực email bằng mã OTP hoặc token

| HTTP | Mã lỗi | Tình huống | Request đã gọi | Xác thực | Phản hồi (rút gọn) |
|---|---|---|---|---|---|
| 200 | — | Mã OTP lấy từ email | `POST /api/v1/public/auth/email-verification/confirm` | không gửi token | `{"message": "Email verified. You can sign in now."}` |
| 400 | EMAIL_VERIFICATION_INVALID | Mã OTP sai | `POST /api/v1/public/auth/email-verification/confirm` | không gửi token | `{"status": 400, "code": "EMAIL_VERIFICATION_INVALID", "message": "verification code or link is invalid or expired", "timestamp": "2026-11-30T06:58:32.…` |
| 400 | VALIDATION_FAILED | JSON sai cú pháp | `POST /api/v1/public/auth/email-verification/confirm` | không gửi token | `{"status": 400, "code": "VALIDATION_FAILED", "message": "invalid request data", "timestamp": "2026-11-30T06:58:42.817264700Z"}` |
| 401 | UNAUTHORIZED | Gửi kèm Bearer token không hợp lệ | `POST /api/v1/public/auth/email-verification/confirm` | token không hợp lệ | `{"status": 401, "code": "UNAUTHORIZED", "message": "not authenticated or invalid token", "timestamp": "2026-11-30T06:58:42.802142200Z"}` |

### POST `/api/v1/public/auth/email-verification/resend`

Gửi lại email xác thực

| HTTP | Mã lỗi | Tình huống | Request đã gọi | Xác thực | Phản hồi (rút gọn) |
|---|---|---|---|---|---|
| 200 | — | Yêu cầu gửi lại | `POST /api/v1/public/auth/email-verification/resend` | không gửi token | `{"message": "If the account is eligible, verification instructions will be sent."}` |
| 400 | VALIDATION_FAILED | Thiếu trường bắt buộc | `POST /api/v1/public/auth/email-verification/resend` | không gửi token | `{"status": 400, "code": "VALIDATION_FAILED", "message": "invalid request data", "timestamp": "2026-11-30T06:58:42.847997600Z", "fieldErrors": {"email"…` |
| 401 | UNAUTHORIZED | Gửi kèm Bearer token không hợp lệ | `POST /api/v1/public/auth/email-verification/resend` | token không hợp lệ | `{"status": 401, "code": "UNAUTHORIZED", "message": "not authenticated or invalid token", "timestamp": "2026-11-30T06:58:42.832544100Z"}` |

## Tra cứu sách

### GET `/api/v1/public/books`

Tìm kiếm/lọc sách (phân trang)

| HTTP | Mã lỗi | Tình huống | Request đã gọi | Xác thực | Phản hồi (rút gọn) |
|---|---|---|---|---|---|
| 200 | — | Tìm theo từ khóa, còn sách | `GET /api/v1/public/books?q=7a3fc0&availability=available&sort=title%2Casc` | không gửi token | `{"content": [{"id": "3b23f2e8-5475-4e24-bab0-ffa69eabecdb", "isbn13": "9780008011712", "title": "Kiến trúc SOA 7a3fc0 (tái bản)", "subtitle": null, "d…` |
| 401 | UNAUTHORIZED | Gửi kèm Bearer token không hợp lệ | `GET /api/v1/public/books` | token không hợp lệ | `{"status": 401, "code": "UNAUTHORIZED", "message": "not authenticated or invalid token", "timestamp": "2026-11-30T06:58:42.863825100Z"}` |

### GET `/api/v1/public/books/categories`

Danh sách thể loại đang có sách

| HTTP | Mã lỗi | Tình huống | Request đã gọi | Xác thực | Phản hồi (rút gọn) |
|---|---|---|---|---|---|
| 200 | — | Danh sách thể loại | `GET /api/v1/public/books/categories` | không gửi token | `["Công nghệ 7a3fc0"]` |
| 401 | UNAUTHORIZED | Gửi kèm Bearer token không hợp lệ | `GET /api/v1/public/books/categories` | token không hợp lệ | `{"status": 401, "code": "UNAUTHORIZED", "message": "not authenticated or invalid token", "timestamp": "2026-11-30T06:58:42.879220900Z"}` |

### GET `/api/v1/public/books/{bookId}`

Chi tiết một cuốn sách

| HTTP | Mã lỗi | Tình huống | Request đã gọi | Xác thực | Phản hồi (rút gọn) |
|---|---|---|---|---|---|
| 200 | — | Sách tồn tại | `GET /api/v1/public/books/3b23f2e8-5475-4e24-bab0-ffa69eabecdb` | không gửi token | `{"id": "3b23f2e8-5475-4e24-bab0-ffa69eabecdb", "isbn13": "9780008011712", "title": "Kiến trúc SOA 7a3fc0 (tái bản)", "subtitle": null, "description": …` |
| 400 | SpringError | bookId không phải UUID | `GET /api/v1/public/books/abc` | không gửi token | `{"timestamp": "2026-11-30T06:58:42.912Z", "status": 400, "error": "Bad Request", "path": "/api/v1/public/books/abc"}` |
| 401 | UNAUTHORIZED | Gửi kèm Bearer token không hợp lệ | `GET /api/v1/public/books/3b23f2e8-5475-4e24-bab0-ffa69eabecdb` | token không hợp lệ | `{"status": 401, "code": "UNAUTHORIZED", "message": "not authenticated or invalid token", "timestamp": "2026-11-30T06:58:42.895551400Z"}` |
| 404 | BOOK_NOT_FOUND | Sách không tồn tại | `GET /api/v1/public/books/00000000-0000-0000-0000-000000000000` | không gửi token | `{"status": 404, "code": "BOOK_NOT_FOUND", "message": "Book not found: 00000000-0000-0000-0000-000000000000", "timestamp": "2026-11-30T06:58:35.8802265…` |

## Đánh giá sách (công khai)

### GET `/api/v1/public/books/{bookId}/reviews`

Đánh giá công khai của một cuốn sách

| HTTP | Mã lỗi | Tình huống | Request đã gọi | Xác thực | Phản hồi (rút gọn) |
|---|---|---|---|---|---|
| 200 | — | Sách có đánh giá | `GET /api/v1/public/books/3b23f2e8-5475-4e24-bab0-ffa69eabecdb/reviews` | không gửi token | `{"content": [{"id": "18d7c40a-5de9-4a87-adf4-d3d1d5088b36", "bookId": "3b23f2e8-5475-4e24-bab0-ffa69eabecdb", "userId": "e5c2deb7-ab3a-4ba7-a57f-ded08…` |
| 400 | SpringError | bookId không phải UUID | `GET /api/v1/public/books/abc/reviews` | không gửi token | `{"timestamp": "2026-11-30T06:58:42.957Z", "status": 400, "error": "Bad Request", "path": "/api/v1/public/books/abc/reviews"}` |
| 401 | UNAUTHORIZED | Gửi kèm Bearer token không hợp lệ | `GET /api/v1/public/books/3b23f2e8-5475-4e24-bab0-ffa69eabecdb/reviews` | token không hợp lệ | `{"status": 401, "code": "UNAUTHORIZED", "message": "not authenticated or invalid token", "timestamp": "2026-11-30T06:58:42.941355500Z"}` |
| 404 | BOOK_NOT_FOUND | Sách không tồn tại | `GET /api/v1/public/books/00000000-0000-0000-0000-000000000000/reviews` | không gửi token | `{"status": 404, "code": "BOOK_NOT_FOUND", "message": "Book not found: 00000000-0000-0000-0000-000000000000", "timestamp": "2026-11-30T06:58:41.7901446…` |

### GET `/api/v1/public/books/{bookId}/reviews/stats`

Thống kê điểm đánh giá của sách

| HTTP | Mã lỗi | Tình huống | Request đã gọi | Xác thực | Phản hồi (rút gọn) |
|---|---|---|---|---|---|
| 200 | — | Sách có đánh giá | `GET /api/v1/public/books/3b23f2e8-5475-4e24-bab0-ffa69eabecdb/reviews/stats` | không gửi token | `{"averageRating": 4.0, "totalReviews": 1, "ratingDistribution": {"5": 0, "4": 1, "3": 0, "2": 0, "1": 0}}` |
| 400 | SpringError | bookId không phải UUID | `GET /api/v1/public/books/abc/reviews/stats` | không gửi token | `{"timestamp": "2026-11-30T06:58:42.988Z", "status": 400, "error": "Bad Request", "path": "/api/v1/public/books/abc/reviews/stats"}` |
| 401 | UNAUTHORIZED | Gửi kèm Bearer token không hợp lệ | `GET /api/v1/public/books/3b23f2e8-5475-4e24-bab0-ffa69eabecdb/reviews/stats` | token không hợp lệ | `{"status": 401, "code": "UNAUTHORIZED", "message": "not authenticated or invalid token", "timestamp": "2026-11-30T06:58:42.972090Z"}` |
| 404 | BOOK_NOT_FOUND | Sách không tồn tại | `GET /api/v1/public/books/00000000-0000-0000-0000-000000000000/reviews/stats` | không gửi token | `{"status": 404, "code": "BOOK_NOT_FOUND", "message": "Book not found: 00000000-0000-0000-0000-000000000000", "timestamp": "2026-11-30T06:58:41.8101681…` |

## Hồ sơ cá nhân

### GET `/api/v1/users/me`

Thông tin người dùng đang đăng nhập

| HTTP | Mã lỗi | Tình huống | Request đã gọi | Xác thực | Phản hồi (rút gọn) |
|---|---|---|---|---|---|
| 200 | — | Xem hồ sơ | `GET /api/v1/users/me` | token bạn đọc | `{"id": "e5c2deb7-ab3a-4ba7-a57f-ded08442f292", "fullName": "Người dùng reader", "email": "reader-7a3fc0@example.com", "role": "USER"}` |
| 401 | UNAUTHORIZED | Không gửi token | `GET /api/v1/users/me` | không gửi token | `{"status": 401, "code": "UNAUTHORIZED", "message": "not authenticated or invalid token", "timestamp": "2026-11-30T06:58:43.003730400Z"}` |
| 403 | ACCOUNT_DISABLED | Tài khoản đã bị khóa | `GET /api/v1/users/me` | token tài khoản bị khóa | `{"status": 403, "code": "ACCOUNT_DISABLED", "message": "account is disabled", "timestamp": "2026-11-30T06:58:43.022762Z"}` |

### PATCH `/api/v1/users/me`

Cập nhật họ tên của tôi

| HTTP | Mã lỗi | Tình huống | Request đã gọi | Xác thực | Phản hồi (rút gọn) |
|---|---|---|---|---|---|
| 200 | — | Đổi họ tên | `PATCH /api/v1/users/me` | token bạn đọc | `{"id": "e5c2deb7-ab3a-4ba7-a57f-ded08442f292", "fullName": "Nguyễn Văn Đọc", "email": "reader-7a3fc0@example.com", "role": "USER"}` |
| 400 | VALIDATION_FAILED | Thiếu trường bắt buộc | `PATCH /api/v1/users/me` | token bạn đọc | `{"status": 400, "code": "VALIDATION_FAILED", "message": "invalid request data", "timestamp": "2026-11-30T06:58:43.088657600Z", "fieldErrors": {"fullNa…` |
| 401 | UNAUTHORIZED | Không gửi token | `PATCH /api/v1/users/me` | không gửi token | `{"status": 401, "code": "UNAUTHORIZED", "message": "not authenticated or invalid token", "timestamp": "2026-11-30T06:58:43.024574500Z"}` |
| 403 | ACCOUNT_DISABLED | Tài khoản đã bị khóa | `PATCH /api/v1/users/me` | token tài khoản bị khóa | `{"status": 403, "code": "ACCOUNT_DISABLED", "message": "account is disabled", "timestamp": "2026-11-30T06:58:43.054668300Z"}` |

### POST `/api/v1/users/me/password`

Đổi mật khẩu (thu hồi các phiên khác)

| HTTP | Mã lỗi | Tình huống | Request đã gọi | Xác thực | Phản hồi (rút gọn) |
|---|---|---|---|---|---|
| 200 | — | Đổi mật khẩu đúng | `POST /api/v1/users/me/password` | token bạn đọc khác | `{"message": "Password changed. Other sessions have been signed out."}` |
| 400 | PASSWORD_MISMATCH | Mật khẩu hiện tại sai | `POST /api/v1/users/me/password` | token bạn đọc | `{"status": 400, "code": "PASSWORD_MISMATCH", "message": "current password is incorrect", "timestamp": "2026-11-30T06:58:34.856140600Z"}` |
| 400 | VALIDATION_FAILED | Thiếu trường bắt buộc | `POST /api/v1/users/me/password` | token bạn đọc | `{"status": 400, "code": "VALIDATION_FAILED", "message": "invalid request data", "timestamp": "2026-11-30T06:58:43.120142Z", "fieldErrors": {"newPasswo…` |
| 401 | UNAUTHORIZED | Không gửi token | `POST /api/v1/users/me/password` | không gửi token | `{"status": 401, "code": "UNAUTHORIZED", "message": "not authenticated or invalid token", "timestamp": "2026-11-30T06:58:43.090820900Z"}` |
| 403 | ACCOUNT_DISABLED | Tài khoản đã bị khóa | `POST /api/v1/users/me/password` | token tài khoản bị khóa | `{"status": 403, "code": "ACCOUNT_DISABLED", "message": "account is disabled", "timestamp": "2026-11-30T06:58:43.115435300Z"}` |
| 409 | GOOGLE_ACCOUNT_ONLY | Tài khoản chỉ đăng nhập bằng Google | `POST /api/v1/users/me/password` | token tài khoản Google | `{"status": 409, "code": "GOOGLE_ACCOUNT_ONLY", "message": "this account signs in with Google", "timestamp": "2026-11-30T06:58:34.698917400Z"}` |

## Mượn trả (bạn đọc)

### GET `/api/v1/users/me/loans`

Lịch sử mượn của tôi (lọc theo trạng thái)

| HTTP | Mã lỗi | Tình huống | Request đã gọi | Xác thực | Phản hồi (rút gọn) |
|---|---|---|---|---|---|
| 200 | — | Lọc lượt đang mượn | `GET /api/v1/users/me/loans?status=ACTIVE` | token bạn đọc | `{"content": [{"id": "704bb72f-cd8e-4fdd-8877-78bc44db6343", "bookId": "3b23f2e8-5475-4e24-bab0-ffa69eabecdb", "bookTitle": "Kiến trúc SOA 7a3fc0 (tái …` |
| 400 | SpringError | status không hợp lệ | `GET /api/v1/users/me/loans?status=abc` | token bạn đọc | `{"timestamp": "2026-11-30T06:58:43.179Z", "status": 400, "error": "Bad Request", "path": "/api/v1/users/me/loans"}` |
| 401 | UNAUTHORIZED | Không gửi token | `GET /api/v1/users/me/loans` | không gửi token | `{"status": 401, "code": "UNAUTHORIZED", "message": "not authenticated or invalid token", "timestamp": "2026-11-30T06:58:43.142884100Z"}` |
| 403 | ACCOUNT_DISABLED | Tài khoản đã bị khóa | `GET /api/v1/users/me/loans` | token tài khoản bị khóa | `{"status": 403, "code": "ACCOUNT_DISABLED", "message": "account is disabled", "timestamp": "2026-11-30T06:58:43.161297900Z"}` |

### POST `/api/v1/users/me/loans`

Mượn một cuốn sách

| HTTP | Mã lỗi | Tình huống | Request đã gọi | Xác thực | Phản hồi (rút gọn) |
|---|---|---|---|---|---|
| 201 | — | Sách còn bản | `POST /api/v1/users/me/loans` | token bạn đọc | `{"id": "704bb72f-cd8e-4fdd-8877-78bc44db6343", "bookId": "3b23f2e8-5475-4e24-bab0-ffa69eabecdb", "bookTitle": "Kiến trúc SOA 7a3fc0 (tái bản)", "userI…` |
| 400 | VALIDATION_FAILED | Thiếu trường bắt buộc | `POST /api/v1/users/me/loans` | token bạn đọc | `{"status": 400, "code": "VALIDATION_FAILED", "message": "invalid request data", "timestamp": "2026-11-30T06:58:43.188014600Z", "fieldErrors": {"bookId…` |
| 401 | UNAUTHORIZED | Không gửi token | `POST /api/v1/users/me/loans` | không gửi token | `{"status": 401, "code": "UNAUTHORIZED", "message": "not authenticated or invalid token", "timestamp": "2026-11-30T06:58:43.181429400Z"}` |
| 403 | ACCOUNT_DISABLED | Tài khoản đã bị khóa | `POST /api/v1/users/me/loans` | token tài khoản bị khóa | `{"status": 403, "code": "ACCOUNT_DISABLED", "message": "account is disabled", "timestamp": "2026-11-30T06:58:43.184701900Z"}` |
| 404 | BOOK_NOT_FOUND | Sách không tồn tại | `POST /api/v1/users/me/loans` | token bạn đọc | `{"status": 404, "code": "BOOK_NOT_FOUND", "message": "Book not found: 00000000-0000-0000-0000-000000000000", "timestamp": "2026-11-30T06:58:36.2413591…` |
| 409 | LOAN_ALREADY_OPEN | Đang mượn cuốn này | `POST /api/v1/users/me/loans` | token bạn đọc | `{"status": 409, "code": "LOAN_ALREADY_OPEN", "message": "user already has an open loan for this book", "timestamp": "2026-11-30T06:58:36.213173800Z"}` |
| 422 | BOOK_RETIRED | Sách đã ngừng lưu hành | `POST /api/v1/users/me/loans` | token bạn đọc | `{"status": 422, "code": "BOOK_RETIRED", "message": "retired books cannot be borrowed", "timestamp": "2026-11-30T06:58:35.657660500Z"}` |
| 422 | NO_COPIES_AVAILABLE | Sách đã hết bản | `POST /api/v1/users/me/loans` | token bạn đọc | `{"status": 422, "code": "NO_COPIES_AVAILABLE", "message": "no available copies", "timestamp": "2026-11-30T06:58:35.778898500Z"}` |

### POST `/api/v1/users/me/loans/{loanId}/return`

Gửi yêu cầu trả sách

| HTTP | Mã lỗi | Tình huống | Request đã gọi | Xác thực | Phản hồi (rút gọn) |
|---|---|---|---|---|---|
| 200 | — | Gửi yêu cầu trả | `POST /api/v1/users/me/loans/704bb72f-cd8e-4fdd-8877-78bc44db6343/return` | token bạn đọc | `{"id": "704bb72f-cd8e-4fdd-8877-78bc44db6343", "bookId": "3b23f2e8-5475-4e24-bab0-ffa69eabecdb", "bookTitle": "Kiến trúc SOA 7a3fc0 (tái bản)", "userI…` |
| 400 | SpringError | loanId không phải UUID | `POST /api/v1/users/me/loans/abc/return` | token bạn đọc | `{"timestamp": "2026-11-30T06:58:43.196Z", "status": 400, "error": "Bad Request", "path": "/api/v1/users/me/loans/abc/return"}` |
| 401 | UNAUTHORIZED | Không gửi token | `POST /api/v1/users/me/loans/704bb72f-cd8e-4fdd-8877-78bc44db6343/return` | không gửi token | `{"status": 401, "code": "UNAUTHORIZED", "message": "not authenticated or invalid token", "timestamp": "2026-11-30T06:58:43.189649Z"}` |
| 403 | ACCOUNT_DISABLED | Tài khoản đã bị khóa | `POST /api/v1/users/me/loans/704bb72f-cd8e-4fdd-8877-78bc44db6343/return` | token tài khoản bị khóa | `{"status": 403, "code": "ACCOUNT_DISABLED", "message": "account is disabled", "timestamp": "2026-11-30T06:58:43.192957800Z"}` |
| 404 | LOAN_NOT_FOUND | Lượt mượn của người khác | `POST /api/v1/users/me/loans/704bb72f-cd8e-4fdd-8877-78bc44db6343/return` | token bạn đọc khác | `{"status": 404, "code": "LOAN_NOT_FOUND", "message": "Loan not found: 704bb72f-cd8e-4fdd-8877-78bc44db6343", "timestamp": "2026-11-30T06:58:40.5457144…` |
| 409 | LOAN_ALREADY_CLOSED | Lượt mượn đã đóng | `POST /api/v1/users/me/loans/704bb72f-cd8e-4fdd-8877-78bc44db6343/return` | token bạn đọc | `{"status": 409, "code": "LOAN_ALREADY_CLOSED", "message": "loan is already closed", "timestamp": "2026-11-30T06:58:40.801420400Z"}` |

### POST `/api/v1/users/me/loans/{loanId}/renew`

Gia hạn lượt mượn (tối đa 1 lần)

| HTTP | Mã lỗi | Tình huống | Request đã gọi | Xác thực | Phản hồi (rút gọn) |
|---|---|---|---|---|---|
| 200 | — | Gia hạn lần đầu | `POST /api/v1/users/me/loans/704bb72f-cd8e-4fdd-8877-78bc44db6343/renew` | token bạn đọc | `{"id": "704bb72f-cd8e-4fdd-8877-78bc44db6343", "bookId": "3b23f2e8-5475-4e24-bab0-ffa69eabecdb", "bookTitle": "Kiến trúc SOA 7a3fc0 (tái bản)", "userI…` |
| 400 | SpringError | loanId không phải UUID | `POST /api/v1/users/me/loans/abc/renew` | token bạn đọc | `{"timestamp": "2026-11-30T06:58:43.275Z", "status": 400, "error": "Bad Request", "path": "/api/v1/users/me/loans/abc/renew"}` |
| 401 | UNAUTHORIZED | Không gửi token | `POST /api/v1/users/me/loans/704bb72f-cd8e-4fdd-8877-78bc44db6343/renew` | không gửi token | `{"status": 401, "code": "UNAUTHORIZED", "message": "not authenticated or invalid token", "timestamp": "2026-11-30T06:58:43.221341Z"}` |
| 403 | ACCOUNT_DISABLED | Tài khoản đã bị khóa | `POST /api/v1/users/me/loans/704bb72f-cd8e-4fdd-8877-78bc44db6343/renew` | token tài khoản bị khóa | `{"status": 403, "code": "ACCOUNT_DISABLED", "message": "account is disabled", "timestamp": "2026-11-30T06:58:43.243399400Z"}` |
| 404 | LOAN_NOT_FOUND | Lượt mượn không tồn tại | `POST /api/v1/users/me/loans/00000000-0000-0000-0000-000000000000/renew` | token bạn đọc | `{"status": 404, "code": "LOAN_NOT_FOUND", "message": "Loan not found: 00000000-0000-0000-0000-000000000000", "timestamp": "2026-11-30T06:58:40.843439Z…` |
| 409 | LOAN_NOT_RENEWABLE | Lượt mượn đã đóng | `POST /api/v1/users/me/loans/704bb72f-cd8e-4fdd-8877-78bc44db6343/renew` | token bạn đọc | `{"status": 409, "code": "LOAN_NOT_RENEWABLE", "message": "only active loans can be renewed", "timestamp": "2026-11-30T06:58:40.809350200Z"}` |
| 409 | RENEWAL_LIMIT_REACHED | Đã hết lượt gia hạn | `POST /api/v1/users/me/loans/704bb72f-cd8e-4fdd-8877-78bc44db6343/renew` | token bạn đọc | `{"status": 409, "code": "RENEWAL_LIMIT_REACHED", "message": "loan renewal limit reached", "timestamp": "2026-11-30T06:58:36.333774700Z"}` |

## Quyền đọc & cấp link canary

### GET `/api/v1/users/me/books/{bookId}/reading-access`

Kiểm tra quyền đọc/preview của sách

| HTTP | Mã lỗi | Tình huống | Request đã gọi | Xác thực | Phản hồi (rút gọn) |
|---|---|---|---|---|---|
| 200 | — | Đang mượn sách | `GET /api/v1/users/me/books/3b23f2e8-5475-4e24-bab0-ffa69eabecdb/reading-access` | token bạn đọc | `{"canRead": true, "canPreview": true, "loanId": "704bb72f-cd8e-4fdd-8877-78bc44db6343", "dueAt": "2026-12-28T06:58:36.182137Z", "hasFullFile": true, "…` |
| 400 | SpringError | bookId không phải UUID | `GET /api/v1/users/me/books/abc/reading-access` | token bạn đọc | `{"timestamp": "2026-11-30T06:58:43.337Z", "status": 400, "error": "Bad Request", "path": "/api/v1/users/me/books/abc/reading-access"}` |
| 401 | UNAUTHORIZED | Không gửi token | `GET /api/v1/users/me/books/3b23f2e8-5475-4e24-bab0-ffa69eabecdb/reading-access` | không gửi token | `{"status": 401, "code": "UNAUTHORIZED", "message": "not authenticated or invalid token", "timestamp": "2026-11-30T06:58:43.277845100Z"}` |
| 403 | ACCOUNT_DISABLED | Tài khoản đã bị khóa | `GET /api/v1/users/me/books/3b23f2e8-5475-4e24-bab0-ffa69eabecdb/reading-access` | token tài khoản bị khóa | `{"status": 403, "code": "ACCOUNT_DISABLED", "message": "account is disabled", "timestamp": "2026-11-30T06:58:43.303427Z"}` |
| 404 | BOOK_NOT_FOUND | Sách không tồn tại | `GET /api/v1/users/me/books/00000000-0000-0000-0000-000000000000/reading-access` | token bạn đọc | `{"status": 404, "code": "BOOK_NOT_FOUND", "message": "Book not found: 00000000-0000-0000-0000-000000000000", "timestamp": "2026-11-30T06:58:36.3922541…` |

### POST `/api/v1/users/me/books/{bookId}/access`

Cấp link đọc PDF có canary token

| HTTP | Mã lỗi | Tình huống | Request đã gọi | Xác thực | Phản hồi (rút gọn) |
|---|---|---|---|---|---|
| 200 | — | Đủ quyền đọc | `POST /api/v1/users/me/books/3b23f2e8-5475-4e24-bab0-ffa69eabecdb/access` | token bạn đọc | `{"url": "/api/v1/reader/files/<canary-token>", "expiresAt": "2026-11-30T07:28:36.428599100Z", "tokenSuffix": "G2iJow", "watermarkText": "reader-7a3fc0…` |
| 400 | SpringError | bookId không phải UUID | `POST /api/v1/users/me/books/abc/access` | token bạn đọc | `{"timestamp": "2026-11-30T06:58:43.382Z", "status": 400, "error": "Bad Request", "path": "/api/v1/users/me/books/abc/access"}` |
| 400 | VALIDATION_FAILED | Thiếu trường bắt buộc | `POST /api/v1/users/me/books/3b23f2e8-5475-4e24-bab0-ffa69eabecdb/access` | token bạn đọc | `{"status": 400, "code": "VALIDATION_FAILED", "message": "invalid request data", "timestamp": "2026-11-30T06:58:43.415313900Z", "fieldErrors": {"purpos…` |
| 401 | UNAUTHORIZED | Không gửi token | `POST /api/v1/users/me/books/3b23f2e8-5475-4e24-bab0-ffa69eabecdb/access` | không gửi token | `{"status": 401, "code": "UNAUTHORIZED", "message": "not authenticated or invalid token", "timestamp": "2026-11-30T06:58:43.361392Z"}` |
| 403 | ACCOUNT_DISABLED | Tài khoản đã bị khóa | `POST /api/v1/users/me/books/3b23f2e8-5475-4e24-bab0-ffa69eabecdb/access` | token tài khoản bị khóa | `{"status": 403, "code": "ACCOUNT_DISABLED", "message": "account is disabled", "timestamp": "2026-11-30T06:58:43.378714600Z"}` |
| 403 | LOAN_REQUIRED | Chưa mượn sách | `POST /api/v1/users/me/books/3b23f2e8-5475-4e24-bab0-ffa69eabecdb/access` | token bạn đọc | `{"status": 403, "code": "LOAN_REQUIRED", "message": "an active loan is required to read this book", "timestamp": "2026-11-30T06:58:36.160020900Z"}` |
| 404 | BOOK_NOT_FOUND | Sách không tồn tại | `POST /api/v1/users/me/books/00000000-0000-0000-0000-000000000000/access` | token bạn đọc | `{"status": 404, "code": "BOOK_NOT_FOUND", "message": "Book not found: 00000000-0000-0000-0000-000000000000", "timestamp": "2026-11-30T06:58:36.3989487…` |
| 409 | BOOK_FILE_NOT_AVAILABLE | Sách chưa có tệp PREVIEW | `POST /api/v1/users/me/books/3b23f2e8-5475-4e24-bab0-ffa69eabecdb/access` | token bạn đọc | `{"status": 409, "code": "BOOK_FILE_NOT_AVAILABLE", "message": "this book has no PDF for the requested purpose", "timestamp": "2026-11-30T06:58:35.9074…` |
| 429 | RATE_LIMITED | Quá 10 lần/phút | `POST /api/v1/users/me/books/3b23f2e8-5475-4e24-bab0-ffa69eabecdb/access` | token bạn đọc khác | `{"status": 429, "code": "RATE_LIMITED", "message": "too many requests; try again later", "timestamp": "2026-11-30T06:58:40.481790Z"}` |

## Đọc PDF bằng canary token

### GET `/api/v1/reader/files/{token}`

Stream PDF theo canary token

| HTTP | Mã lỗi | Tình huống | Request đã gọi | Xác thực | Phản hồi (rút gọn) |
|---|---|---|---|---|---|
| 200 | — | Token còn hạn, tải toàn bộ | `GET /api/v1/reader/files/<canary-token>` | không gửi token | `{"binary": true, "headers": {"Content-Type": "application/pdf", "Content-Length": "310", "Content-Disposition": "inline; filename*=UTF-8''giao-trinh.p…` |
| 200 | — | Token còn hạn, tải toàn bộ | `GET /api/v1/reader/files/<canary-token>` | không gửi token | `{"binary": true, "headers": {"Content-Type": "application/pdf", "Content-Length": "310", "Content-Disposition": "inline; filename*=UTF-8''giao-trinh.p…` |
| 206 | — | Tải 10 byte đầu | `GET /api/v1/reader/files/<canary-token> (Range: bytes=0-9)` | không gửi token | `{"binary": true, "headers": {"Content-Type": "application/pdf", "Content-Range": "bytes 0-9/310", "Content-Length": "10", "Content-Disposition": "inli…` |
| 206 | — | Tải 10 byte đầu | `GET /api/v1/reader/files/<canary-token> (Range: bytes=0-9)` | không gửi token | `{"binary": true, "headers": {"Content-Type": "application/pdf", "Content-Range": "bytes 0-9/310", "Content-Length": "10", "Content-Disposition": "inli…` |
| 401 | UNAUTHORIZED | Gửi kèm Bearer token không hợp lệ | `GET /api/v1/reader/files/<canary-token>` | token không hợp lệ | `{"status": 401, "code": "UNAUTHORIZED", "message": "not authenticated or invalid token", "timestamp": "2026-11-30T06:58:43.439307300Z"}` |
| 403 | CANARY_ACCESS_FORBIDDEN | Sách đã ngừng lưu hành | `GET /api/v1/reader/files/<canary-token>` | không gửi token | `{"status": 403, "code": "CANARY_ACCESS_FORBIDDEN", "message": "you are no longer allowed to read this book", "timestamp": "2026-11-30T06:58:37.2395769…` |
| 404 | CANARY_TOKEN_NOT_FOUND | Token không tồn tại | `GET /api/v1/reader/files/<canary-token>` | không gửi token | `{"status": 404, "code": "CANARY_TOKEN_NOT_FOUND", "message": "reading link not found", "timestamp": "2026-11-30T06:58:36.518063500Z"}` |
| 410 | CANARY_FILE_UNAVAILABLE | Tệp PDF không còn trên đĩa | `GET /api/v1/reader/files/<canary-token>` | không gửi token | `{"status": 410, "code": "CANARY_FILE_UNAVAILABLE", "message": "the stored PDF is no longer available", "timestamp": "2026-11-30T06:58:37.332630600Z"}` |
| 410 | CANARY_TOKEN_EXPIRED | Token đã hết hạn | `GET /api/v1/reader/files/<canary-token>` | không gửi token | `{"status": 410, "code": "CANARY_TOKEN_EXPIRED", "message": "reading link has expired", "timestamp": "2026-11-30T06:58:37.148350400Z"}` |
| 410 | CANARY_TOKEN_REVOKED | Token đã bị thu hồi | `GET /api/v1/reader/files/<canary-token>` | không gửi token | `{"status": 410, "code": "CANARY_TOKEN_REVOKED", "message": "reading link has been revoked", "timestamp": "2026-11-30T06:58:36.847319400Z"}` |
| 429 | RATE_LIMITED | Quá 120 request/phút | `GET /api/v1/reader/files/<canary-token>` | không gửi token | `{"status": 429, "code": "RATE_LIMITED", "message": "too many requests; try again later", "timestamp": "2026-11-30T06:58:40.198125400Z"}` |

### POST `/api/v1/reader/files/{token}/events`

Ghi sự kiện đọc (mở/đóng/tải lại/đáng ngờ)

| HTTP | Mã lỗi | Tình huống | Request đã gọi | Xác thực | Phản hồi (rút gọn) |
|---|---|---|---|---|---|
| 204 | — | Sự kiện mở sách | `POST /api/v1/reader/files/<canary-token>/events` | không gửi token | `(không có body)` |
| 204 | — | Sự kiện mở sách | `POST /api/v1/reader/files/<canary-token>/events` | không gửi token | `(không có body)` |
| 400 | SpringError | Thiếu tham số event | `POST /api/v1/reader/files/<canary-token>/events` | không gửi token | `{"timestamp": "2026-11-30T06:58:36.573Z", "status": 400, "error": "Bad Request", "path": "/api/v1/reader/files/<canary-token>/events"}` |
| 400 | VALIDATION_FAILED | Loại sự kiện không hợp lệ | `POST /api/v1/reader/files/<canary-token>/events` | không gửi token | `{"status": 400, "code": "VALIDATION_FAILED", "message": "invalid request data", "timestamp": "2026-11-30T06:58:36.551296500Z"}` |
| 401 | UNAUTHORIZED | Gửi kèm Bearer token không hợp lệ | `POST /api/v1/reader/files/<canary-token>/events` | token không hợp lệ | `{"status": 401, "code": "UNAUTHORIZED", "message": "not authenticated or invalid token", "timestamp": "2026-11-30T06:58:43.454030400Z"}` |

## Đánh giá sách (bạn đọc)

### POST `/api/v1/books/{bookId}/reviews`

Viết đánh giá sách đã mượn và đã trả

| HTTP | Mã lỗi | Tình huống | Request đã gọi | Xác thực | Phản hồi (rút gọn) |
|---|---|---|---|---|---|
| 201 | — | Đủ điều kiện | `POST /api/v1/books/3b23f2e8-5475-4e24-bab0-ffa69eabecdb/reviews` | token bạn đọc | `{"id": "18d7c40a-5de9-4a87-adf4-d3d1d5088b36", "bookId": "3b23f2e8-5475-4e24-bab0-ffa69eabecdb", "userId": "e5c2deb7-ab3a-4ba7-a57f-ded08442f292", "us…` |
| 400 | SpringError | bookId không phải UUID | `POST /api/v1/books/abc/reviews` | token bạn đọc | `{"timestamp": "2026-11-30T06:58:43.522Z", "status": 400, "error": "Bad Request", "path": "/api/v1/books/abc/reviews"}` |
| 400 | VALIDATION_FAILED | Thiếu trường bắt buộc | `POST /api/v1/books/3b23f2e8-5475-4e24-bab0-ffa69eabecdb/reviews` | token bạn đọc | `{"status": 400, "code": "VALIDATION_FAILED", "message": "invalid request data", "timestamp": "2026-11-30T06:58:43.551800500Z", "fieldErrors": {"rating…` |
| 401 | UNAUTHORIZED | Không gửi token | `POST /api/v1/books/3b23f2e8-5475-4e24-bab0-ffa69eabecdb/reviews` | không gửi token | `{"status": 401, "code": "UNAUTHORIZED", "message": "not authenticated or invalid token", "timestamp": "2026-11-30T06:58:43.469539400Z"}` |
| 403 | ACCOUNT_DISABLED | Tài khoản đã bị khóa | `POST /api/v1/books/3b23f2e8-5475-4e24-bab0-ffa69eabecdb/reviews` | token tài khoản bị khóa | `{"status": 403, "code": "ACCOUNT_DISABLED", "message": "account is disabled", "timestamp": "2026-11-30T06:58:43.488930300Z"}` |
| 403 | REVIEW_NOT_ELIGIBLE | Chưa từng trả cuốn sách | `POST /api/v1/books/826ee3c3-0b04-4322-9ce2-c5839f114bec/reviews` | token bạn đọc | `{"status": 403, "code": "REVIEW_NOT_ELIGIBLE", "message": "You must borrow and return this book before reviewing", "timestamp": "2026-11-30T06:58:41.4…` |
| 404 | BOOK_NOT_FOUND | Sách không tồn tại | `POST /api/v1/books/00000000-0000-0000-0000-000000000000/reviews` | token bạn đọc | `{"status": 404, "code": "BOOK_NOT_FOUND", "message": "Book not found: 00000000-0000-0000-0000-000000000000", "timestamp": "2026-11-30T06:58:41.4576918…` |
| 409 | REVIEW_ALREADY_EXISTS | Đã đánh giá cuốn này | `POST /api/v1/books/3b23f2e8-5475-4e24-bab0-ffa69eabecdb/reviews` | token bạn đọc | `{"status": 409, "code": "REVIEW_ALREADY_EXISTS", "message": "You have already reviewed this book", "timestamp": "2026-11-30T06:58:41.519027500Z"}` |
| 422 | COMMENT_LENGTH_INVALID | Bình luận ngắn hơn 10 ký tự | `POST /api/v1/books/3b23f2e8-5475-4e24-bab0-ffa69eabecdb/reviews` | token bạn đọc | `{"status": 422, "code": "COMMENT_LENGTH_INVALID", "message": "Comment must be between 10 and 1000 characters", "timestamp": "2026-11-30T06:58:41.42436…` |

### GET `/api/v1/books/{bookId}/reviews/eligibility`

Kiểm tra điều kiện viết đánh giá

| HTTP | Mã lỗi | Tình huống | Request đã gọi | Xác thực | Phản hồi (rút gọn) |
|---|---|---|---|---|---|
| 200 | — | Đã mượn và đã trả | `GET /api/v1/books/3b23f2e8-5475-4e24-bab0-ffa69eabecdb/reviews/eligibility` | token bạn đọc | `{"eligible": true, "alreadyReviewed": false, "reason": null}` |
| 400 | SpringError | bookId không phải UUID | `GET /api/v1/books/abc/reviews/eligibility` | token bạn đọc | `{"timestamp": "2026-11-30T06:58:43.616Z", "status": 400, "error": "Bad Request", "path": "/api/v1/books/abc/reviews/eligibility"}` |
| 401 | UNAUTHORIZED | Không gửi token | `GET /api/v1/books/3b23f2e8-5475-4e24-bab0-ffa69eabecdb/reviews/eligibility` | không gửi token | `{"status": 401, "code": "UNAUTHORIZED", "message": "not authenticated or invalid token", "timestamp": "2026-11-30T06:58:43.554444700Z"}` |
| 403 | ACCOUNT_DISABLED | Tài khoản đã bị khóa | `GET /api/v1/books/3b23f2e8-5475-4e24-bab0-ffa69eabecdb/reviews/eligibility` | token tài khoản bị khóa | `{"status": 403, "code": "ACCOUNT_DISABLED", "message": "account is disabled", "timestamp": "2026-11-30T06:58:43.582369400Z"}` |
| 404 | BOOK_NOT_FOUND | Sách không tồn tại | `GET /api/v1/books/00000000-0000-0000-0000-000000000000/reviews/eligibility` | token bạn đọc | `{"status": 404, "code": "BOOK_NOT_FOUND", "message": "Book not found: 00000000-0000-0000-0000-000000000000", "timestamp": "2026-11-30T06:58:41.4108879…` |

### GET `/api/v1/books/{bookId}/reviews/me`

Đánh giá của tôi cho một cuốn sách

| HTTP | Mã lỗi | Tình huống | Request đã gọi | Xác thực | Phản hồi (rút gọn) |
|---|---|---|---|---|---|
| 200 | — | Đã có đánh giá | `GET /api/v1/books/3b23f2e8-5475-4e24-bab0-ffa69eabecdb/reviews/me` | token bạn đọc | `{"id": "18d7c40a-5de9-4a87-adf4-d3d1d5088b36", "bookId": "3b23f2e8-5475-4e24-bab0-ffa69eabecdb", "userId": "e5c2deb7-ab3a-4ba7-a57f-ded08442f292", "us…` |
| 400 | SpringError | bookId không phải UUID | `GET /api/v1/books/abc/reviews/me` | token bạn đọc | `{"timestamp": "2026-11-30T06:58:43.658Z", "status": 400, "error": "Bad Request", "path": "/api/v1/books/abc/reviews/me"}` |
| 401 | UNAUTHORIZED | Không gửi token | `GET /api/v1/books/3b23f2e8-5475-4e24-bab0-ffa69eabecdb/reviews/me` | không gửi token | `{"status": 401, "code": "UNAUTHORIZED", "message": "not authenticated or invalid token", "timestamp": "2026-11-30T06:58:43.618652600Z"}` |
| 403 | ACCOUNT_DISABLED | Tài khoản đã bị khóa | `GET /api/v1/books/3b23f2e8-5475-4e24-bab0-ffa69eabecdb/reviews/me` | token tài khoản bị khóa | `{"status": 403, "code": "ACCOUNT_DISABLED", "message": "account is disabled", "timestamp": "2026-11-30T06:58:43.642790400Z"}` |
| 404 | — | Chưa viết đánh giá | `GET /api/v1/books/3b23f2e8-5475-4e24-bab0-ffa69eabecdb/reviews/me` | token bạn đọc | `(không có body)` |
| 404 | — | Chưa viết đánh giá | `GET /api/v1/books/3b23f2e8-5475-4e24-bab0-ffa69eabecdb/reviews/me` | token bạn đọc | `(không có body)` |

### GET `/api/v1/users/me/reviews`

Danh sách đánh giá của tôi

| HTTP | Mã lỗi | Tình huống | Request đã gọi | Xác thực | Phản hồi (rút gọn) |
|---|---|---|---|---|---|
| 200 | — | Có đánh giá | `GET /api/v1/users/me/reviews` | token bạn đọc | `{"content": [{"id": "18d7c40a-5de9-4a87-adf4-d3d1d5088b36", "bookId": "3b23f2e8-5475-4e24-bab0-ffa69eabecdb", "userId": "e5c2deb7-ab3a-4ba7-a57f-ded08…` |
| 401 | UNAUTHORIZED | Không gửi token | `GET /api/v1/users/me/reviews` | không gửi token | `{"status": 401, "code": "UNAUTHORIZED", "message": "not authenticated or invalid token", "timestamp": "2026-11-30T06:58:43.670779800Z"}` |
| 403 | ACCOUNT_DISABLED | Tài khoản đã bị khóa | `GET /api/v1/users/me/reviews` | token tài khoản bị khóa | `{"status": 403, "code": "ACCOUNT_DISABLED", "message": "account is disabled", "timestamp": "2026-11-30T06:58:43.688329200Z"}` |

### PUT `/api/v1/reviews/{reviewId}`

Sửa đánh giá của tôi

| HTTP | Mã lỗi | Tình huống | Request đã gọi | Xác thực | Phản hồi (rút gọn) |
|---|---|---|---|---|---|
| 200 | — | Chủ đánh giá sửa | `PUT /api/v1/reviews/18d7c40a-5de9-4a87-adf4-d3d1d5088b36` | token bạn đọc | `{"id": "18d7c40a-5de9-4a87-adf4-d3d1d5088b36", "bookId": "3b23f2e8-5475-4e24-bab0-ffa69eabecdb", "userId": "e5c2deb7-ab3a-4ba7-a57f-ded08442f292", "us…` |
| 400 | SpringError | reviewId không phải UUID | `PUT /api/v1/reviews/abc` | token bạn đọc | `{"timestamp": "2026-11-30T06:58:43.724Z", "status": 400, "error": "Bad Request", "path": "/api/v1/reviews/abc"}` |
| 400 | VALIDATION_FAILED | Thiếu trường bắt buộc | `PUT /api/v1/reviews/00000000-0000-0000-0000-000000000000` | token bạn đọc | `{"status": 400, "code": "VALIDATION_FAILED", "message": "invalid request data", "timestamp": "2026-11-30T06:58:43.753567100Z", "fieldErrors": {"rating…` |
| 401 | UNAUTHORIZED | Không gửi token | `PUT /api/v1/reviews/00000000-0000-0000-0000-000000000000` | không gửi token | `{"status": 401, "code": "UNAUTHORIZED", "message": "not authenticated or invalid token", "timestamp": "2026-11-30T06:58:43.701579300Z"}` |
| 403 | ACCOUNT_DISABLED | Tài khoản đã bị khóa | `PUT /api/v1/reviews/00000000-0000-0000-0000-000000000000` | token tài khoản bị khóa | `{"status": 403, "code": "ACCOUNT_DISABLED", "message": "account is disabled", "timestamp": "2026-11-30T06:58:43.719237400Z"}` |
| 403 | REVIEW_FORBIDDEN | Sửa đánh giá của người khác | `PUT /api/v1/reviews/18d7c40a-5de9-4a87-adf4-d3d1d5088b36` | token bạn đọc khác | `{"status": 403, "code": "REVIEW_FORBIDDEN", "message": "You are not allowed to modify this review", "timestamp": "2026-11-30T06:58:41.657293600Z"}` |
| 404 | REVIEW_NOT_FOUND | Đánh giá không tồn tại | `PUT /api/v1/reviews/00000000-0000-0000-0000-000000000000` | token bạn đọc | `{"status": 404, "code": "REVIEW_NOT_FOUND", "message": "Review not found: 00000000-0000-0000-0000-000000000000", "timestamp": "2026-11-30T06:58:41.693…` |
| 422 | COMMENT_LENGTH_INVALID | Bình luận ngắn hơn 10 ký tự | `PUT /api/v1/reviews/18d7c40a-5de9-4a87-adf4-d3d1d5088b36` | token bạn đọc | `{"status": 422, "code": "COMMENT_LENGTH_INVALID", "message": "Comment must be between 10 and 1000 characters", "timestamp": "2026-11-30T06:58:41.62920…` |
| 422 | REVIEW_INACTIVE | Đánh giá đang bị ẩn | `PUT /api/v1/reviews/18d7c40a-5de9-4a87-adf4-d3d1d5088b36` | token bạn đọc | `{"status": 422, "code": "REVIEW_INACTIVE", "message": "cannot update an inactive or hidden review", "timestamp": "2026-11-30T06:58:41.873876900Z"}` |

### DELETE `/api/v1/reviews/{reviewId}`

Xóa đánh giá của tôi

| HTTP | Mã lỗi | Tình huống | Request đã gọi | Xác thực | Phản hồi (rút gọn) |
|---|---|---|---|---|---|
| 204 | — | Chủ đánh giá xóa | `DELETE /api/v1/reviews/18d7c40a-5de9-4a87-adf4-d3d1d5088b36` | token bạn đọc | `(không có body)` |
| 204 | — | Chủ đánh giá xóa | `DELETE /api/v1/reviews/18d7c40a-5de9-4a87-adf4-d3d1d5088b36` | token bạn đọc | `(không có body)` |
| 400 | SpringError | reviewId không phải UUID | `DELETE /api/v1/reviews/abc` | token bạn đọc | `{"timestamp": "2026-11-30T06:58:43.788Z", "status": 400, "error": "Bad Request", "path": "/api/v1/reviews/abc"}` |
| 401 | UNAUTHORIZED | Không gửi token | `DELETE /api/v1/reviews/00000000-0000-0000-0000-000000000000` | không gửi token | `{"status": 401, "code": "UNAUTHORIZED", "message": "not authenticated or invalid token", "timestamp": "2026-11-30T06:58:43.755790100Z"}` |
| 403 | ACCOUNT_DISABLED | Tài khoản đã bị khóa | `DELETE /api/v1/reviews/00000000-0000-0000-0000-000000000000` | token tài khoản bị khóa | `{"status": 403, "code": "ACCOUNT_DISABLED", "message": "account is disabled", "timestamp": "2026-11-30T06:58:43.782031500Z"}` |
| 403 | REVIEW_FORBIDDEN | Xóa đánh giá của người khác | `DELETE /api/v1/reviews/18d7c40a-5de9-4a87-adf4-d3d1d5088b36` | token bạn đọc khác | `{"status": 403, "code": "REVIEW_FORBIDDEN", "message": "You are not allowed to modify this review", "timestamp": "2026-11-30T06:58:41.687916900Z"}` |
| 404 | REVIEW_NOT_FOUND | Đánh giá không tồn tại | `DELETE /api/v1/reviews/00000000-0000-0000-0000-000000000000` | token bạn đọc | `{"status": 404, "code": "REVIEW_NOT_FOUND", "message": "Review not found: 00000000-0000-0000-0000-000000000000", "timestamp": "2026-11-30T06:58:41.718…` |

## Sự kiện bảo mật (bạn đọc)

### POST `/api/v1/security-events`

Báo một sự kiện bảo mật từ trình duyệt

| HTTP | Mã lỗi | Tình huống | Request đã gọi | Xác thực | Phản hồi (rút gọn) |
|---|---|---|---|---|---|
| 202 | — | Trình duyệt báo thao tác in | `POST /api/v1/security-events` | token bạn đọc | `{"id": "0efcc25b-6243-4f29-a8b7-cae142daab99", "userId": "e5c2deb7-ab3a-4ba7-a57f-ded08442f292", "userEmail": "reader-7a3fc0@example.com", "eventType"…` |
| 400 | VALIDATION_FAILED | Thiếu trường bắt buộc | `POST /api/v1/security-events` | token bạn đọc | `{"status": 400, "code": "VALIDATION_FAILED", "message": "invalid request data", "timestamp": "2026-11-30T06:58:43.831205Z", "fieldErrors": {"severity"…` |
| 401 | UNAUTHORIZED | Không gửi token | `POST /api/v1/security-events` | không gửi token | `{"status": 401, "code": "UNAUTHORIZED", "message": "not authenticated or invalid token", "timestamp": "2026-11-30T06:58:43.809611300Z"}` |
| 403 | ACCOUNT_DISABLED | Tài khoản đã bị khóa | `POST /api/v1/security-events` | token tài khoản bị khóa | `{"status": 403, "code": "ACCOUNT_DISABLED", "message": "account is disabled", "timestamp": "2026-11-30T06:58:43.826892900Z"}` |

## Quản trị — Sách

### GET `/api/v1/admin/books`

Danh sách sách cho quản trị

| HTTP | Mã lỗi | Tình huống | Request đã gọi | Xác thực | Phản hồi (rút gọn) |
|---|---|---|---|---|---|
| 200 | — | Tìm theo tên | `GET /api/v1/admin/books?q=7a3fc0` | token ADMIN | `{"content": [{"id": "3b23f2e8-5475-4e24-bab0-ffa69eabecdb", "isbn13": "9780008011712", "title": "Kiến trúc SOA 7a3fc0 (tái bản)", "subtitle": null, "d…` |
| 401 | UNAUTHORIZED | Không gửi token | `GET /api/v1/admin/books` | không gửi token | `{"status": 401, "code": "UNAUTHORIZED", "message": "not authenticated or invalid token", "timestamp": "2026-11-30T06:58:43.854759100Z"}` |
| 403 | ACCOUNT_DISABLED | Tài khoản đã bị khóa | `GET /api/v1/admin/books` | token tài khoản bị khóa | `{"status": 403, "code": "ACCOUNT_DISABLED", "message": "account is disabled", "timestamp": "2026-11-30T06:58:43.859093400Z"}` |
| 403 | FORBIDDEN | Token không có quyền ADMIN | `GET /api/v1/admin/books` | token bạn đọc | `{"status": 403, "code": "FORBIDDEN", "message": "access denied", "timestamp": "2026-11-30T06:58:43.863933600Z"}` |

### POST `/api/v1/admin/books`

Thêm sách mới

| HTTP | Mã lỗi | Tình huống | Request đã gọi | Xác thực | Phản hồi (rút gọn) |
|---|---|---|---|---|---|
| 201 | — | Đủ thông tin hợp lệ | `POST /api/v1/admin/books` | token ADMIN | `{"id": "3b23f2e8-5475-4e24-bab0-ffa69eabecdb", "isbn13": "9780008011712", "title": "Kiến trúc SOA 7a3fc0", "subtitle": null, "description": null, "lan…` |
| 400 | VALIDATION_FAILED | Thiếu trường bắt buộc | `POST /api/v1/admin/books` | token ADMIN | `{"status": 400, "code": "VALIDATION_FAILED", "message": "invalid request data", "timestamp": "2026-11-30T06:58:43.882847800Z"}` |
| 401 | UNAUTHORIZED | Không gửi token | `POST /api/v1/admin/books` | không gửi token | `{"status": 401, "code": "UNAUTHORIZED", "message": "not authenticated or invalid token", "timestamp": "2026-11-30T06:58:43.866126500Z"}` |
| 403 | ACCOUNT_DISABLED | Tài khoản đã bị khóa | `POST /api/v1/admin/books` | token tài khoản bị khóa | `{"status": 403, "code": "ACCOUNT_DISABLED", "message": "account is disabled", "timestamp": "2026-11-30T06:58:43.871001200Z"}` |
| 403 | FORBIDDEN | Token không có quyền ADMIN | `POST /api/v1/admin/books` | token bạn đọc | `{"status": 403, "code": "FORBIDDEN", "message": "access denied", "timestamp": "2026-11-30T06:58:43.876918400Z"}` |
| 409 | ISBN13_ALREADY_EXISTS | ISBN-13 đã thuộc sách khác | `POST /api/v1/admin/books` | token ADMIN | `{"status": 409, "code": "ISBN13_ALREADY_EXISTS", "message": "a book with this isbn13 already exists", "timestamp": "2026-11-30T06:58:35.363883300Z"}` |
| 422 | ISBN13_INVALID | ISBN-13 không phải 13 chữ số | `POST /api/v1/admin/books` | token ADMIN | `{"status": 422, "code": "ISBN13_INVALID", "message": "isbn13 must be exactly 13 digits", "timestamp": "2026-11-30T06:58:35.389188700Z"}` |
| 422 | PUBLISHED_YEAR_INVALID | Năm xuất bản ngoài khoảng | `POST /api/v1/admin/books` | token ADMIN | `{"status": 422, "code": "PUBLISHED_YEAR_INVALID", "message": "publishedYear is out of range", "timestamp": "2026-11-30T06:58:35.421142700Z"}` |

### PUT `/api/v1/admin/books/{bookId}`

Cập nhật thông tin sách

| HTTP | Mã lỗi | Tình huống | Request đã gọi | Xác thực | Phản hồi (rút gọn) |
|---|---|---|---|---|---|
| 200 | — | Cập nhật thông tin | `PUT /api/v1/admin/books/3b23f2e8-5475-4e24-bab0-ffa69eabecdb` | token ADMIN | `{"id": "3b23f2e8-5475-4e24-bab0-ffa69eabecdb", "isbn13": "9780008011712", "title": "Kiến trúc SOA 7a3fc0 (tái bản)", "subtitle": null, "description": …` |
| 400 | SpringError | bookId không phải UUID | `PUT /api/v1/admin/books/abc` | token ADMIN | `{"timestamp": "2026-11-30T06:58:43.921Z", "status": 400, "error": "Bad Request", "path": "/api/v1/admin/books/abc"}` |
| 400 | VALIDATION_FAILED | Thiếu trường bắt buộc | `PUT /api/v1/admin/books/3b23f2e8-5475-4e24-bab0-ffa69eabecdb` | token ADMIN | `{"status": 400, "code": "VALIDATION_FAILED", "message": "invalid request data", "timestamp": "2026-11-30T06:58:43.925988Z"}` |
| 401 | UNAUTHORIZED | Không gửi token | `PUT /api/v1/admin/books/3b23f2e8-5475-4e24-bab0-ffa69eabecdb` | không gửi token | `{"status": 401, "code": "UNAUTHORIZED", "message": "not authenticated or invalid token", "timestamp": "2026-11-30T06:58:43.885049600Z"}` |
| 403 | ACCOUNT_DISABLED | Tài khoản đã bị khóa | `PUT /api/v1/admin/books/3b23f2e8-5475-4e24-bab0-ffa69eabecdb` | token tài khoản bị khóa | `{"status": 403, "code": "ACCOUNT_DISABLED", "message": "account is disabled", "timestamp": "2026-11-30T06:58:43.890980900Z"}` |
| 403 | FORBIDDEN | Token không có quyền ADMIN | `PUT /api/v1/admin/books/3b23f2e8-5475-4e24-bab0-ffa69eabecdb` | token bạn đọc | `{"status": 403, "code": "FORBIDDEN", "message": "access denied", "timestamp": "2026-11-30T06:58:43.898158400Z"}` |
| 404 | BOOK_NOT_FOUND | Sách không tồn tại | `PUT /api/v1/admin/books/00000000-0000-0000-0000-000000000000` | token ADMIN | `{"status": 404, "code": "BOOK_NOT_FOUND", "message": "Book not found: 00000000-0000-0000-0000-000000000000", "timestamp": "2026-11-30T06:58:35.4989471…` |
| 422 | ISBN13_INVALID | ISBN-13 không phải 13 chữ số | `PUT /api/v1/admin/books/826ee3c3-0b04-4322-9ce2-c5839f114bec` | token ADMIN | `{"status": 422, "code": "ISBN13_INVALID", "message": "isbn13 must be exactly 13 digits", "timestamp": "2026-11-30T06:58:35.469827100Z"}` |
| 422 | PUBLISHED_YEAR_INVALID | Năm xuất bản ngoài khoảng | `PUT /api/v1/admin/books/826ee3c3-0b04-4322-9ce2-c5839f114bec` | token ADMIN | `{"status": 422, "code": "PUBLISHED_YEAR_INVALID", "message": "publishedYear is out of range", "timestamp": "2026-11-30T06:58:35.477007Z"}` |
| 500 | SpringError | ISBN-13 đã thuộc sách khác | `PUT /api/v1/admin/books/826ee3c3-0b04-4322-9ce2-c5839f114bec` | token ADMIN | `{"timestamp": "2026-11-30T06:58:35.461Z", "status": 500, "error": "Internal Server Error", "path": "/api/v1/admin/books/826ee3c3-0b04-4322-9ce2-c5839f…` |

### PATCH `/api/v1/admin/books/{bookId}/copies`

Điều chỉnh số bản và số bản còn

| HTTP | Mã lỗi | Tình huống | Request đã gọi | Xác thực | Phản hồi (rút gọn) |
|---|---|---|---|---|---|
| 200 | — | Số bản hợp lệ | `PATCH /api/v1/admin/books/3b23f2e8-5475-4e24-bab0-ffa69eabecdb/copies` | token ADMIN | `{"id": "3b23f2e8-5475-4e24-bab0-ffa69eabecdb", "isbn13": "9780008011712", "title": "Kiến trúc SOA 7a3fc0 (tái bản)", "subtitle": null, "description": …` |
| 400 | SpringError | bookId không phải UUID | `PATCH /api/v1/admin/books/abc/copies` | token ADMIN | `{"timestamp": "2026-11-30T06:58:44.026Z", "status": 400, "error": "Bad Request", "path": "/api/v1/admin/books/abc/copies"}` |
| 400 | VALIDATION_FAILED | JSON sai cú pháp | `PATCH /api/v1/admin/books/3b23f2e8-5475-4e24-bab0-ffa69eabecdb/copies` | token ADMIN | `{"status": 400, "code": "VALIDATION_FAILED", "message": "invalid request data", "timestamp": "2026-11-30T06:58:44.057266200Z"}` |
| 401 | UNAUTHORIZED | Không gửi token | `PATCH /api/v1/admin/books/3b23f2e8-5475-4e24-bab0-ffa69eabecdb/copies` | không gửi token | `{"status": 401, "code": "UNAUTHORIZED", "message": "not authenticated or invalid token", "timestamp": "2026-11-30T06:58:43.946027600Z"}` |
| 403 | ACCOUNT_DISABLED | Tài khoản đã bị khóa | `PATCH /api/v1/admin/books/3b23f2e8-5475-4e24-bab0-ffa69eabecdb/copies` | token tài khoản bị khóa | `{"status": 403, "code": "ACCOUNT_DISABLED", "message": "account is disabled", "timestamp": "2026-11-30T06:58:43.964273600Z"}` |
| 403 | FORBIDDEN | Token không có quyền ADMIN | `PATCH /api/v1/admin/books/3b23f2e8-5475-4e24-bab0-ffa69eabecdb/copies` | token bạn đọc | `{"status": 403, "code": "FORBIDDEN", "message": "access denied", "timestamp": "2026-11-30T06:58:43.994712Z"}` |
| 404 | BOOK_NOT_FOUND | Sách không tồn tại | `PATCH /api/v1/admin/books/00000000-0000-0000-0000-000000000000/copies` | token ADMIN | `{"status": 404, "code": "BOOK_NOT_FOUND", "message": "Book not found: 00000000-0000-0000-0000-000000000000", "timestamp": "2026-11-30T06:58:35.5943522…` |
| 422 | INVALID_COPY_COUNTS | Số bản còn lớn hơn tổng số | `PATCH /api/v1/admin/books/3b23f2e8-5475-4e24-bab0-ffa69eabecdb/copies` | token ADMIN | `{"status": 422, "code": "INVALID_COPY_COUNTS", "message": "availableCopies must be between 0 and totalCopies", "timestamp": "2026-11-30T06:58:35.56390…` |

### POST `/api/v1/admin/books/{bookId}/retire`

Ngừng lưu hành sách

| HTTP | Mã lỗi | Tình huống | Request đã gọi | Xác thực | Phản hồi (rút gọn) |
|---|---|---|---|---|---|
| 200 | — | Ngừng lưu hành | `POST /api/v1/admin/books/3b23f2e8-5475-4e24-bab0-ffa69eabecdb/retire` | token ADMIN | `{"id": "3b23f2e8-5475-4e24-bab0-ffa69eabecdb", "isbn13": "9780008011712", "title": "Kiến trúc SOA 7a3fc0 (tái bản)", "subtitle": null, "description": …` |
| 400 | SpringError | bookId không phải UUID | `POST /api/v1/admin/books/abc/retire` | token ADMIN | `{"timestamp": "2026-11-30T06:58:44.118Z", "status": 400, "error": "Bad Request", "path": "/api/v1/admin/books/abc/retire"}` |
| 401 | UNAUTHORIZED | Không gửi token | `POST /api/v1/admin/books/3b23f2e8-5475-4e24-bab0-ffa69eabecdb/retire` | không gửi token | `{"status": 401, "code": "UNAUTHORIZED", "message": "not authenticated or invalid token", "timestamp": "2026-11-30T06:58:44.061786800Z"}` |
| 403 | ACCOUNT_DISABLED | Tài khoản đã bị khóa | `POST /api/v1/admin/books/3b23f2e8-5475-4e24-bab0-ffa69eabecdb/retire` | token tài khoản bị khóa | `{"status": 403, "code": "ACCOUNT_DISABLED", "message": "account is disabled", "timestamp": "2026-11-30T06:58:44.088147600Z"}` |
| 403 | FORBIDDEN | Token không có quyền ADMIN | `POST /api/v1/admin/books/3b23f2e8-5475-4e24-bab0-ffa69eabecdb/retire` | token bạn đọc | `{"status": 403, "code": "FORBIDDEN", "message": "access denied", "timestamp": "2026-11-30T06:58:44.091873300Z"}` |
| 404 | BOOK_NOT_FOUND | Sách không tồn tại | `POST /api/v1/admin/books/00000000-0000-0000-0000-000000000000/retire` | token ADMIN | `{"status": 404, "code": "BOOK_NOT_FOUND", "message": "Book not found: 00000000-0000-0000-0000-000000000000", "timestamp": "2026-11-30T06:58:35.7171711…` |

### POST `/api/v1/admin/books/{bookId}/activate`

Kích hoạt lại sách

| HTTP | Mã lỗi | Tình huống | Request đã gọi | Xác thực | Phản hồi (rút gọn) |
|---|---|---|---|---|---|
| 200 | — | Kích hoạt lại | `POST /api/v1/admin/books/3b23f2e8-5475-4e24-bab0-ffa69eabecdb/activate` | token ADMIN | `{"id": "3b23f2e8-5475-4e24-bab0-ffa69eabecdb", "isbn13": "9780008011712", "title": "Kiến trúc SOA 7a3fc0 (tái bản)", "subtitle": null, "description": …` |
| 400 | SpringError | bookId không phải UUID | `POST /api/v1/admin/books/abc/activate` | token ADMIN | `{"timestamp": "2026-11-30T06:58:44.161Z", "status": 400, "error": "Bad Request", "path": "/api/v1/admin/books/abc/activate"}` |
| 401 | UNAUTHORIZED | Không gửi token | `POST /api/v1/admin/books/3b23f2e8-5475-4e24-bab0-ffa69eabecdb/activate` | không gửi token | `{"status": 401, "code": "UNAUTHORIZED", "message": "not authenticated or invalid token", "timestamp": "2026-11-30T06:58:44.130144Z"}` |
| 403 | ACCOUNT_DISABLED | Tài khoản đã bị khóa | `POST /api/v1/admin/books/3b23f2e8-5475-4e24-bab0-ffa69eabecdb/activate` | token tài khoản bị khóa | `{"status": 403, "code": "ACCOUNT_DISABLED", "message": "account is disabled", "timestamp": "2026-11-30T06:58:44.150790700Z"}` |
| 403 | FORBIDDEN | Token không có quyền ADMIN | `POST /api/v1/admin/books/3b23f2e8-5475-4e24-bab0-ffa69eabecdb/activate` | token bạn đọc | `{"status": 403, "code": "FORBIDDEN", "message": "access denied", "timestamp": "2026-11-30T06:58:44.155651200Z"}` |
| 404 | BOOK_NOT_FOUND | Sách không tồn tại | `POST /api/v1/admin/books/00000000-0000-0000-0000-000000000000/activate` | token ADMIN | `{"status": 404, "code": "BOOK_NOT_FOUND", "message": "Book not found: 00000000-0000-0000-0000-000000000000", "timestamp": "2026-11-30T06:58:35.722810Z…` |

## Quản trị — Tệp PDF

### GET `/api/v1/admin/books/{bookId}/files`

Danh sách tệp PDF của sách

| HTTP | Mã lỗi | Tình huống | Request đã gọi | Xác thực | Phản hồi (rút gọn) |
|---|---|---|---|---|---|
| 200 | — | Danh sách tệp | `GET /api/v1/admin/books/3b23f2e8-5475-4e24-bab0-ffa69eabecdb/files` | token ADMIN | `[{"id": "5dfa71b9-a71d-42d4-9982-3145cc513dcd", "kind": "PREVIEW", "originalName": "giao-trinh.pdf", "contentType": "application/pdf", "sizeBytes": 31…` |
| 400 | SpringError | bookId không phải UUID | `GET /api/v1/admin/books/abc/files` | token ADMIN | `{"timestamp": "2026-11-30T06:58:44.200Z", "status": 400, "error": "Bad Request", "path": "/api/v1/admin/books/abc/files"}` |
| 401 | UNAUTHORIZED | Không gửi token | `GET /api/v1/admin/books/3b23f2e8-5475-4e24-bab0-ffa69eabecdb/files` | không gửi token | `{"status": 401, "code": "UNAUTHORIZED", "message": "not authenticated or invalid token", "timestamp": "2026-11-30T06:58:44.163815100Z"}` |
| 403 | ACCOUNT_DISABLED | Tài khoản đã bị khóa | `GET /api/v1/admin/books/3b23f2e8-5475-4e24-bab0-ffa69eabecdb/files` | token tài khoản bị khóa | `{"status": 403, "code": "ACCOUNT_DISABLED", "message": "account is disabled", "timestamp": "2026-11-30T06:58:44.169260700Z"}` |
| 403 | FORBIDDEN | Token không có quyền ADMIN | `GET /api/v1/admin/books/3b23f2e8-5475-4e24-bab0-ffa69eabecdb/files` | token bạn đọc | `{"status": 403, "code": "FORBIDDEN", "message": "access denied", "timestamp": "2026-11-30T06:58:44.196026500Z"}` |
| 404 | BOOK_NOT_FOUND | Sách không tồn tại | `GET /api/v1/admin/books/00000000-0000-0000-0000-000000000000/files` | token ADMIN | `{"status": 404, "code": "BOOK_NOT_FOUND", "message": "Book not found: 00000000-0000-0000-0000-000000000000", "timestamp": "2026-11-30T06:58:36.0866345…` |

### POST `/api/v1/admin/books/{bookId}/files`

Upload PDF preview/full (multipart)

| HTTP | Mã lỗi | Tình huống | Request đã gọi | Xác thực | Phản hồi (rút gọn) |
|---|---|---|---|---|---|
| 201 | — | PDF hợp lệ | `POST /api/v1/admin/books/3b23f2e8-5475-4e24-bab0-ffa69eabecdb/files` | token ADMIN | `{"id": "e8655eb1-ba7b-4cd5-a3c9-971780b62a9a", "kind": "FULL", "originalName": "giao-trinh.pdf", "contentType": "application/pdf", "sizeBytes": 310, "…` |
| 400 | SpringError | Thiếu phần kind | `POST /api/v1/admin/books/3b23f2e8-5475-4e24-bab0-ffa69eabecdb/files` | token ADMIN | `{"timestamp": "2026-11-30T06:58:44.246Z", "status": 400, "error": "Bad Request", "path": "/api/v1/admin/books/3b23f2e8-5475-4e24-bab0-ffa69eabecdb/fil…` |
| 401 | UNAUTHORIZED | Không gửi token | `POST /api/v1/admin/books/3b23f2e8-5475-4e24-bab0-ffa69eabecdb/files` | không gửi token | `{"status": 401, "code": "UNAUTHORIZED", "message": "not authenticated or invalid token", "timestamp": "2026-11-30T06:58:44.202526Z"}` |
| 403 | ACCOUNT_DISABLED | Tài khoản đã bị khóa | `POST /api/v1/admin/books/3b23f2e8-5475-4e24-bab0-ffa69eabecdb/files` | token tài khoản bị khóa | `{"status": 403, "code": "ACCOUNT_DISABLED", "message": "account is disabled", "timestamp": "2026-11-30T06:58:44.224843600Z"}` |
| 403 | FORBIDDEN | Token không có quyền ADMIN | `POST /api/v1/admin/books/3b23f2e8-5475-4e24-bab0-ffa69eabecdb/files` | token bạn đọc | `{"status": 403, "code": "FORBIDDEN", "message": "access denied", "timestamp": "2026-11-30T06:58:44.239782300Z"}` |
| 404 | BOOK_NOT_FOUND | Sách không tồn tại | `POST /api/v1/admin/books/00000000-0000-0000-0000-000000000000/files` | token ADMIN | `{"status": 404, "code": "BOOK_NOT_FOUND", "message": "Book not found: 00000000-0000-0000-0000-000000000000", "timestamp": "2026-11-30T06:58:36.0320558…` |
| 413 | BOOK_FILE_TOO_LARGE | Tệp vượt giới hạn (lúc thử đặt 1 MB) | `POST /api/v1/admin/books/3b23f2e8-5475-4e24-bab0-ffa69eabecdb/files` | token ADMIN | `{"status": 413, "code": "BOOK_FILE_TOO_LARGE", "message": "file exceeds the allowed size", "timestamp": "2026-11-30T06:58:36.022134700Z"}` |
| 415 | BOOK_FILE_TYPE_UNSUPPORTED | Tệp không phải PDF | `POST /api/v1/admin/books/3b23f2e8-5475-4e24-bab0-ffa69eabecdb/files` | token ADMIN | `{"status": 415, "code": "BOOK_FILE_TYPE_UNSUPPORTED", "message": "only application/pdf is accepted", "timestamp": "2026-11-30T06:58:35.981150Z"}` |
| 422 | BOOK_FILE_INVALID | Nội dung không đọc được như PDF | `POST /api/v1/admin/books/3b23f2e8-5475-4e24-bab0-ffa69eabecdb/files` | token ADMIN | `{"status": 422, "code": "BOOK_FILE_INVALID", "message": "file is not a valid PDF", "timestamp": "2026-11-30T06:58:36.014093300Z"}` |

### DELETE `/api/v1/admin/books/{bookId}/files/{fileId}`

Lưu trữ tệp PDF

| HTTP | Mã lỗi | Tình huống | Request đã gọi | Xác thực | Phản hồi (rút gọn) |
|---|---|---|---|---|---|
| 204 | — | Lưu trữ tệp | `DELETE /api/v1/admin/books/3b23f2e8-5475-4e24-bab0-ffa69eabecdb/files/5dfa71b9-a71d-42d4-9982-3145cc513dcd` | token ADMIN | `(không có body)` |
| 204 | — | Lưu trữ tệp | `DELETE /api/v1/admin/books/3b23f2e8-5475-4e24-bab0-ffa69eabecdb/files/5dfa71b9-a71d-42d4-9982-3145cc513dcd` | token ADMIN | `(không có body)` |
| 400 | SpringError | bookId không phải UUID | `DELETE /api/v1/admin/books/abc/files/e8655eb1-ba7b-4cd5-a3c9-971780b62a9a` | token ADMIN | `{"timestamp": "2026-11-30T06:58:44.318Z", "status": 400, "error": "Bad Request", "path": "/api/v1/admin/books/abc/files/e8655eb1-ba7b-4cd5-a3c9-971780…` |
| 401 | UNAUTHORIZED | Không gửi token | `DELETE /api/v1/admin/books/3b23f2e8-5475-4e24-bab0-ffa69eabecdb/files/e8655eb1-ba7b-4cd5-a3c9-971780b62a9a` | không gửi token | `{"status": 401, "code": "UNAUTHORIZED", "message": "not authenticated or invalid token", "timestamp": "2026-11-30T06:58:44.268209900Z"}` |
| 403 | ACCOUNT_DISABLED | Tài khoản đã bị khóa | `DELETE /api/v1/admin/books/3b23f2e8-5475-4e24-bab0-ffa69eabecdb/files/e8655eb1-ba7b-4cd5-a3c9-971780b62a9a` | token tài khoản bị khóa | `{"status": 403, "code": "ACCOUNT_DISABLED", "message": "account is disabled", "timestamp": "2026-11-30T06:58:44.287104100Z"}` |
| 403 | FORBIDDEN | Token không có quyền ADMIN | `DELETE /api/v1/admin/books/3b23f2e8-5475-4e24-bab0-ffa69eabecdb/files/e8655eb1-ba7b-4cd5-a3c9-971780b62a9a` | token bạn đọc | `{"status": 403, "code": "FORBIDDEN", "message": "access denied", "timestamp": "2026-11-30T06:58:44.290275800Z"}` |
| 404 | BOOK_FILE_NOT_FOUND | Tệp không tồn tại | `DELETE /api/v1/admin/books/3b23f2e8-5475-4e24-bab0-ffa69eabecdb/files/00000000-0000-0000-0000-000000000000` | token ADMIN | `{"status": 404, "code": "BOOK_FILE_NOT_FOUND", "message": "book file not found", "timestamp": "2026-11-30T06:58:36.149300600Z"}` |

### GET `/api/v1/admin/books/{bookId}/files/{fileId}/content`

Tải nội dung PDF để kiểm tra

| HTTP | Mã lỗi | Tình huống | Request đã gọi | Xác thực | Phản hồi (rút gọn) |
|---|---|---|---|---|---|
| 200 | — | Tải tệp đang hoạt động | `GET /api/v1/admin/books/3b23f2e8-5475-4e24-bab0-ffa69eabecdb/files/e8655eb1-ba7b-4cd5-a3c9-971780b62a9a/content` | token ADMIN | `{"binary": true, "headers": {"Content-Type": "application/pdf", "Content-Length": "310", "Content-Disposition": "inline; filename*=UTF-8''giao-trinh.p…` |
| 200 | — | Tải tệp đang hoạt động | `GET /api/v1/admin/books/3b23f2e8-5475-4e24-bab0-ffa69eabecdb/files/e8655eb1-ba7b-4cd5-a3c9-971780b62a9a/content` | token ADMIN | `{"binary": true, "headers": {"Content-Type": "application/pdf", "Content-Length": "310", "Content-Disposition": "inline; filename*=UTF-8''giao-trinh.p…` |
| 400 | SpringError | bookId không phải UUID | `GET /api/v1/admin/books/abc/files/e8655eb1-ba7b-4cd5-a3c9-971780b62a9a/content` | token ADMIN | `{"timestamp": "2026-11-30T06:58:44.381Z", "status": 400, "error": "Bad Request", "path": "/api/v1/admin/books/abc/files/e8655eb1-ba7b-4cd5-a3c9-971780…` |
| 401 | UNAUTHORIZED | Không gửi token | `GET /api/v1/admin/books/3b23f2e8-5475-4e24-bab0-ffa69eabecdb/files/e8655eb1-ba7b-4cd5-a3c9-971780b62a9a/content` | không gửi token | `{"status": 401, "code": "UNAUTHORIZED", "message": "not authenticated or invalid token", "timestamp": "2026-11-30T06:58:44.320356900Z"}` |
| 403 | ACCOUNT_DISABLED | Tài khoản đã bị khóa | `GET /api/v1/admin/books/3b23f2e8-5475-4e24-bab0-ffa69eabecdb/files/e8655eb1-ba7b-4cd5-a3c9-971780b62a9a/content` | token tài khoản bị khóa | `{"status": 403, "code": "ACCOUNT_DISABLED", "message": "account is disabled", "timestamp": "2026-11-30T06:58:44.349734300Z"}` |
| 403 | FORBIDDEN | Token không có quyền ADMIN | `GET /api/v1/admin/books/3b23f2e8-5475-4e24-bab0-ffa69eabecdb/files/e8655eb1-ba7b-4cd5-a3c9-971780b62a9a/content` | token bạn đọc | `{"status": 403, "code": "FORBIDDEN", "message": "access denied", "timestamp": "2026-11-30T06:58:44.366027Z"}` |
| 404 | BOOK_FILE_NOT_FOUND | Tệp không tồn tại | `GET /api/v1/admin/books/3b23f2e8-5475-4e24-bab0-ffa69eabecdb/files/00000000-0000-0000-0000-000000000000/content` | token ADMIN | `{"status": 404, "code": "BOOK_FILE_NOT_FOUND", "message": "book file not found", "timestamp": "2026-11-30T06:58:36.116715200Z"}` |

## Quản trị — Danh mục

### GET `/api/v1/admin/categories`

Danh sách thể loại kèm số sách

| HTTP | Mã lỗi | Tình huống | Request đã gọi | Xác thực | Phản hồi (rút gọn) |
|---|---|---|---|---|---|
| 200 | — | Danh sách thể loại kèm số sách | `GET /api/v1/admin/categories` | token ADMIN | `[{"id": "2c14ca4b-b9df-486a-b67b-1adba71c94c2", "name": "Công nghệ 7a3fc0", "bookCount": 2}]` |
| 401 | UNAUTHORIZED | Không gửi token | `GET /api/v1/admin/categories` | không gửi token | `{"status": 401, "code": "UNAUTHORIZED", "message": "not authenticated or invalid token", "timestamp": "2026-11-30T06:58:44.394186400Z"}` |
| 403 | ACCOUNT_DISABLED | Tài khoản đã bị khóa | `GET /api/v1/admin/categories` | token tài khoản bị khóa | `{"status": 403, "code": "ACCOUNT_DISABLED", "message": "account is disabled", "timestamp": "2026-11-30T06:58:44.413949700Z"}` |
| 403 | FORBIDDEN | Token không có quyền ADMIN | `GET /api/v1/admin/categories` | token bạn đọc | `{"status": 403, "code": "FORBIDDEN", "message": "access denied", "timestamp": "2026-11-30T06:58:44.445020400Z"}` |

### POST `/api/v1/admin/categories`

Thêm thể loại

| HTTP | Mã lỗi | Tình huống | Request đã gọi | Xác thực | Phản hồi (rút gọn) |
|---|---|---|---|---|---|
| 201 | — | Tên thể loại mới | `POST /api/v1/admin/categories` | token ADMIN | `{"id": "2c14ca4b-b9df-486a-b67b-1adba71c94c2", "name": "Công nghệ 7a3fc0", "bookCount": 0}` |
| 400 | VALIDATION_FAILED | Thiếu trường bắt buộc | `POST /api/v1/admin/categories` | token ADMIN | `{"status": 400, "code": "VALIDATION_FAILED", "message": "invalid request data", "timestamp": "2026-11-30T06:58:44.536823900Z", "fieldErrors": {"name":…` |
| 401 | UNAUTHORIZED | Không gửi token | `POST /api/v1/admin/categories` | không gửi token | `{"status": 401, "code": "UNAUTHORIZED", "message": "not authenticated or invalid token", "timestamp": "2026-11-30T06:58:44.471826400Z"}` |
| 403 | ACCOUNT_DISABLED | Tài khoản đã bị khóa | `POST /api/v1/admin/categories` | token tài khoản bị khóa | `{"status": 403, "code": "ACCOUNT_DISABLED", "message": "account is disabled", "timestamp": "2026-11-30T06:58:44.491868800Z"}` |
| 403 | FORBIDDEN | Token không có quyền ADMIN | `POST /api/v1/admin/categories` | token bạn đọc | `{"status": 403, "code": "FORBIDDEN", "message": "access denied", "timestamp": "2026-11-30T06:58:44.520418100Z"}` |
| 409 | CATEGORY_ALREADY_EXISTS | Tên đã tồn tại | `POST /api/v1/admin/categories` | token ADMIN | `{"status": 409, "code": "CATEGORY_ALREADY_EXISTS", "message": "a category with this name already exists", "timestamp": "2026-11-30T06:58:35.100032400Z…` |

### PUT `/api/v1/admin/categories/{id}`

Đổi tên thể loại

| HTTP | Mã lỗi | Tình huống | Request đã gọi | Xác thực | Phản hồi (rút gọn) |
|---|---|---|---|---|---|
| 200 | — | Đổi tên | `PUT /api/v1/admin/categories/37545045-c589-4ffe-b06a-e151e91fa105` | token ADMIN | `{"id": "37545045-c589-4ffe-b06a-e151e91fa105", "name": "Tạm 2 7a3fc0", "bookCount": 0}` |
| 400 | SpringError | id không phải UUID | `PUT /api/v1/admin/categories/abc` | token ADMIN | `{"timestamp": "2026-11-30T06:58:44.600Z", "status": 400, "error": "Bad Request", "path": "/api/v1/admin/categories/abc"}` |
| 400 | VALIDATION_FAILED | Thiếu trường bắt buộc | `PUT /api/v1/admin/categories/2c14ca4b-b9df-486a-b67b-1adba71c94c2` | token ADMIN | `{"status": 400, "code": "VALIDATION_FAILED", "message": "invalid request data", "timestamp": "2026-11-30T06:58:44.633511900Z", "fieldErrors": {"name":…` |
| 401 | UNAUTHORIZED | Không gửi token | `PUT /api/v1/admin/categories/2c14ca4b-b9df-486a-b67b-1adba71c94c2` | không gửi token | `{"status": 401, "code": "UNAUTHORIZED", "message": "not authenticated or invalid token", "timestamp": "2026-11-30T06:58:44.538451300Z"}` |
| 403 | ACCOUNT_DISABLED | Tài khoản đã bị khóa | `PUT /api/v1/admin/categories/2c14ca4b-b9df-486a-b67b-1adba71c94c2` | token tài khoản bị khóa | `{"status": 403, "code": "ACCOUNT_DISABLED", "message": "account is disabled", "timestamp": "2026-11-30T06:58:44.568239100Z"}` |
| 403 | FORBIDDEN | Token không có quyền ADMIN | `PUT /api/v1/admin/categories/2c14ca4b-b9df-486a-b67b-1adba71c94c2` | token bạn đọc | `{"status": 403, "code": "FORBIDDEN", "message": "access denied", "timestamp": "2026-11-30T06:58:44.583577600Z"}` |
| 404 | CATEGORY_NOT_FOUND | Thể loại không tồn tại | `PUT /api/v1/admin/categories/00000000-0000-0000-0000-000000000000` | token ADMIN | `{"status": 404, "code": "CATEGORY_NOT_FOUND", "message": "Category not found: 00000000-0000-0000-0000-000000000000", "timestamp": "2026-11-30T06:58:35…` |
| 409 | CATEGORY_ALREADY_EXISTS | Đổi sang tên đã tồn tại | `PUT /api/v1/admin/categories/37545045-c589-4ffe-b06a-e151e91fa105` | token ADMIN | `{"status": 409, "code": "CATEGORY_ALREADY_EXISTS", "message": "a category with this name already exists", "timestamp": "2026-11-30T06:58:35.153238700Z…` |

### DELETE `/api/v1/admin/categories/{id}`

Xóa thể loại rỗng

| HTTP | Mã lỗi | Tình huống | Request đã gọi | Xác thực | Phản hồi (rút gọn) |
|---|---|---|---|---|---|
| 204 | — | Xóa thể loại rỗng | `DELETE /api/v1/admin/categories/701f2b79-f9e2-4089-bc7c-762700c785fa` | token ADMIN | `(không có body)` |
| 204 | — | Xóa thể loại rỗng | `DELETE /api/v1/admin/categories/701f2b79-f9e2-4089-bc7c-762700c785fa` | token ADMIN | `(không có body)` |
| 400 | SpringError | id không phải UUID | `DELETE /api/v1/admin/categories/abc` | token ADMIN | `{"timestamp": "2026-11-30T06:58:44.707Z", "status": 400, "error": "Bad Request", "path": "/api/v1/admin/categories/abc"}` |
| 401 | UNAUTHORIZED | Không gửi token | `DELETE /api/v1/admin/categories/2c14ca4b-b9df-486a-b67b-1adba71c94c2` | không gửi token | `{"status": 401, "code": "UNAUTHORIZED", "message": "not authenticated or invalid token", "timestamp": "2026-11-30T06:58:44.659027200Z"}` |
| 403 | ACCOUNT_DISABLED | Tài khoản đã bị khóa | `DELETE /api/v1/admin/categories/2c14ca4b-b9df-486a-b67b-1adba71c94c2` | token tài khoản bị khóa | `{"status": 403, "code": "ACCOUNT_DISABLED", "message": "account is disabled", "timestamp": "2026-11-30T06:58:44.679453Z"}` |
| 403 | FORBIDDEN | Token không có quyền ADMIN | `DELETE /api/v1/admin/categories/2c14ca4b-b9df-486a-b67b-1adba71c94c2` | token bạn đọc | `{"status": 403, "code": "FORBIDDEN", "message": "access denied", "timestamp": "2026-11-30T06:58:44.684485900Z"}` |
| 404 | CATEGORY_NOT_FOUND | Thể loại không tồn tại | `DELETE /api/v1/admin/categories/00000000-0000-0000-0000-000000000000` | token ADMIN | `{"status": 404, "code": "CATEGORY_NOT_FOUND", "message": "Category not found: 00000000-0000-0000-0000-000000000000", "timestamp": "2026-11-30T06:58:35…` |
| 409 | CATEGORY_IN_USE | Thể loại còn sách | `DELETE /api/v1/admin/categories/2c14ca4b-b9df-486a-b67b-1adba71c94c2` | token ADMIN | `{"status": 409, "code": "CATEGORY_IN_USE", "message": "category still has books; merge it into another category instead", "timestamp": "2026-11-30T06:…` |

### POST `/api/v1/admin/categories/{id}/merge`

Gộp thể loại vào thể loại khác

| HTTP | Mã lỗi | Tình huống | Request đã gọi | Xác thực | Phản hồi (rút gọn) |
|---|---|---|---|---|---|
| 200 | — | Gộp hai thể loại | `POST /api/v1/admin/categories/37545045-c589-4ffe-b06a-e151e91fa105/merge` | token ADMIN | `{"id": "2c14ca4b-b9df-486a-b67b-1adba71c94c2", "name": "Công nghệ 7a3fc0", "bookCount": 0}` |
| 400 | SpringError | id không phải UUID | `POST /api/v1/admin/categories/abc/merge` | token ADMIN | `{"timestamp": "2026-11-30T06:58:44.754Z", "status": 400, "error": "Bad Request", "path": "/api/v1/admin/categories/abc/merge"}` |
| 400 | VALIDATION_FAILED | Thiếu trường bắt buộc | `POST /api/v1/admin/categories/2c14ca4b-b9df-486a-b67b-1adba71c94c2/merge` | token ADMIN | `{"status": 400, "code": "VALIDATION_FAILED", "message": "invalid request data", "timestamp": "2026-11-30T06:58:44.758700Z", "fieldErrors": {"targetId"…` |
| 401 | UNAUTHORIZED | Không gửi token | `POST /api/v1/admin/categories/2c14ca4b-b9df-486a-b67b-1adba71c94c2/merge` | không gửi token | `{"status": 401, "code": "UNAUTHORIZED", "message": "not authenticated or invalid token", "timestamp": "2026-11-30T06:58:44.719628100Z"}` |
| 403 | ACCOUNT_DISABLED | Tài khoản đã bị khóa | `POST /api/v1/admin/categories/2c14ca4b-b9df-486a-b67b-1adba71c94c2/merge` | token tài khoản bị khóa | `{"status": 403, "code": "ACCOUNT_DISABLED", "message": "account is disabled", "timestamp": "2026-11-30T06:58:44.723551800Z"}` |
| 403 | FORBIDDEN | Token không có quyền ADMIN | `POST /api/v1/admin/categories/2c14ca4b-b9df-486a-b67b-1adba71c94c2/merge` | token bạn đọc | `{"status": 403, "code": "FORBIDDEN", "message": "access denied", "timestamp": "2026-11-30T06:58:44.737981100Z"}` |
| 404 | CATEGORY_NOT_FOUND | Thể loại nguồn không tồn tại | `POST /api/v1/admin/categories/00000000-0000-0000-0000-000000000000/merge` | token ADMIN | `{"status": 404, "code": "CATEGORY_NOT_FOUND", "message": "Category not found: 00000000-0000-0000-0000-000000000000", "timestamp": "2026-11-30T06:58:35…` |
| 422 | CATEGORY_MERGE_SAME | Gộp vào chính nó | `POST /api/v1/admin/categories/37545045-c589-4ffe-b06a-e151e91fa105/merge` | token ADMIN | `{"status": 422, "code": "CATEGORY_MERGE_SAME", "message": "cannot merge a category into itself", "timestamp": "2026-11-30T06:58:35.167251900Z"}` |

## Quản trị — Mượn/trả

### GET `/api/v1/admin/loans`

Danh sách lượt mượn (lọc theo trạng thái)

| HTTP | Mã lỗi | Tình huống | Request đã gọi | Xác thực | Phản hồi (rút gọn) |
|---|---|---|---|---|---|
| 200 | — | Danh sách lượt mượn | `GET /api/v1/admin/loans` | token ADMIN | `{"content": [{"id": "704bb72f-cd8e-4fdd-8877-78bc44db6343", "bookId": "3b23f2e8-5475-4e24-bab0-ffa69eabecdb", "bookTitle": "Kiến trúc SOA 7a3fc0 (tái …` |
| 400 | SpringError | status không hợp lệ | `GET /api/v1/admin/loans?status=abc` | token ADMIN | `{"timestamp": "2026-11-30T06:58:44.866Z", "status": 400, "error": "Bad Request", "path": "/api/v1/admin/loans"}` |
| 401 | UNAUTHORIZED | Không gửi token | `GET /api/v1/admin/loans` | không gửi token | `{"status": 401, "code": "UNAUTHORIZED", "message": "not authenticated or invalid token", "timestamp": "2026-11-30T06:58:44.782205200Z"}` |
| 403 | ACCOUNT_DISABLED | Tài khoản đã bị khóa | `GET /api/v1/admin/loans` | token tài khoản bị khóa | `{"status": 403, "code": "ACCOUNT_DISABLED", "message": "account is disabled", "timestamp": "2026-11-30T06:58:44.805170300Z"}` |
| 403 | FORBIDDEN | Token không có quyền ADMIN | `GET /api/v1/admin/loans` | token bạn đọc | `{"status": 403, "code": "FORBIDDEN", "message": "access denied", "timestamp": "2026-11-30T06:58:44.834220100Z"}` |

### GET `/api/v1/admin/loans/{loanId}`

Chi tiết lượt mượn

| HTTP | Mã lỗi | Tình huống | Request đã gọi | Xác thực | Phản hồi (rút gọn) |
|---|---|---|---|---|---|
| 200 | — | Lượt mượn tồn tại | `GET /api/v1/admin/loans/704bb72f-cd8e-4fdd-8877-78bc44db6343` | token ADMIN | `{"id": "704bb72f-cd8e-4fdd-8877-78bc44db6343", "bookId": "3b23f2e8-5475-4e24-bab0-ffa69eabecdb", "bookTitle": "Kiến trúc SOA 7a3fc0 (tái bản)", "userI…` |
| 400 | SpringError | loanId không phải UUID | `GET /api/v1/admin/loans/abc` | token ADMIN | `{"timestamp": "2026-11-30T06:58:44.926Z", "status": 400, "error": "Bad Request", "path": "/api/v1/admin/loans/abc"}` |
| 401 | UNAUTHORIZED | Không gửi token | `GET /api/v1/admin/loans/704bb72f-cd8e-4fdd-8877-78bc44db6343` | không gửi token | `{"status": 401, "code": "UNAUTHORIZED", "message": "not authenticated or invalid token", "timestamp": "2026-11-30T06:58:44.869033700Z"}` |
| 403 | ACCOUNT_DISABLED | Tài khoản đã bị khóa | `GET /api/v1/admin/loans/704bb72f-cd8e-4fdd-8877-78bc44db6343` | token tài khoản bị khóa | `{"status": 403, "code": "ACCOUNT_DISABLED", "message": "account is disabled", "timestamp": "2026-11-30T06:58:44.895047Z"}` |
| 403 | FORBIDDEN | Token không có quyền ADMIN | `GET /api/v1/admin/loans/704bb72f-cd8e-4fdd-8877-78bc44db6343` | token bạn đọc | `{"status": 403, "code": "FORBIDDEN", "message": "access denied", "timestamp": "2026-11-30T06:58:44.911119600Z"}` |
| 404 | LOAN_NOT_FOUND | Lượt mượn không tồn tại | `GET /api/v1/admin/loans/00000000-0000-0000-0000-000000000000` | token ADMIN | `{"status": 404, "code": "LOAN_NOT_FOUND", "message": "Loan not found: 00000000-0000-0000-0000-000000000000", "timestamp": "2026-11-30T06:58:41.0260016…` |

### POST `/api/v1/admin/loans/{loanId}/return`

Xác nhận đã trả sách

| HTTP | Mã lỗi | Tình huống | Request đã gọi | Xác thực | Phản hồi (rút gọn) |
|---|---|---|---|---|---|
| 200 | — | Xác nhận đã trả | `POST /api/v1/admin/loans/704bb72f-cd8e-4fdd-8877-78bc44db6343/return` | token ADMIN | `{"id": "704bb72f-cd8e-4fdd-8877-78bc44db6343", "bookId": "3b23f2e8-5475-4e24-bab0-ffa69eabecdb", "bookTitle": "Kiến trúc SOA 7a3fc0 (tái bản)", "userI…` |
| 400 | SpringError | loanId không phải UUID | `POST /api/v1/admin/loans/abc/return` | token ADMIN | `{"timestamp": "2026-11-30T06:58:44.996Z", "status": 400, "error": "Bad Request", "path": "/api/v1/admin/loans/abc/return"}` |
| 401 | UNAUTHORIZED | Không gửi token | `POST /api/v1/admin/loans/704bb72f-cd8e-4fdd-8877-78bc44db6343/return` | không gửi token | `{"status": 401, "code": "UNAUTHORIZED", "message": "not authenticated or invalid token", "timestamp": "2026-11-30T06:58:44.927954Z"}` |
| 403 | ACCOUNT_DISABLED | Tài khoản đã bị khóa | `POST /api/v1/admin/loans/704bb72f-cd8e-4fdd-8877-78bc44db6343/return` | token tài khoản bị khóa | `{"status": 403, "code": "ACCOUNT_DISABLED", "message": "account is disabled", "timestamp": "2026-11-30T06:58:44.958615Z"}` |
| 403 | FORBIDDEN | Token không có quyền ADMIN | `POST /api/v1/admin/loans/704bb72f-cd8e-4fdd-8877-78bc44db6343/return` | token bạn đọc | `{"status": 403, "code": "FORBIDDEN", "message": "access denied", "timestamp": "2026-11-30T06:58:44.990227200Z"}` |
| 404 | LOAN_NOT_FOUND | Lượt mượn không tồn tại | `POST /api/v1/admin/loans/00000000-0000-0000-0000-000000000000/return` | token ADMIN | `{"status": 404, "code": "LOAN_NOT_FOUND", "message": "Loan not found: 00000000-0000-0000-0000-000000000000", "timestamp": "2026-11-30T06:58:40.9331952…` |
| 409 | LOAN_ALREADY_CLOSED | Lượt mượn đã đóng | `POST /api/v1/admin/loans/704bb72f-cd8e-4fdd-8877-78bc44db6343/return` | token ADMIN | `{"status": 409, "code": "LOAN_ALREADY_CLOSED", "message": "loan is already closed", "timestamp": "2026-11-30T06:58:40.750085200Z"}` |
| 422 | ALL_COPIES_ALREADY_AVAILABLE | Số bản còn đã bằng tổng số | `POST /api/v1/admin/loans/704bb72f-cd8e-4fdd-8877-78bc44db6343/return` | token ADMIN | `{"status": 422, "code": "ALL_COPIES_ALREADY_AVAILABLE", "message": "all copies are already available", "timestamp": "2026-11-30T06:58:40.666082100Z"}` |

### POST `/api/v1/admin/loans/{loanId}/reject-return`

Từ chối yêu cầu trả sách

| HTTP | Mã lỗi | Tình huống | Request đã gọi | Xác thực | Phản hồi (rút gọn) |
|---|---|---|---|---|---|
| 200 | — | Từ chối yêu cầu trả | `POST /api/v1/admin/loans/704bb72f-cd8e-4fdd-8877-78bc44db6343/reject-return` | token ADMIN | `{"id": "704bb72f-cd8e-4fdd-8877-78bc44db6343", "bookId": "3b23f2e8-5475-4e24-bab0-ffa69eabecdb", "bookTitle": "Kiến trúc SOA 7a3fc0 (tái bản)", "userI…` |
| 400 | SpringError | loanId không phải UUID | `POST /api/v1/admin/loans/abc/reject-return` | token ADMIN | `{"timestamp": "2026-11-30T06:58:45.098Z", "status": 400, "error": "Bad Request", "path": "/api/v1/admin/loans/abc/reject-return"}` |
| 401 | UNAUTHORIZED | Không gửi token | `POST /api/v1/admin/loans/704bb72f-cd8e-4fdd-8877-78bc44db6343/reject-return` | không gửi token | `{"status": 401, "code": "UNAUTHORIZED", "message": "not authenticated or invalid token", "timestamp": "2026-11-30T06:58:45.016607100Z"}` |
| 403 | ACCOUNT_DISABLED | Tài khoản đã bị khóa | `POST /api/v1/admin/loans/704bb72f-cd8e-4fdd-8877-78bc44db6343/reject-return` | token tài khoản bị khóa | `{"status": 403, "code": "ACCOUNT_DISABLED", "message": "account is disabled", "timestamp": "2026-11-30T06:58:45.036222300Z"}` |
| 403 | FORBIDDEN | Token không có quyền ADMIN | `POST /api/v1/admin/loans/704bb72f-cd8e-4fdd-8877-78bc44db6343/reject-return` | token bạn đọc | `{"status": 403, "code": "FORBIDDEN", "message": "access denied", "timestamp": "2026-11-30T06:58:45.067583900Z"}` |
| 404 | LOAN_NOT_FOUND | Lượt mượn không tồn tại | `POST /api/v1/admin/loans/00000000-0000-0000-0000-000000000000/reject-return` | token ADMIN | `{"status": 404, "code": "LOAN_NOT_FOUND", "message": "Loan not found: 00000000-0000-0000-0000-000000000000", "timestamp": "2026-11-30T06:58:40.9645818…` |
| 409 | LOAN_NOT_PENDING_RETURN | Lượt mượn không chờ trả | `POST /api/v1/admin/loans/704bb72f-cd8e-4fdd-8877-78bc44db6343/reject-return` | token ADMIN | `{"status": 409, "code": "LOAN_NOT_PENDING_RETURN", "message": "only pending-return loans can be rejected", "timestamp": "2026-11-30T06:58:40.621387700…` |

### POST `/api/v1/admin/loans/{loanId}/lost`

Đánh dấu mất sách

| HTTP | Mã lỗi | Tình huống | Request đã gọi | Xác thực | Phản hồi (rút gọn) |
|---|---|---|---|---|---|
| 200 | — | Báo mất sách | `POST /api/v1/admin/loans/7ce831d2-22cc-4290-b9df-809d612c5694/lost` | token ADMIN | `{"id": "7ce831d2-22cc-4290-b9df-809d612c5694", "bookId": "3b23f2e8-5475-4e24-bab0-ffa69eabecdb", "bookTitle": "Kiến trúc SOA 7a3fc0 (tái bản)", "userI…` |
| 400 | SpringError | loanId không phải UUID | `POST /api/v1/admin/loans/abc/lost` | token ADMIN | `{"timestamp": "2026-11-30T06:58:45.180Z", "status": 400, "error": "Bad Request", "path": "/api/v1/admin/loans/abc/lost"}` |
| 401 | UNAUTHORIZED | Không gửi token | `POST /api/v1/admin/loans/704bb72f-cd8e-4fdd-8877-78bc44db6343/lost` | không gửi token | `{"status": 401, "code": "UNAUTHORIZED", "message": "not authenticated or invalid token", "timestamp": "2026-11-30T06:58:45.112095400Z"}` |
| 403 | ACCOUNT_DISABLED | Tài khoản đã bị khóa | `POST /api/v1/admin/loans/704bb72f-cd8e-4fdd-8877-78bc44db6343/lost` | token tài khoản bị khóa | `{"status": 403, "code": "ACCOUNT_DISABLED", "message": "account is disabled", "timestamp": "2026-11-30T06:58:45.152303300Z"}` |
| 403 | FORBIDDEN | Token không có quyền ADMIN | `POST /api/v1/admin/loans/704bb72f-cd8e-4fdd-8877-78bc44db6343/lost` | token bạn đọc | `{"status": 403, "code": "FORBIDDEN", "message": "access denied", "timestamp": "2026-11-30T06:58:45.174646500Z"}` |
| 404 | LOAN_NOT_FOUND | Lượt mượn không tồn tại | `POST /api/v1/admin/loans/00000000-0000-0000-0000-000000000000/lost` | token ADMIN | `{"status": 404, "code": "LOAN_NOT_FOUND", "message": "Loan not found: 00000000-0000-0000-0000-000000000000", "timestamp": "2026-11-30T06:58:40.9703891…` |
| 409 | LOAN_ALREADY_CLOSED | Lượt mượn đã đóng | `POST /api/v1/admin/loans/704bb72f-cd8e-4fdd-8877-78bc44db6343/lost` | token ADMIN | `{"status": 409, "code": "LOAN_ALREADY_CLOSED", "message": "loan is already closed", "timestamp": "2026-11-30T06:58:40.790111100Z"}` |
| 422 | NO_BORROWED_COPY | Không còn bản đang mượn để trừ | `POST /api/v1/admin/loans/704bb72f-cd8e-4fdd-8877-78bc44db6343/lost` | token ADMIN | `{"status": 422, "code": "NO_BORROWED_COPY", "message": "no borrowed copy exists to write off", "timestamp": "2026-11-30T06:58:40.684286400Z"}` |

### POST `/api/v1/admin/loans/{loanId}/recover`

Thu hồi sách báo mất

| HTTP | Mã lỗi | Tình huống | Request đã gọi | Xác thực | Phản hồi (rút gọn) |
|---|---|---|---|---|---|
| 200 | — | Tìm lại được sách | `POST /api/v1/admin/loans/7ce831d2-22cc-4290-b9df-809d612c5694/recover` | token ADMIN | `{"id": "7ce831d2-22cc-4290-b9df-809d612c5694", "bookId": "3b23f2e8-5475-4e24-bab0-ffa69eabecdb", "bookTitle": "Kiến trúc SOA 7a3fc0 (tái bản)", "userI…` |
| 400 | SpringError | loanId không phải UUID | `POST /api/v1/admin/loans/abc/recover` | token ADMIN | `{"timestamp": "2026-11-30T06:58:45.228Z", "status": 400, "error": "Bad Request", "path": "/api/v1/admin/loans/abc/recover"}` |
| 401 | UNAUTHORIZED | Không gửi token | `POST /api/v1/admin/loans/704bb72f-cd8e-4fdd-8877-78bc44db6343/recover` | không gửi token | `{"status": 401, "code": "UNAUTHORIZED", "message": "not authenticated or invalid token", "timestamp": "2026-11-30T06:58:45.202052800Z"}` |
| 403 | ACCOUNT_DISABLED | Tài khoản đã bị khóa | `POST /api/v1/admin/loans/704bb72f-cd8e-4fdd-8877-78bc44db6343/recover` | token tài khoản bị khóa | `{"status": 403, "code": "ACCOUNT_DISABLED", "message": "account is disabled", "timestamp": "2026-11-30T06:58:45.220871200Z"}` |
| 403 | FORBIDDEN | Token không có quyền ADMIN | `POST /api/v1/admin/loans/704bb72f-cd8e-4fdd-8877-78bc44db6343/recover` | token bạn đọc | `{"status": 403, "code": "FORBIDDEN", "message": "access denied", "timestamp": "2026-11-30T06:58:45.224328400Z"}` |
| 404 | LOAN_NOT_FOUND | Lượt mượn không tồn tại | `POST /api/v1/admin/loans/00000000-0000-0000-0000-000000000000/recover` | token ADMIN | `{"status": 404, "code": "LOAN_NOT_FOUND", "message": "Loan not found: 00000000-0000-0000-0000-000000000000", "timestamp": "2026-11-30T06:58:40.9928981…` |
| 409 | LOAN_NOT_LOST | Lượt mượn không ở trạng thái mất | `POST /api/v1/admin/loans/7ce831d2-22cc-4290-b9df-809d612c5694/recover` | token ADMIN | `{"status": 409, "code": "LOAN_NOT_LOST", "message": "only lost loans can be recovered", "timestamp": "2026-11-30T06:58:40.928441200Z"}` |

### POST `/api/v1/admin/loans/mark-overdue`

Đánh dấu các lượt mượn quá hạn

| HTTP | Mã lỗi | Tình huống | Request đã gọi | Xác thực | Phản hồi (rút gọn) |
|---|---|---|---|---|---|
| 200 | — | Có một lượt quá hạn | `POST /api/v1/admin/loans/mark-overdue` | token ADMIN | `{"updated": 1}` |
| 401 | UNAUTHORIZED | Không gửi token | `POST /api/v1/admin/loans/mark-overdue` | không gửi token | `{"status": 401, "code": "UNAUTHORIZED", "message": "not authenticated or invalid token", "timestamp": "2026-11-30T06:58:45.248334800Z"}` |
| 403 | ACCOUNT_DISABLED | Tài khoản đã bị khóa | `POST /api/v1/admin/loans/mark-overdue` | token tài khoản bị khóa | `{"status": 403, "code": "ACCOUNT_DISABLED", "message": "account is disabled", "timestamp": "2026-11-30T06:58:45.268509500Z"}` |
| 403 | FORBIDDEN | Token không có quyền ADMIN | `POST /api/v1/admin/loans/mark-overdue` | token bạn đọc | `{"status": 403, "code": "FORBIDDEN", "message": "access denied", "timestamp": "2026-11-30T06:58:45.298116Z"}` |

### GET `/api/v1/admin/users/{userId}/loans`

Lịch sử mượn của một người dùng

| HTTP | Mã lỗi | Tình huống | Request đã gọi | Xác thực | Phản hồi (rút gọn) |
|---|---|---|---|---|---|
| 200 | — | Lịch sử mượn | `GET /api/v1/admin/users/e5c2deb7-ab3a-4ba7-a57f-ded08442f292/loans` | token ADMIN | `{"content": [{"id": "704bb72f-cd8e-4fdd-8877-78bc44db6343", "bookId": "3b23f2e8-5475-4e24-bab0-ffa69eabecdb", "bookTitle": "Kiến trúc SOA 7a3fc0 (tái …` |
| 400 | SpringError | userId không phải UUID | `GET /api/v1/admin/users/abc/loans` | token ADMIN | `{"timestamp": "2026-11-30T06:58:45.368Z", "status": 400, "error": "Bad Request", "path": "/api/v1/admin/users/abc/loans"}` |
| 401 | UNAUTHORIZED | Không gửi token | `GET /api/v1/admin/users/e5c2deb7-ab3a-4ba7-a57f-ded08442f292/loans` | không gửi token | `{"status": 401, "code": "UNAUTHORIZED", "message": "not authenticated or invalid token", "timestamp": "2026-11-30T06:58:45.311595300Z"}` |
| 403 | ACCOUNT_DISABLED | Tài khoản đã bị khóa | `GET /api/v1/admin/users/e5c2deb7-ab3a-4ba7-a57f-ded08442f292/loans` | token tài khoản bị khóa | `{"status": 403, "code": "ACCOUNT_DISABLED", "message": "account is disabled", "timestamp": "2026-11-30T06:58:45.331236600Z"}` |
| 403 | FORBIDDEN | Token không có quyền ADMIN | `GET /api/v1/admin/users/e5c2deb7-ab3a-4ba7-a57f-ded08442f292/loans` | token bạn đọc | `{"status": 403, "code": "FORBIDDEN", "message": "access denied", "timestamp": "2026-11-30T06:58:45.363398600Z"}` |

## Quản trị — Người dùng

### GET `/api/v1/admin/users`

Tìm kiếm người dùng (lọc trạng thái, vai trò)

| HTTP | Mã lỗi | Tình huống | Request đã gọi | Xác thực | Phản hồi (rút gọn) |
|---|---|---|---|---|---|
| 200 | — | Tìm bạn đọc | `GET /api/v1/admin/users?q=7a3fc0&role=USER` | token ADMIN | `{"content": [{"id": "7c5c36dd-b518-426b-8ae5-df2e0ac4d3c5", "email": "nomail-7a3fc0@example.com", "fullName": "Người dùng nomail", "role": "USER", "st…` |
| 400 | SpringError | status không hợp lệ | `GET /api/v1/admin/users?status=abc` | token ADMIN | `{"timestamp": "2026-11-30T06:58:45.446Z", "status": 400, "error": "Bad Request", "path": "/api/v1/admin/users"}` |
| 401 | UNAUTHORIZED | Không gửi token | `GET /api/v1/admin/users` | không gửi token | `{"status": 401, "code": "UNAUTHORIZED", "message": "not authenticated or invalid token", "timestamp": "2026-11-30T06:58:45.389535800Z"}` |
| 403 | ACCOUNT_DISABLED | Tài khoản đã bị khóa | `GET /api/v1/admin/users` | token tài khoản bị khóa | `{"status": 403, "code": "ACCOUNT_DISABLED", "message": "account is disabled", "timestamp": "2026-11-30T06:58:45.409644800Z"}` |
| 403 | FORBIDDEN | Token không có quyền ADMIN | `GET /api/v1/admin/users` | token bạn đọc | `{"status": 403, "code": "FORBIDDEN", "message": "access denied", "timestamp": "2026-11-30T06:58:45.440317500Z"}` |

### GET `/api/v1/admin/users/{userId}`

Chi tiết người dùng

| HTTP | Mã lỗi | Tình huống | Request đã gọi | Xác thực | Phản hồi (rút gọn) |
|---|---|---|---|---|---|
| 200 | — | Người dùng tồn tại | `GET /api/v1/admin/users/e5c2deb7-ab3a-4ba7-a57f-ded08442f292` | token ADMIN | `{"id": "e5c2deb7-ab3a-4ba7-a57f-ded08442f292", "email": "reader-7a3fc0@example.com", "fullName": "Nguyễn Văn Đọc", "role": "USER", "status": "ACTIVE",…` |
| 400 | SpringError | userId không phải UUID | `GET /api/v1/admin/users/abc` | token ADMIN | `{"timestamp": "2026-11-30T06:58:45.550Z", "status": 400, "error": "Bad Request", "path": "/api/v1/admin/users/abc"}` |
| 401 | UNAUTHORIZED | Không gửi token | `GET /api/v1/admin/users/e5c2deb7-ab3a-4ba7-a57f-ded08442f292` | không gửi token | `{"status": 401, "code": "UNAUTHORIZED", "message": "not authenticated or invalid token", "timestamp": "2026-11-30T06:58:45.466330100Z"}` |
| 403 | ACCOUNT_DISABLED | Tài khoản đã bị khóa | `GET /api/v1/admin/users/e5c2deb7-ab3a-4ba7-a57f-ded08442f292` | token tài khoản bị khóa | `{"status": 403, "code": "ACCOUNT_DISABLED", "message": "account is disabled", "timestamp": "2026-11-30T06:58:45.487749Z"}` |
| 403 | FORBIDDEN | Token không có quyền ADMIN | `GET /api/v1/admin/users/e5c2deb7-ab3a-4ba7-a57f-ded08442f292` | token bạn đọc | `{"status": 403, "code": "FORBIDDEN", "message": "access denied", "timestamp": "2026-11-30T06:58:45.516801400Z"}` |
| 404 | USER_NOT_FOUND | Người dùng không tồn tại | `GET /api/v1/admin/users/00000000-0000-0000-0000-000000000000` | token ADMIN | `{"status": 404, "code": "USER_NOT_FOUND", "message": "user not found", "timestamp": "2026-11-30T06:58:42.217027400Z"}` |

### POST `/api/v1/admin/users/{userId}/suspend`

Khóa tài khoản

| HTTP | Mã lỗi | Tình huống | Request đã gọi | Xác thực | Phản hồi (rút gọn) |
|---|---|---|---|---|---|
| 200 | — | Khóa tài khoản | `POST /api/v1/admin/users/519dee1a-f508-4405-9516-b958733365e2/suspend` | token ADMIN | `{"id": "519dee1a-f508-4405-9516-b958733365e2", "email": "banned-7a3fc0@example.com", "fullName": "Người dùng banned", "role": "USER", "status": "SUSPE…` |
| 400 | SpringError | userId không phải UUID | `POST /api/v1/admin/users/abc/suspend` | token ADMIN | `{"timestamp": "2026-11-30T06:58:45.657Z", "status": 400, "error": "Bad Request", "path": "/api/v1/admin/users/abc/suspend"}` |
| 401 | UNAUTHORIZED | Không gửi token | `POST /api/v1/admin/users/e5c2deb7-ab3a-4ba7-a57f-ded08442f292/suspend` | không gửi token | `{"status": 401, "code": "UNAUTHORIZED", "message": "not authenticated or invalid token", "timestamp": "2026-11-30T06:58:45.574014800Z"}` |
| 403 | ACCOUNT_DISABLED | Tài khoản đã bị khóa | `POST /api/v1/admin/users/e5c2deb7-ab3a-4ba7-a57f-ded08442f292/suspend` | token tài khoản bị khóa | `{"status": 403, "code": "ACCOUNT_DISABLED", "message": "account is disabled", "timestamp": "2026-11-30T06:58:45.596674500Z"}` |
| 403 | FORBIDDEN | Token không có quyền ADMIN | `POST /api/v1/admin/users/e5c2deb7-ab3a-4ba7-a57f-ded08442f292/suspend` | token bạn đọc | `{"status": 403, "code": "FORBIDDEN", "message": "access denied", "timestamp": "2026-11-30T06:58:45.627000700Z"}` |
| 404 | USER_NOT_FOUND | Người dùng không tồn tại | `POST /api/v1/admin/users/00000000-0000-0000-0000-000000000000/suspend` | token ADMIN | `{"status": 404, "code": "USER_NOT_FOUND", "message": "user not found", "timestamp": "2026-11-30T06:58:42.465535300Z"}` |
| 422 | CANNOT_SUSPEND_LAST_ACTIVE_ADMIN | ⚠ chưa tái hiện được | — | — | — |
| 422 | CANNOT_SUSPEND_SELF | Tự khóa chính mình | `POST /api/v1/admin/users/3dd0b3a2-36c8-40b8-a85e-0a321a20a658/suspend` | token ADMIN | `{"status": 422, "code": "CANNOT_SUSPEND_SELF", "message": "admins cannot suspend their own account", "timestamp": "2026-11-30T06:58:42.245915Z"}` |

### POST `/api/v1/admin/users/{userId}/reactivate`

Mở khóa tài khoản

| HTTP | Mã lỗi | Tình huống | Request đã gọi | Xác thực | Phản hồi (rút gọn) |
|---|---|---|---|---|---|
| 200 | — | Mở khóa | `POST /api/v1/admin/users/32067e49-b954-4559-92ef-3b34f81b0d8d/reactivate` | token ADMIN | `{"id": "32067e49-b954-4559-92ef-3b34f81b0d8d", "email": "second-7a3fc0@example.com", "fullName": "Người dùng second", "role": "USER", "status": "ACTIV…` |
| 400 | SpringError | userId không phải UUID | `POST /api/v1/admin/users/abc/reactivate` | token ADMIN | `{"timestamp": "2026-11-30T06:58:45.762Z", "status": 400, "error": "Bad Request", "path": "/api/v1/admin/users/abc/reactivate"}` |
| 401 | UNAUTHORIZED | Không gửi token | `POST /api/v1/admin/users/e5c2deb7-ab3a-4ba7-a57f-ded08442f292/reactivate` | không gửi token | `{"status": 401, "code": "UNAUTHORIZED", "message": "not authenticated or invalid token", "timestamp": "2026-11-30T06:58:45.681461600Z"}` |
| 403 | ACCOUNT_DISABLED | Tài khoản đã bị khóa | `POST /api/v1/admin/users/e5c2deb7-ab3a-4ba7-a57f-ded08442f292/reactivate` | token tài khoản bị khóa | `{"status": 403, "code": "ACCOUNT_DISABLED", "message": "account is disabled", "timestamp": "2026-11-30T06:58:45.703386Z"}` |
| 403 | FORBIDDEN | Token không có quyền ADMIN | `POST /api/v1/admin/users/e5c2deb7-ab3a-4ba7-a57f-ded08442f292/reactivate` | token bạn đọc | `{"status": 403, "code": "FORBIDDEN", "message": "access denied", "timestamp": "2026-11-30T06:58:45.734239400Z"}` |
| 404 | USER_NOT_FOUND | Người dùng không tồn tại | `POST /api/v1/admin/users/00000000-0000-0000-0000-000000000000/reactivate` | token ADMIN | `{"status": 404, "code": "USER_NOT_FOUND", "message": "user not found", "timestamp": "2026-11-30T06:58:42.495477200Z"}` |

### POST `/api/v1/admin/users/{userId}/promote`

Cấp quyền admin

| HTTP | Mã lỗi | Tình huống | Request đã gọi | Xác thực | Phản hồi (rút gọn) |
|---|---|---|---|---|---|
| 200 | — | Cấp quyền admin | `POST /api/v1/admin/users/32067e49-b954-4559-92ef-3b34f81b0d8d/promote` | token ADMIN | `{"id": "32067e49-b954-4559-92ef-3b34f81b0d8d", "email": "second-7a3fc0@example.com", "fullName": "Người dùng second", "role": "ADMIN", "status": "ACTI…` |
| 400 | SpringError | userId không phải UUID | `POST /api/v1/admin/users/abc/promote` | token ADMIN | `{"timestamp": "2026-11-30T06:58:45.828Z", "status": 400, "error": "Bad Request", "path": "/api/v1/admin/users/abc/promote"}` |
| 401 | UNAUTHORIZED | Không gửi token | `POST /api/v1/admin/users/e5c2deb7-ab3a-4ba7-a57f-ded08442f292/promote` | không gửi token | `{"status": 401, "code": "UNAUTHORIZED", "message": "not authenticated or invalid token", "timestamp": "2026-11-30T06:58:45.764067600Z"}` |
| 403 | ACCOUNT_DISABLED | Tài khoản đã bị khóa | `POST /api/v1/admin/users/e5c2deb7-ab3a-4ba7-a57f-ded08442f292/promote` | token tài khoản bị khóa | `{"status": 403, "code": "ACCOUNT_DISABLED", "message": "account is disabled", "timestamp": "2026-11-30T06:58:45.778162200Z"}` |
| 403 | FORBIDDEN | Token không có quyền ADMIN | `POST /api/v1/admin/users/e5c2deb7-ab3a-4ba7-a57f-ded08442f292/promote` | token bạn đọc | `{"status": 403, "code": "FORBIDDEN", "message": "access denied", "timestamp": "2026-11-30T06:58:45.794727800Z"}` |
| 404 | USER_NOT_FOUND | Người dùng không tồn tại | `POST /api/v1/admin/users/00000000-0000-0000-0000-000000000000/promote` | token ADMIN | `{"status": 404, "code": "USER_NOT_FOUND", "message": "user not found", "timestamp": "2026-11-30T06:58:42.528597300Z"}` |

### POST `/api/v1/admin/users/{userId}/demote`

Hạ quyền admin

| HTTP | Mã lỗi | Tình huống | Request đã gọi | Xác thực | Phản hồi (rút gọn) |
|---|---|---|---|---|---|
| 200 | — | Hạ quyền admin | `POST /api/v1/admin/users/32067e49-b954-4559-92ef-3b34f81b0d8d/demote` | token ADMIN | `{"id": "32067e49-b954-4559-92ef-3b34f81b0d8d", "email": "second-7a3fc0@example.com", "fullName": "Người dùng second", "role": "USER", "status": "ACTIV…` |
| 400 | SpringError | userId không phải UUID | `POST /api/v1/admin/users/abc/demote` | token ADMIN | `{"timestamp": "2026-11-30T06:58:45.936Z", "status": 400, "error": "Bad Request", "path": "/api/v1/admin/users/abc/demote"}` |
| 401 | UNAUTHORIZED | Không gửi token | `POST /api/v1/admin/users/e5c2deb7-ab3a-4ba7-a57f-ded08442f292/demote` | không gửi token | `{"status": 401, "code": "UNAUTHORIZED", "message": "not authenticated or invalid token", "timestamp": "2026-11-30T06:58:45.854716Z"}` |
| 403 | ACCOUNT_DISABLED | Tài khoản đã bị khóa | `POST /api/v1/admin/users/e5c2deb7-ab3a-4ba7-a57f-ded08442f292/demote` | token tài khoản bị khóa | `{"status": 403, "code": "ACCOUNT_DISABLED", "message": "account is disabled", "timestamp": "2026-11-30T06:58:45.875288100Z"}` |
| 403 | FORBIDDEN | Token không có quyền ADMIN | `POST /api/v1/admin/users/e5c2deb7-ab3a-4ba7-a57f-ded08442f292/demote` | token bạn đọc | `{"status": 403, "code": "FORBIDDEN", "message": "access denied", "timestamp": "2026-11-30T06:58:45.906548Z"}` |
| 404 | USER_NOT_FOUND | Người dùng không tồn tại | `POST /api/v1/admin/users/00000000-0000-0000-0000-000000000000/demote` | token ADMIN | `{"status": 404, "code": "USER_NOT_FOUND", "message": "user not found", "timestamp": "2026-11-30T06:58:42.558414900Z"}` |
| 422 | CANNOT_DEMOTE_LAST_ACTIVE_ADMIN | ⚠ chưa tái hiện được | — | — | — |
| 422 | CANNOT_DEMOTE_SELF | Tự hạ quyền chính mình | `POST /api/v1/admin/users/3dd0b3a2-36c8-40b8-a85e-0a321a20a658/demote` | token ADMIN | `{"status": 422, "code": "CANNOT_DEMOTE_SELF", "message": "admins cannot demote their own account", "timestamp": "2026-11-30T06:58:42.274658400Z"}` |

## Quản trị — Thống kê

### GET `/api/v1/admin/stats/overview`

Số liệu tổng quan bảng điều khiển

| HTTP | Mã lỗi | Tình huống | Request đã gọi | Xác thực | Phản hồi (rút gọn) |
|---|---|---|---|---|---|
| 200 | — | Số liệu tổng quan | `GET /api/v1/admin/stats/overview` | token ADMIN | `{"totalUsers": 7, "totalAdmins": 1, "activeBooks": 2, "totalCopies": 6, "availableCopies": 5, "loansByStatus": {"ACTIVE": 0, "PENDING_RETURN": 0, "OVE…` |
| 401 | UNAUTHORIZED | Không gửi token | `GET /api/v1/admin/stats/overview` | không gửi token | `{"status": 401, "code": "UNAUTHORIZED", "message": "not authenticated or invalid token", "timestamp": "2026-11-30T06:58:45.962466600Z"}` |
| 403 | ACCOUNT_DISABLED | Tài khoản đã bị khóa | `GET /api/v1/admin/stats/overview` | token tài khoản bị khóa | `{"status": 403, "code": "ACCOUNT_DISABLED", "message": "account is disabled", "timestamp": "2026-11-30T06:58:45.969781300Z"}` |
| 403 | FORBIDDEN | Token không có quyền ADMIN | `GET /api/v1/admin/stats/overview` | token bạn đọc | `{"status": 403, "code": "FORBIDDEN", "message": "access denied", "timestamp": "2026-11-30T06:58:45.998632100Z"}` |

## Quản trị — Canary

### GET `/api/v1/admin/canary-tokens`

Danh sách canary token (lọc, phân trang)

| HTTP | Mã lỗi | Tình huống | Request đã gọi | Xác thực | Phản hồi (rút gọn) |
|---|---|---|---|---|---|
| 200 | — | Lọc token còn hạn của sách | `GET /api/v1/admin/canary-tokens?status=ACTIVE&bookId=3b23f2e8-5475-4e24-bab0-ffa69eabecdb` | token ADMIN | `{"content": [{"id": "767be9c1-b4e3-4025-9c12-e21e236dd12a", "tokenPrefix": "cnr_Vvys_i", "book": {"id": "3b23f2e8-5475-4e24-bab0-ffa69eabecdb", "title…` |
| 400 | SpringError | bookId không hợp lệ | `GET /api/v1/admin/canary-tokens?bookId=abc` | token ADMIN | `{"timestamp": "2026-11-30T06:58:46.075Z", "status": 400, "error": "Bad Request", "path": "/api/v1/admin/canary-tokens"}` |
| 401 | UNAUTHORIZED | Không gửi token | `GET /api/v1/admin/canary-tokens` | không gửi token | `{"status": 401, "code": "UNAUTHORIZED", "message": "not authenticated or invalid token", "timestamp": "2026-11-30T06:58:46.025565900Z"}` |
| 403 | ACCOUNT_DISABLED | Tài khoản đã bị khóa | `GET /api/v1/admin/canary-tokens` | token tài khoản bị khóa | `{"status": 403, "code": "ACCOUNT_DISABLED", "message": "account is disabled", "timestamp": "2026-11-30T06:58:46.047432800Z"}` |
| 403 | FORBIDDEN | Token không có quyền ADMIN | `GET /api/v1/admin/canary-tokens` | token bạn đọc | `{"status": 403, "code": "FORBIDDEN", "message": "access denied", "timestamp": "2026-11-30T06:58:46.052674Z"}` |

### GET `/api/v1/admin/canary-tokens/groups`

Token gom nhóm theo người đọc và sách

| HTTP | Mã lỗi | Tình huống | Request đã gọi | Xác thực | Phản hồi (rút gọn) |
|---|---|---|---|---|---|
| 200 | — | Gom theo người đọc và sách | `GET /api/v1/admin/canary-tokens/groups` | token ADMIN | `{"content": [{"book": {"id": "3b23f2e8-5475-4e24-bab0-ffa69eabecdb", "title": "Kiến trúc SOA 7a3fc0 (tái bản)"}, "user": {"id": "e5c2deb7-ab3a-4ba7-a5…` |
| 400 | SpringError | bookId không hợp lệ | `GET /api/v1/admin/canary-tokens/groups?bookId=abc` | token ADMIN | `{"timestamp": "2026-11-30T06:58:46.165Z", "status": 400, "error": "Bad Request", "path": "/api/v1/admin/canary-tokens/groups"}` |
| 401 | UNAUTHORIZED | Không gửi token | `GET /api/v1/admin/canary-tokens/groups` | không gửi token | `{"status": 401, "code": "UNAUTHORIZED", "message": "not authenticated or invalid token", "timestamp": "2026-11-30T06:58:46.101375400Z"}` |
| 403 | ACCOUNT_DISABLED | Tài khoản đã bị khóa | `GET /api/v1/admin/canary-tokens/groups` | token tài khoản bị khóa | `{"status": 403, "code": "ACCOUNT_DISABLED", "message": "account is disabled", "timestamp": "2026-11-30T06:58:46.119792100Z"}` |
| 403 | FORBIDDEN | Token không có quyền ADMIN | `GET /api/v1/admin/canary-tokens/groups` | token bạn đọc | `{"status": 403, "code": "FORBIDDEN", "message": "access denied", "timestamp": "2026-11-30T06:58:46.150293800Z"}` |

### GET `/api/v1/admin/canary-tokens/{tokenId}`

Chi tiết canary token và cờ rủi ro

| HTTP | Mã lỗi | Tình huống | Request đã gọi | Xác thực | Phản hồi (rút gọn) |
|---|---|---|---|---|---|
| 200 | — | Token tồn tại | `GET /api/v1/admin/canary-tokens/767be9c1-b4e3-4025-9c12-e21e236dd12a` | token ADMIN | `{"summary": {"id": "767be9c1-b4e3-4025-9c12-e21e236dd12a", "tokenPrefix": "cnr_Vvys_i", "book": {"id": "3b23f2e8-5475-4e24-bab0-ffa69eabecdb", "title"…` |
| 400 | SpringError | tokenId không phải UUID | `GET /api/v1/admin/canary-tokens/abc` | token ADMIN | `{"timestamp": "2026-11-30T06:58:46.229Z", "status": 400, "error": "Bad Request", "path": "/api/v1/admin/canary-tokens/abc"}` |
| 401 | UNAUTHORIZED | Không gửi token | `GET /api/v1/admin/canary-tokens/767be9c1-b4e3-4025-9c12-e21e236dd12a` | không gửi token | `{"status": 401, "code": "UNAUTHORIZED", "message": "not authenticated or invalid token", "timestamp": "2026-11-30T06:58:46.178426500Z"}` |
| 403 | ACCOUNT_DISABLED | Tài khoản đã bị khóa | `GET /api/v1/admin/canary-tokens/767be9c1-b4e3-4025-9c12-e21e236dd12a` | token tài khoản bị khóa | `{"status": 403, "code": "ACCOUNT_DISABLED", "message": "account is disabled", "timestamp": "2026-11-30T06:58:46.197152500Z"}` |
| 403 | FORBIDDEN | Token không có quyền ADMIN | `GET /api/v1/admin/canary-tokens/767be9c1-b4e3-4025-9c12-e21e236dd12a` | token bạn đọc | `{"status": 403, "code": "FORBIDDEN", "message": "access denied", "timestamp": "2026-11-30T06:58:46.212487300Z"}` |
| 404 | CANARY_TOKEN_NOT_FOUND | Token không tồn tại | `GET /api/v1/admin/canary-tokens/00000000-0000-0000-0000-000000000000` | token ADMIN | `{"status": 404, "code": "CANARY_TOKEN_NOT_FOUND", "message": "reading link not found", "timestamp": "2026-11-30T06:58:36.751438500Z"}` |

### GET `/api/v1/admin/canary-tokens/{tokenId}/accesses`

Lịch sử truy cập của token

| HTTP | Mã lỗi | Tình huống | Request đã gọi | Xác thực | Phản hồi (rút gọn) |
|---|---|---|---|---|---|
| 200 | — | Token đã được đọc | `GET /api/v1/admin/canary-tokens/767be9c1-b4e3-4025-9c12-e21e236dd12a/accesses` | token ADMIN | `{"content": [{"id": 510, "accessedAt": "2026-11-30T06:58:36.487851Z", "ipHash": "ce7099dac5b4b73bb777dc8f53fd2b5a72e8bfc3c889c051ebed77c51e935b9a", "u…` |
| 400 | SpringError | tokenId không phải UUID | `GET /api/v1/admin/canary-tokens/abc/accesses` | token ADMIN | `{"timestamp": "2026-11-30T06:58:46.309Z", "status": 400, "error": "Bad Request", "path": "/api/v1/admin/canary-tokens/abc/accesses"}` |
| 401 | UNAUTHORIZED | Không gửi token | `GET /api/v1/admin/canary-tokens/767be9c1-b4e3-4025-9c12-e21e236dd12a/accesses` | không gửi token | `{"status": 401, "code": "UNAUTHORIZED", "message": "not authenticated or invalid token", "timestamp": "2026-11-30T06:58:46.256212400Z"}` |
| 403 | ACCOUNT_DISABLED | Tài khoản đã bị khóa | `GET /api/v1/admin/canary-tokens/767be9c1-b4e3-4025-9c12-e21e236dd12a/accesses` | token tài khoản bị khóa | `{"status": 403, "code": "ACCOUNT_DISABLED", "message": "account is disabled", "timestamp": "2026-11-30T06:58:46.277782600Z"}` |
| 403 | FORBIDDEN | Token không có quyền ADMIN | `GET /api/v1/admin/canary-tokens/767be9c1-b4e3-4025-9c12-e21e236dd12a/accesses` | token bạn đọc | `{"status": 403, "code": "FORBIDDEN", "message": "access denied", "timestamp": "2026-11-30T06:58:46.281743400Z"}` |
| 404 | CANARY_TOKEN_NOT_FOUND | Token không tồn tại | `GET /api/v1/admin/canary-tokens/00000000-0000-0000-0000-000000000000/accesses` | token ADMIN | `{"status": 404, "code": "CANARY_TOKEN_NOT_FOUND", "message": "reading link not found", "timestamp": "2026-11-30T06:58:36.770120900Z"}` |

### GET `/api/v1/admin/canary-tokens/{tokenId}/events`

Dòng thời gian sự kiện đọc của token

| HTTP | Mã lỗi | Tình huống | Request đã gọi | Xác thực | Phản hồi (rút gọn) |
|---|---|---|---|---|---|
| 200 | — | Token có sự kiện | `GET /api/v1/admin/canary-tokens/767be9c1-b4e3-4025-9c12-e21e236dd12a/events` | token ADMIN | `{"content": [{"id": 5, "occurredAt": "2026-11-30T06:58:36.544095Z", "event": "OPEN", "detail": "mở trình đọc", "ipAddress": "127.0.0.1"}], "empty": fa…` |
| 400 | SpringError | tokenId không phải UUID | `GET /api/v1/admin/canary-tokens/abc/events` | token ADMIN | `{"timestamp": "2026-11-30T06:58:46.372Z", "status": 400, "error": "Bad Request", "path": "/api/v1/admin/canary-tokens/abc/events"}` |
| 401 | UNAUTHORIZED | Không gửi token | `GET /api/v1/admin/canary-tokens/767be9c1-b4e3-4025-9c12-e21e236dd12a/events` | không gửi token | `{"status": 401, "code": "UNAUTHORIZED", "message": "not authenticated or invalid token", "timestamp": "2026-11-30T06:58:46.312172300Z"}` |
| 403 | ACCOUNT_DISABLED | Tài khoản đã bị khóa | `GET /api/v1/admin/canary-tokens/767be9c1-b4e3-4025-9c12-e21e236dd12a/events` | token tài khoản bị khóa | `{"status": 403, "code": "ACCOUNT_DISABLED", "message": "account is disabled", "timestamp": "2026-11-30T06:58:46.335641Z"}` |
| 403 | FORBIDDEN | Token không có quyền ADMIN | `GET /api/v1/admin/canary-tokens/767be9c1-b4e3-4025-9c12-e21e236dd12a/events` | token bạn đọc | `{"status": 403, "code": "FORBIDDEN", "message": "access denied", "timestamp": "2026-11-30T06:58:46.338800200Z"}` |
| 404 | CANARY_TOKEN_NOT_FOUND | Token không tồn tại | `GET /api/v1/admin/canary-tokens/00000000-0000-0000-0000-000000000000/events` | token ADMIN | `{"status": 404, "code": "CANARY_TOKEN_NOT_FOUND", "message": "reading link not found", "timestamp": "2026-11-30T06:58:36.785991400Z"}` |

### GET `/api/v1/admin/canary-tokens/lookup`

Tra cứu theo token, URL hoặc tiền tố

| HTTP | Mã lỗi | Tình huống | Request đã gọi | Xác thực | Phản hồi (rút gọn) |
|---|---|---|---|---|---|
| 200 | — | Tra theo token đầy đủ | `GET /api/v1/admin/canary-tokens/lookup?value=<canary-token>` | token ADMIN | `{"matched": true, "matchType": "TOKEN", "tokens": [{"id": "767be9c1-b4e3-4025-9c12-e21e236dd12a", "tokenPrefix": "cnr_Vvys_i", "book": {"id": "3b23f2e…` |
| 400 | SpringError | Thiếu tham số value | `GET /api/v1/admin/canary-tokens/lookup` | token ADMIN | `{"timestamp": "2026-11-30T06:58:36.735Z", "status": 400, "error": "Bad Request", "path": "/api/v1/admin/canary-tokens/lookup"}` |
| 400 | VALIDATION_FAILED | Tiền tố ngắn hơn 6 ký tự | `GET /api/v1/admin/canary-tokens/lookup?value=ab` | token ADMIN | `{"status": 400, "code": "VALIDATION_FAILED", "message": "invalid request data", "timestamp": "2026-11-30T06:58:36.725497300Z"}` |
| 401 | UNAUTHORIZED | Không gửi token | `GET /api/v1/admin/canary-tokens/lookup` | không gửi token | `{"status": 401, "code": "UNAUTHORIZED", "message": "not authenticated or invalid token", "timestamp": "2026-11-30T06:58:46.377354100Z"}` |
| 403 | ACCOUNT_DISABLED | Tài khoản đã bị khóa | `GET /api/v1/admin/canary-tokens/lookup` | token tài khoản bị khóa | `{"status": 403, "code": "ACCOUNT_DISABLED", "message": "account is disabled", "timestamp": "2026-11-30T06:58:46.382715900Z"}` |
| 403 | FORBIDDEN | Token không có quyền ADMIN | `GET /api/v1/admin/canary-tokens/lookup` | token bạn đọc | `{"status": 403, "code": "FORBIDDEN", "message": "access denied", "timestamp": "2026-11-30T06:58:46.386896900Z"}` |

### POST `/api/v1/admin/canary-tokens/{tokenId}/revoke`

Thu hồi một canary token

| HTTP | Mã lỗi | Tình huống | Request đã gọi | Xác thực | Phản hồi (rút gọn) |
|---|---|---|---|---|---|
| 200 | — | Thu hồi token | `POST /api/v1/admin/canary-tokens/767be9c1-b4e3-4025-9c12-e21e236dd12a/revoke` | token ADMIN | `{"summary": {"id": "767be9c1-b4e3-4025-9c12-e21e236dd12a", "tokenPrefix": "cnr_Vvys_i", "book": {"id": "3b23f2e8-5475-4e24-bab0-ffa69eabecdb", "title"…` |
| 400 | SpringError | tokenId không phải UUID | `POST /api/v1/admin/canary-tokens/abc/revoke` | token ADMIN | `{"timestamp": "2026-11-30T06:58:46.450Z", "status": 400, "error": "Bad Request", "path": "/api/v1/admin/canary-tokens/abc/revoke"}` |
| 400 | VALIDATION_FAILED | JSON sai cú pháp | `POST /api/v1/admin/canary-tokens/767be9c1-b4e3-4025-9c12-e21e236dd12a/revoke` | token ADMIN | `{"status": 400, "code": "VALIDATION_FAILED", "message": "invalid request data", "timestamp": "2026-11-30T06:58:46.462167700Z"}` |
| 401 | UNAUTHORIZED | Không gửi token | `POST /api/v1/admin/canary-tokens/767be9c1-b4e3-4025-9c12-e21e236dd12a/revoke` | không gửi token | `{"status": 401, "code": "UNAUTHORIZED", "message": "not authenticated or invalid token", "timestamp": "2026-11-30T06:58:46.409633500Z"}` |
| 403 | ACCOUNT_DISABLED | Tài khoản đã bị khóa | `POST /api/v1/admin/canary-tokens/767be9c1-b4e3-4025-9c12-e21e236dd12a/revoke` | token tài khoản bị khóa | `{"status": 403, "code": "ACCOUNT_DISABLED", "message": "account is disabled", "timestamp": "2026-11-30T06:58:46.429610200Z"}` |
| 403 | FORBIDDEN | Token không có quyền ADMIN | `POST /api/v1/admin/canary-tokens/767be9c1-b4e3-4025-9c12-e21e236dd12a/revoke` | token bạn đọc | `{"status": 403, "code": "FORBIDDEN", "message": "access denied", "timestamp": "2026-11-30T06:58:46.439133400Z"}` |
| 404 | CANARY_TOKEN_NOT_FOUND | Token không tồn tại | `POST /api/v1/admin/canary-tokens/00000000-0000-0000-0000-000000000000/revoke` | token ADMIN | `{"status": 404, "code": "CANARY_TOKEN_NOT_FOUND", "message": "reading link not found", "timestamp": "2026-11-30T06:58:36.802980900Z"}` |

### POST `/api/v1/admin/canary-tokens/revoke-for-user`

Thu hồi mọi token của một người dùng

| HTTP | Mã lỗi | Tình huống | Request đã gọi | Xác thực | Phản hồi (rút gọn) |
|---|---|---|---|---|---|
| 200 | — | Thu hồi mọi token của bạn đọc | `POST /api/v1/admin/canary-tokens/revoke-for-user` | token ADMIN | `{"revoked": 4}` |
| 400 | VALIDATION_FAILED | Thiếu trường bắt buộc | `POST /api/v1/admin/canary-tokens/revoke-for-user` | token ADMIN | `{"status": 400, "code": "VALIDATION_FAILED", "message": "invalid request data", "timestamp": "2026-11-30T06:58:46.494126100Z", "fieldErrors": {"userId…` |
| 401 | UNAUTHORIZED | Không gửi token | `POST /api/v1/admin/canary-tokens/revoke-for-user` | không gửi token | `{"status": 401, "code": "UNAUTHORIZED", "message": "not authenticated or invalid token", "timestamp": "2026-11-30T06:58:46.466338700Z"}` |
| 403 | ACCOUNT_DISABLED | Tài khoản đã bị khóa | `POST /api/v1/admin/canary-tokens/revoke-for-user` | token tài khoản bị khóa | `{"status": 403, "code": "ACCOUNT_DISABLED", "message": "account is disabled", "timestamp": "2026-11-30T06:58:46.477244400Z"}` |
| 403 | FORBIDDEN | Token không có quyền ADMIN | `POST /api/v1/admin/canary-tokens/revoke-for-user` | token bạn đọc | `{"status": 403, "code": "FORBIDDEN", "message": "access denied", "timestamp": "2026-11-30T06:58:46.484504900Z"}` |

## Quản trị — Sự kiện bảo mật

### GET `/api/v1/admin/security-events`

Danh sách sự kiện bảo mật (lọc, phân trang)

| HTTP | Mã lỗi | Tình huống | Request đã gọi | Xác thực | Phản hồi (rút gọn) |
|---|---|---|---|---|---|
| 200 | — | Lọc theo mức độ và người dùng | `GET /api/v1/admin/security-events?severity=MEDIUM&userId=e5c2deb7-ab3a-4ba7-a57f-ded08442f292` | token ADMIN | `{"content": [{"id": "0efcc25b-6243-4f29-a8b7-cae142daab99", "userId": "e5c2deb7-ab3a-4ba7-a57f-ded08442f292", "userEmail": "reader-7a3fc0@example.com"…` |
| 400 | SpringError | eventType không hợp lệ | `GET /api/v1/admin/security-events?eventType=abc` | token ADMIN | `{"timestamp": "2026-11-30T06:58:46.601Z", "status": 400, "error": "Bad Request", "path": "/api/v1/admin/security-events"}` |
| 401 | UNAUTHORIZED | Không gửi token | `GET /api/v1/admin/security-events` | không gửi token | `{"status": 401, "code": "UNAUTHORIZED", "message": "not authenticated or invalid token", "timestamp": "2026-11-30T06:58:46.517690900Z"}` |
| 403 | ACCOUNT_DISABLED | Tài khoản đã bị khóa | `GET /api/v1/admin/security-events` | token tài khoản bị khóa | `{"status": 403, "code": "ACCOUNT_DISABLED", "message": "account is disabled", "timestamp": "2026-11-30T06:58:46.539811700Z"}` |
| 403 | FORBIDDEN | Token không có quyền ADMIN | `GET /api/v1/admin/security-events` | token bạn đọc | `{"status": 403, "code": "FORBIDDEN", "message": "access denied", "timestamp": "2026-11-30T06:58:46.568777600Z"}` |

## Quản trị — Kiểm duyệt đánh giá

### GET `/api/v1/admin/reviews`

Danh sách toàn bộ đánh giá

| HTTP | Mã lỗi | Tình huống | Request đã gọi | Xác thực | Phản hồi (rút gọn) |
|---|---|---|---|---|---|
| 200 | — | Danh sách đánh giá | `GET /api/v1/admin/reviews` | token ADMIN | `{"content": [{"id": "18d7c40a-5de9-4a87-adf4-d3d1d5088b36", "bookId": "3b23f2e8-5475-4e24-bab0-ffa69eabecdb", "userId": "e5c2deb7-ab3a-4ba7-a57f-ded08…` |
| 401 | UNAUTHORIZED | Không gửi token | `GET /api/v1/admin/reviews` | không gửi token | `{"status": 401, "code": "UNAUTHORIZED", "message": "not authenticated or invalid token", "timestamp": "2026-11-30T06:58:46.626987700Z"}` |
| 403 | ACCOUNT_DISABLED | Tài khoản đã bị khóa | `GET /api/v1/admin/reviews` | token tài khoản bị khóa | `{"status": 403, "code": "ACCOUNT_DISABLED", "message": "account is disabled", "timestamp": "2026-11-30T06:58:46.646250200Z"}` |
| 403 | FORBIDDEN | Token không có quyền ADMIN | `GET /api/v1/admin/reviews` | token bạn đọc | `{"status": 403, "code": "FORBIDDEN", "message": "access denied", "timestamp": "2026-11-30T06:58:46.661786500Z"}` |

### PATCH `/api/v1/admin/reviews/{reviewId}/hide`

Ẩn đánh giá

| HTTP | Mã lỗi | Tình huống | Request đã gọi | Xác thực | Phản hồi (rút gọn) |
|---|---|---|---|---|---|
| 200 | — | Ẩn đánh giá | `PATCH /api/v1/admin/reviews/18d7c40a-5de9-4a87-adf4-d3d1d5088b36/hide` | token ADMIN | `{"message": "Review has been hidden successfully"}` |
| 400 | SpringError | reviewId không phải UUID | `PATCH /api/v1/admin/reviews/abc/hide` | token ADMIN | `{"timestamp": "2026-11-30T06:58:46.712Z", "status": 400, "error": "Bad Request", "path": "/api/v1/admin/reviews/abc/hide"}` |
| 401 | UNAUTHORIZED | Không gửi token | `PATCH /api/v1/admin/reviews/00000000-0000-0000-0000-000000000000/hide` | không gửi token | `{"status": 401, "code": "UNAUTHORIZED", "message": "not authenticated or invalid token", "timestamp": "2026-11-30T06:58:46.674053800Z"}` |
| 403 | ACCOUNT_DISABLED | Tài khoản đã bị khóa | `PATCH /api/v1/admin/reviews/00000000-0000-0000-0000-000000000000/hide` | token tài khoản bị khóa | `{"status": 403, "code": "ACCOUNT_DISABLED", "message": "account is disabled", "timestamp": "2026-11-30T06:58:46.692992200Z"}` |
| 403 | FORBIDDEN | Token không có quyền ADMIN | `PATCH /api/v1/admin/reviews/00000000-0000-0000-0000-000000000000/hide` | token bạn đọc | `{"status": 403, "code": "FORBIDDEN", "message": "access denied", "timestamp": "2026-11-30T06:58:46.707819Z"}` |
| 404 | REVIEW_NOT_FOUND | Đánh giá không tồn tại | `PATCH /api/v1/admin/reviews/00000000-0000-0000-0000-000000000000/hide` | token ADMIN | `{"status": 404, "code": "REVIEW_NOT_FOUND", "message": "Review not found: 00000000-0000-0000-0000-000000000000", "timestamp": "2026-11-30T06:58:41.975…` |

### PATCH `/api/v1/admin/reviews/{reviewId}/restore`

Khôi phục đánh giá

| HTTP | Mã lỗi | Tình huống | Request đã gọi | Xác thực | Phản hồi (rút gọn) |
|---|---|---|---|---|---|
| 200 | — | Khôi phục | `PATCH /api/v1/admin/reviews/18d7c40a-5de9-4a87-adf4-d3d1d5088b36/restore` | token ADMIN | `{"message": "Review has been restored successfully"}` |
| 400 | SpringError | reviewId không phải UUID | `PATCH /api/v1/admin/reviews/abc/restore` | token ADMIN | `{"timestamp": "2026-11-30T06:58:46.739Z", "status": 400, "error": "Bad Request", "path": "/api/v1/admin/reviews/abc/restore"}` |
| 401 | UNAUTHORIZED | Không gửi token | `PATCH /api/v1/admin/reviews/00000000-0000-0000-0000-000000000000/restore` | không gửi token | `{"status": 401, "code": "UNAUTHORIZED", "message": "not authenticated or invalid token", "timestamp": "2026-11-30T06:58:46.714739900Z"}` |
| 403 | ACCOUNT_DISABLED | Tài khoản đã bị khóa | `PATCH /api/v1/admin/reviews/00000000-0000-0000-0000-000000000000/restore` | token tài khoản bị khóa | `{"status": 403, "code": "ACCOUNT_DISABLED", "message": "account is disabled", "timestamp": "2026-11-30T06:58:46.717932800Z"}` |
| 403 | FORBIDDEN | Token không có quyền ADMIN | `PATCH /api/v1/admin/reviews/00000000-0000-0000-0000-000000000000/restore` | token bạn đọc | `{"status": 403, "code": "FORBIDDEN", "message": "access denied", "timestamp": "2026-11-30T06:58:46.721235100Z"}` |
| 404 | REVIEW_NOT_FOUND | Đánh giá không tồn tại | `PATCH /api/v1/admin/reviews/00000000-0000-0000-0000-000000000000/restore` | token ADMIN | `{"status": 404, "code": "REVIEW_NOT_FOUND", "message": "Review not found: 00000000-0000-0000-0000-000000000000", "timestamp": "2026-11-30T06:58:41.997…` |

### DELETE `/api/v1/admin/reviews/{reviewId}`

Xóa đánh giá

| HTTP | Mã lỗi | Tình huống | Request đã gọi | Xác thực | Phản hồi (rút gọn) |
|---|---|---|---|---|---|
| 204 | — | Admin xóa | `DELETE /api/v1/admin/reviews/1d61cedf-2a5d-433b-9013-774102aa304b` | token ADMIN | `(không có body)` |
| 204 | — | Admin xóa | `DELETE /api/v1/admin/reviews/1d61cedf-2a5d-433b-9013-774102aa304b` | token ADMIN | `(không có body)` |
| 400 | SpringError | reviewId không phải UUID | `DELETE /api/v1/admin/reviews/abc` | token ADMIN | `{"timestamp": "2026-11-30T06:58:46.803Z", "status": 400, "error": "Bad Request", "path": "/api/v1/admin/reviews/abc"}` |
| 401 | UNAUTHORIZED | Không gửi token | `DELETE /api/v1/admin/reviews/00000000-0000-0000-0000-000000000000` | không gửi token | `{"status": 401, "code": "UNAUTHORIZED", "message": "not authenticated or invalid token", "timestamp": "2026-11-30T06:58:46.752055800Z"}` |
| 403 | ACCOUNT_DISABLED | Tài khoản đã bị khóa | `DELETE /api/v1/admin/reviews/00000000-0000-0000-0000-000000000000` | token tài khoản bị khóa | `{"status": 403, "code": "ACCOUNT_DISABLED", "message": "account is disabled", "timestamp": "2026-11-30T06:58:46.770936900Z"}` |
| 403 | FORBIDDEN | Token không có quyền ADMIN | `DELETE /api/v1/admin/reviews/00000000-0000-0000-0000-000000000000` | token bạn đọc | `{"status": 403, "code": "FORBIDDEN", "message": "access denied", "timestamp": "2026-11-30T06:58:46.774680700Z"}` |
| 404 | REVIEW_NOT_FOUND | Đánh giá không tồn tại | `DELETE /api/v1/admin/reviews/00000000-0000-0000-0000-000000000000` | token ADMIN | `{"status": 404, "code": "REVIEW_NOT_FOUND", "message": "Review not found: 00000000-0000-0000-0000-000000000000", "timestamp": "2026-11-30T06:58:42.028…` |
