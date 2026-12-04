# Minh chứng gọi API

Thu lúc 2026-11-30T10:06:25Z từ backend chạy với database tạm. File này được sinh tự động bởi `.tools/enrich_openapi.py`, không sửa tay.

- Số API: **78**; có ca thành công đã gọi thật: **74**.
- Số ca (HTTP status + mã lỗi): **460**; đã gọi thật: **431**; chưa tái hiện được: **29**.
- Token và mật khẩu đã được che; danh sách rút còn 2 phần tử. Phản hồi đầy đủ nằm trong `examples.json` và Swagger UI.

## Xác thực công khai

### POST `/api/v1/public/auth/register`

Đăng ký tài khoản bằng email (gửi OTP xác thực)

| HTTP | Mã lỗi | Tình huống | Request đã gọi | Xác thực | Phản hồi (rút gọn) |
|---|---|---|---|---|---|
| 200 | — | Đăng ký tài khoản mới | `POST /api/v1/public/auth/register` | không gửi token | `{"message": "Registration received. Check your email to verify the account."}` |
| 400 | VALIDATION_FAILED | Thiếu trường bắt buộc | `POST /api/v1/public/auth/register` | không gửi token | `{"status": 400, "code": "VALIDATION_FAILED", "message": "invalid request data", "timestamp": "2026-11-30T10:06:24.988345606Z", "fieldErrors": {"passwo…` |
| 401 | UNAUTHORIZED | Gửi kèm Bearer token không hợp lệ | `POST /api/v1/public/auth/register` | token không hợp lệ | `{"status": 401, "code": "UNAUTHORIZED", "message": "not authenticated or invalid token", "timestamp": "2026-11-30T10:06:24.987076985Z"}` |
| 409 | EMAIL_ALREADY_REGISTERED | Email đã đăng ký | `POST /api/v1/public/auth/register` | không gửi token | `{"status": 409, "code": "EMAIL_ALREADY_REGISTERED", "message": "email is already registered", "timestamp": "2026-11-30T10:06:21.809501569Z"}` |
| 503 | EMAIL_VERIFICATION_DELIVERY_FAILED | Mail server không hoạt động | `POST /api/v1/public/auth/register` | không gửi token | `{"status": 503, "code": "EMAIL_VERIFICATION_DELIVERY_FAILED", "message": "verification email could not be delivered; request a new email and try again…` |

### POST `/api/v1/public/auth/login`

Đăng nhập bằng email và mật khẩu

| HTTP | Mã lỗi | Tình huống | Request đã gọi | Xác thực | Phản hồi (rút gọn) |
|---|---|---|---|---|---|
| 200 | — | Đăng nhập đúng email và mật khẩu | `POST /api/v1/public/auth/login` | không gửi token | `{"accessToken": "<access-token>", "refreshToken": "<refresh-token>", "user": {"id": "9121d6ae-b047-474e-b43e-8b05e0a8337b", "fullName": "Người dùng ad…` |
| 400 | VALIDATION_FAILED | Thiếu trường bắt buộc | `POST /api/v1/public/auth/login` | không gửi token | `{"status": 400, "code": "VALIDATION_FAILED", "message": "invalid request data", "timestamp": "2026-11-30T10:06:24.990042286Z", "fieldErrors": {"email"…` |
| 401 | UNAUTHORIZED | Sai mật khẩu | `POST /api/v1/public/auth/login` | không gửi token | `{"status": 401, "code": "UNAUTHORIZED", "message": "not authenticated or invalid token", "timestamp": "2026-11-30T10:06:22.918783693Z"}` |
| 403 | ACCOUNT_DISABLED | Tài khoản bị khóa | `POST /api/v1/public/auth/login` | không gửi token | `{"status": 403, "code": "ACCOUNT_DISABLED", "message": "account is disabled", "timestamp": "2026-11-30T10:06:24.950473590Z"}` |
| 403 | EMAIL_NOT_VERIFIED | Email chưa xác thực | `POST /api/v1/public/auth/login` | không gửi token | `{"status": 403, "code": "EMAIL_NOT_VERIFIED", "message": "verify your email before signing in", "timestamp": "2026-11-30T10:06:22.265042526Z"}` |
| 409 | GOOGLE_ACCOUNT_ONLY | Tài khoản chỉ đăng nhập bằng Google | `POST /api/v1/public/auth/login` | không gửi token | `{"status": 409, "code": "GOOGLE_ACCOUNT_ONLY", "message": "this account signs in with Google", "timestamp": "2026-11-30T10:06:23.092327039Z"}` |

### POST `/api/v1/public/auth/google`

Đăng nhập bằng Google ID token

| HTTP | Mã lỗi | Tình huống | Request đã gọi | Xác thực | Phản hồi (rút gọn) |
|---|---|---|---|---|---|
| 200 | — | ⚠ chưa tái hiện được | — | — | — |
| 400 | VALIDATION_FAILED | Thiếu trường bắt buộc | `POST /api/v1/public/auth/google` | không gửi token | `{"status": 400, "code": "VALIDATION_FAILED", "message": "invalid request data", "timestamp": "2026-11-30T10:06:24.991605060Z", "fieldErrors": {"idToke…` |
| 401 | UNAUTHORIZED | ID token không hợp lệ | `POST /api/v1/public/auth/google` | không gửi token | `{"status": 401, "code": "UNAUTHORIZED", "message": "not authenticated or invalid token", "timestamp": "2026-11-30T10:06:22.920587435Z"}` |
| 403 | ACCOUNT_DISABLED | ⚠ chưa tái hiện được | — | — | — |
| 409 | EMAIL_ALREADY_REGISTERED | ⚠ chưa tái hiện được | — | — | — |
| 409 | EMAIL_REGISTERED_WITH_PASSWORD | ⚠ chưa tái hiện được | — | — | — |

### POST `/api/v1/public/auth/refresh`

Đổi refresh token lấy cặp token mới

| HTTP | Mã lỗi | Tình huống | Request đã gọi | Xác thực | Phản hồi (rút gọn) |
|---|---|---|---|---|---|
| 200 | — | Refresh token còn hạn | `POST /api/v1/public/auth/refresh` | không gửi token | `{"accessToken": "<access-token>", "refreshToken": "<refresh-token>"}` |
| 400 | VALIDATION_FAILED | Thiếu trường bắt buộc | `POST /api/v1/public/auth/refresh` | không gửi token | `{"status": 400, "code": "VALIDATION_FAILED", "message": "invalid request data", "timestamp": "2026-11-30T10:06:24.993853530Z", "fieldErrors": {"refres…` |
| 401 | UNAUTHORIZED | Refresh token sai | `POST /api/v1/public/auth/refresh` | không gửi token | `{"status": 401, "code": "UNAUTHORIZED", "message": "not authenticated or invalid token", "timestamp": "2026-11-30T10:06:22.929833162Z"}` |

### POST `/api/v1/public/auth/logout`

Thu hồi refresh token (đăng xuất)

| HTTP | Mã lỗi | Tình huống | Request đã gọi | Xác thực | Phản hồi (rút gọn) |
|---|---|---|---|---|---|
| 204 | — | Đăng xuất | `POST /api/v1/public/auth/logout` | không gửi token | `(không có body)` |
| 204 | — | Đăng xuất | `POST /api/v1/public/auth/logout` | không gửi token | `(không có body)` |
| 400 | VALIDATION_FAILED | Thiếu trường bắt buộc | `POST /api/v1/public/auth/logout` | không gửi token | `{"status": 400, "code": "VALIDATION_FAILED", "message": "invalid request data", "timestamp": "2026-11-30T10:06:24.995895476Z", "fieldErrors": {"refres…` |
| 401 | UNAUTHORIZED | Gửi kèm Bearer token không hợp lệ | `POST /api/v1/public/auth/logout` | token không hợp lệ | `{"status": 401, "code": "UNAUTHORIZED", "message": "not authenticated or invalid token", "timestamp": "2026-11-30T10:06:24.994992436Z"}` |

### POST `/api/v1/public/auth/password-reset/request`

Yêu cầu gửi email đặt lại mật khẩu

| HTTP | Mã lỗi | Tình huống | Request đã gọi | Xác thực | Phản hồi (rút gọn) |
|---|---|---|---|---|---|
| 200 | — | Email đã đăng ký | `POST /api/v1/public/auth/password-reset/request` | không gửi token | `{"message": "If the account is eligible, password reset instructions will be sent."}` |
| 400 | VALIDATION_FAILED | Thiếu trường bắt buộc | `POST /api/v1/public/auth/password-reset/request` | không gửi token | `{"status": 400, "code": "VALIDATION_FAILED", "message": "invalid request data", "timestamp": "2026-11-30T10:06:24.997511448Z", "fieldErrors": {"email"…` |
| 401 | UNAUTHORIZED | Gửi kèm Bearer token không hợp lệ | `POST /api/v1/public/auth/password-reset/request` | token không hợp lệ | `{"status": 401, "code": "UNAUTHORIZED", "message": "not authenticated or invalid token", "timestamp": "2026-11-30T10:06:24.996585128Z"}` |

### POST `/api/v1/public/auth/password-reset/confirm`

Đặt lại mật khẩu bằng token trong email

| HTTP | Mã lỗi | Tình huống | Request đã gọi | Xác thực | Phản hồi (rút gọn) |
|---|---|---|---|---|---|
| 200 | — | Token lấy từ email | `POST /api/v1/public/auth/password-reset/confirm` | không gửi token | `{"message": "Password has been reset. Please sign in again."}` |
| 400 | EMAIL_VERIFICATION_INVALID | Token đặt lại sai hoặc đã dùng | `POST /api/v1/public/auth/password-reset/confirm` | không gửi token | `{"status": 400, "code": "EMAIL_VERIFICATION_INVALID", "message": "verification code or link is invalid or expired", "timestamp": "2026-12-01T06:38:44.…` |
| 400 | VALIDATION_FAILED | Thiếu trường bắt buộc | `POST /api/v1/public/auth/password-reset/confirm` | không gửi token | `{"status": 400, "code": "VALIDATION_FAILED", "message": "invalid request data", "timestamp": "2026-11-30T10:06:24.999155769Z", "fieldErrors": {"token"…` |
| 401 | UNAUTHORIZED | Gửi kèm Bearer token không hợp lệ | `POST /api/v1/public/auth/password-reset/confirm` | token không hợp lệ | `{"status": 401, "code": "UNAUTHORIZED", "message": "not authenticated or invalid token", "timestamp": "2026-12-01T06:38:44.869481106Z"}` |

### POST `/api/v1/public/auth/email-verification/confirm`

Xác thực email bằng mã OTP hoặc token

| HTTP | Mã lỗi | Tình huống | Request đã gọi | Xác thực | Phản hồi (rút gọn) |
|---|---|---|---|---|---|
| 200 | — | Mã OTP lấy từ email | `POST /api/v1/public/auth/email-verification/confirm` | không gửi token | `{"message": "Email verified. You can sign in now."}` |
| 400 | EMAIL_VERIFICATION_INVALID | Mã OTP sai | `POST /api/v1/public/auth/email-verification/confirm` | không gửi token | `{"status": 400, "code": "EMAIL_VERIFICATION_INVALID", "message": "verification code or link is invalid or expired", "timestamp": "2026-11-30T10:06:22.…` |
| 400 | VALIDATION_FAILED | JSON sai cú pháp | `POST /api/v1/public/auth/email-verification/confirm` | không gửi token | `{"status": 400, "code": "VALIDATION_FAILED", "message": "invalid request data", "timestamp": "2026-11-30T10:06:25.000692650Z"}` |
| 401 | UNAUTHORIZED | Gửi kèm Bearer token không hợp lệ | `POST /api/v1/public/auth/email-verification/confirm` | token không hợp lệ | `{"status": 401, "code": "UNAUTHORIZED", "message": "not authenticated or invalid token", "timestamp": "2026-11-30T10:06:24.999872029Z"}` |

### POST `/api/v1/public/auth/email-verification/resend`

Gửi lại email xác thực

| HTTP | Mã lỗi | Tình huống | Request đã gọi | Xác thực | Phản hồi (rút gọn) |
|---|---|---|---|---|---|
| 200 | — | Yêu cầu gửi lại | `POST /api/v1/public/auth/email-verification/resend` | không gửi token | `{"message": "If the account is eligible, verification instructions will be sent."}` |
| 400 | VALIDATION_FAILED | Thiếu trường bắt buộc | `POST /api/v1/public/auth/email-verification/resend` | không gửi token | `{"status": 400, "code": "VALIDATION_FAILED", "message": "invalid request data", "timestamp": "2026-11-30T10:06:25.002600139Z", "fieldErrors": {"email"…` |
| 401 | UNAUTHORIZED | Gửi kèm Bearer token không hợp lệ | `POST /api/v1/public/auth/email-verification/resend` | token không hợp lệ | `{"status": 401, "code": "UNAUTHORIZED", "message": "not authenticated or invalid token", "timestamp": "2026-11-30T10:06:25.001410547Z"}` |

## Tra cứu sách

### GET `/api/v1/public/books`

Tìm kiếm/lọc sách (phân trang)

| HTTP | Mã lỗi | Tình huống | Request đã gọi | Xác thực | Phản hồi (rút gọn) |
|---|---|---|---|---|---|
| 200 | — | Tìm theo từ khóa, còn sách | `GET /api/v1/public/books?q=73a921&availability=available&sort=title%2Casc` | không gửi token | `{"content": [{"id": "62d0a4f9-75de-46d6-ad27-46ed7c54e102", "isbn13": "9780007579937", "title": "Kiến trúc SOA 73a921 (tái bản)", "subtitle": null, "d…` |
| 401 | UNAUTHORIZED | Gửi kèm Bearer token không hợp lệ | `GET /api/v1/public/books` | token không hợp lệ | `{"status": 401, "code": "UNAUTHORIZED", "message": "not authenticated or invalid token", "timestamp": "2026-11-30T10:06:25.003753979Z"}` |

### GET `/api/v1/public/books/categories`

Danh sách thể loại đang có sách

| HTTP | Mã lỗi | Tình huống | Request đã gọi | Xác thực | Phản hồi (rút gọn) |
|---|---|---|---|---|---|
| 200 | — | Danh sách thể loại | `GET /api/v1/public/books/categories` | không gửi token | `["Công nghệ 5122b3", "Công nghệ 73a921"]` |
| 401 | UNAUTHORIZED | Gửi kèm Bearer token không hợp lệ | `GET /api/v1/public/books/categories` | token không hợp lệ | `{"status": 401, "code": "UNAUTHORIZED", "message": "not authenticated or invalid token", "timestamp": "2026-11-30T10:06:25.004432088Z"}` |

### GET `/api/v1/public/books/{bookId}`

Chi tiết một cuốn sách

| HTTP | Mã lỗi | Tình huống | Request đã gọi | Xác thực | Phản hồi (rút gọn) |
|---|---|---|---|---|---|
| 200 | — | Sách tồn tại | `GET /api/v1/public/books/62d0a4f9-75de-46d6-ad27-46ed7c54e102` | không gửi token | `{"id": "62d0a4f9-75de-46d6-ad27-46ed7c54e102", "isbn13": "9780007579937", "title": "Kiến trúc SOA 73a921 (tái bản)", "subtitle": null, "description": …` |
| 400 | SpringError | bookId không phải UUID | `GET /api/v1/public/books/abc` | không gửi token | `{"timestamp": "2026-11-30T10:06:25.006Z", "status": 400, "error": "Bad Request", "path": "/api/v1/public/books/abc"}` |
| 401 | UNAUTHORIZED | Gửi kèm Bearer token không hợp lệ | `GET /api/v1/public/books/62d0a4f9-75de-46d6-ad27-46ed7c54e102` | token không hợp lệ | `{"status": 401, "code": "UNAUTHORIZED", "message": "not authenticated or invalid token", "timestamp": "2026-11-30T10:06:25.004988522Z"}` |
| 404 | BOOK_NOT_FOUND | Sách không tồn tại | `GET /api/v1/public/books/00000000-0000-0000-0000-000000000000` | không gửi token | `{"status": 404, "code": "BOOK_NOT_FOUND", "message": "Book not found: 00000000-0000-0000-0000-000000000000", "timestamp": "2026-11-30T10:06:23.5597326…` |

## Đánh giá sách (công khai)

### GET `/api/v1/public/books/{bookId}/reviews`

Đánh giá công khai của một cuốn sách

| HTTP | Mã lỗi | Tình huống | Request đã gọi | Xác thực | Phản hồi (rút gọn) |
|---|---|---|---|---|---|
| 200 | — | Sách có đánh giá | `GET /api/v1/public/books/62d0a4f9-75de-46d6-ad27-46ed7c54e102/reviews` | không gửi token | `{"content": [{"id": "53d27fac-c774-45bf-a68b-02297300c08b", "bookId": "62d0a4f9-75de-46d6-ad27-46ed7c54e102", "userId": "8a52dd6a-2fcf-4407-90b9-dbbe5…` |
| 400 | SpringError | bookId không phải UUID | `GET /api/v1/public/books/abc/reviews` | không gửi token | `{"timestamp": "2026-11-30T10:06:25.008Z", "status": 400, "error": "Bad Request", "path": "/api/v1/public/books/abc/reviews"}` |
| 401 | UNAUTHORIZED | Gửi kèm Bearer token không hợp lệ | `GET /api/v1/public/books/62d0a4f9-75de-46d6-ad27-46ed7c54e102/reviews` | token không hợp lệ | `{"status": 401, "code": "UNAUTHORIZED", "message": "not authenticated or invalid token", "timestamp": "2026-11-30T10:06:25.007206469Z"}` |
| 404 | BOOK_NOT_FOUND | Sách không tồn tại | `GET /api/v1/public/books/00000000-0000-0000-0000-000000000000/reviews` | không gửi token | `{"status": 404, "code": "BOOK_NOT_FOUND", "message": "Book not found: 00000000-0000-0000-0000-000000000000", "timestamp": "2026-11-30T10:06:24.7794348…` |

### GET `/api/v1/public/books/{bookId}/reviews/stats`

Thống kê điểm đánh giá của sách

| HTTP | Mã lỗi | Tình huống | Request đã gọi | Xác thực | Phản hồi (rút gọn) |
|---|---|---|---|---|---|
| 200 | — | Sách có đánh giá | `GET /api/v1/public/books/62d0a4f9-75de-46d6-ad27-46ed7c54e102/reviews/stats` | không gửi token | `{"averageRating": 4.0, "totalReviews": 1, "ratingDistribution": {"5": 0, "4": 1, "3": 0, "2": 0, "1": 0}}` |
| 400 | SpringError | bookId không phải UUID | `GET /api/v1/public/books/abc/reviews/stats` | không gửi token | `{"timestamp": "2026-11-30T10:06:25.011Z", "status": 400, "error": "Bad Request", "path": "/api/v1/public/books/abc/reviews/stats"}` |
| 401 | UNAUTHORIZED | Gửi kèm Bearer token không hợp lệ | `GET /api/v1/public/books/62d0a4f9-75de-46d6-ad27-46ed7c54e102/reviews/stats` | token không hợp lệ | `{"status": 401, "code": "UNAUTHORIZED", "message": "not authenticated or invalid token", "timestamp": "2026-11-30T10:06:25.009802059Z"}` |
| 404 | BOOK_NOT_FOUND | Sách không tồn tại | `GET /api/v1/public/books/00000000-0000-0000-0000-000000000000/reviews/stats` | không gửi token | `{"status": 404, "code": "BOOK_NOT_FOUND", "message": "Book not found: 00000000-0000-0000-0000-000000000000", "timestamp": "2026-11-30T10:06:24.7911433…` |

## Hồ sơ cá nhân

### GET `/api/v1/users/me`

Thông tin người dùng đang đăng nhập

| HTTP | Mã lỗi | Tình huống | Request đã gọi | Xác thực | Phản hồi (rút gọn) |
|---|---|---|---|---|---|
| 200 | — | Xem hồ sơ | `GET /api/v1/users/me` | token bạn đọc | `{"id": "8a52dd6a-2fcf-4407-90b9-dbbe5d3d1a5f", "fullName": "Người dùng reader", "email": "reader-73a921@example.com", "role": "USER"}` |
| 401 | UNAUTHORIZED | Không gửi token | `GET /api/v1/users/me` | không gửi token | `{"status": 401, "code": "UNAUTHORIZED", "message": "not authenticated or invalid token", "timestamp": "2026-11-30T10:06:25.011968362Z"}` |
| 403 | ACCOUNT_DISABLED | Tài khoản đã bị khóa | `GET /api/v1/users/me` | token tài khoản bị khóa | `{"status": 403, "code": "ACCOUNT_DISABLED", "message": "account is disabled", "timestamp": "2026-11-30T10:06:25.014506011Z"}` |

### PATCH `/api/v1/users/me`

Cập nhật họ tên của tôi

| HTTP | Mã lỗi | Tình huống | Request đã gọi | Xác thực | Phản hồi (rút gọn) |
|---|---|---|---|---|---|
| 200 | — | Đổi họ tên | `PATCH /api/v1/users/me` | token bạn đọc | `{"id": "8a52dd6a-2fcf-4407-90b9-dbbe5d3d1a5f", "fullName": "Nguyễn Văn Đọc", "email": "reader-73a921@example.com", "role": "USER"}` |
| 400 | VALIDATION_FAILED | Thiếu trường bắt buộc | `PATCH /api/v1/users/me` | token bạn đọc | `{"status": 400, "code": "VALIDATION_FAILED", "message": "invalid request data", "timestamp": "2026-11-30T10:06:25.020347349Z", "fieldErrors": {"fullNa…` |
| 401 | UNAUTHORIZED | Không gửi token | `PATCH /api/v1/users/me` | không gửi token | `{"status": 401, "code": "UNAUTHORIZED", "message": "not authenticated or invalid token", "timestamp": "2026-11-30T10:06:25.016099233Z"}` |
| 403 | ACCOUNT_DISABLED | Tài khoản đã bị khóa | `PATCH /api/v1/users/me` | token tài khoản bị khóa | `{"status": 403, "code": "ACCOUNT_DISABLED", "message": "account is disabled", "timestamp": "2026-11-30T10:06:25.018219838Z"}` |

### POST `/api/v1/users/me/password`

Đổi mật khẩu (thu hồi các phiên khác)

| HTTP | Mã lỗi | Tình huống | Request đã gọi | Xác thực | Phản hồi (rút gọn) |
|---|---|---|---|---|---|
| 200 | — | Đổi mật khẩu đúng | `POST /api/v1/users/me/password` | token bạn đọc khác | `{"message": "Password changed. Other sessions have been signed out."}` |
| 400 | PASSWORD_MISMATCH | Mật khẩu hiện tại sai | `POST /api/v1/users/me/password` | token bạn đọc | `{"status": 400, "code": "PASSWORD_MISMATCH", "message": "current password is incorrect", "timestamp": "2026-11-30T10:06:23.175234573Z"}` |
| 400 | VALIDATION_FAILED | Thiếu trường bắt buộc | `POST /api/v1/users/me/password` | token bạn đọc | `{"status": 400, "code": "VALIDATION_FAILED", "message": "invalid request data", "timestamp": "2026-11-30T10:06:25.025822708Z", "fieldErrors": {"newPas…` |
| 401 | UNAUTHORIZED | Không gửi token | `POST /api/v1/users/me/password` | không gửi token | `{"status": 401, "code": "UNAUTHORIZED", "message": "not authenticated or invalid token", "timestamp": "2026-11-30T10:06:25.021202107Z"}` |
| 403 | ACCOUNT_DISABLED | Tài khoản đã bị khóa | `POST /api/v1/users/me/password` | token tài khoản bị khóa | `{"status": 403, "code": "ACCOUNT_DISABLED", "message": "account is disabled", "timestamp": "2026-11-30T10:06:25.023337997Z"}` |
| 409 | GOOGLE_ACCOUNT_ONLY | Tài khoản chỉ đăng nhập bằng Google | `POST /api/v1/users/me/password` | token tài khoản Google | `{"status": 409, "code": "GOOGLE_ACCOUNT_ONLY", "message": "this account signs in with Google", "timestamp": "2026-11-30T10:06:23.096618565Z"}` |

## Mượn trả (bạn đọc)

### GET `/api/v1/users/me/loans`

Lịch sử mượn của tôi (lọc theo trạng thái)

| HTTP | Mã lỗi | Tình huống | Request đã gọi | Xác thực | Phản hồi (rút gọn) |
|---|---|---|---|---|---|
| 200 | — | Lọc lượt đang mượn | `GET /api/v1/users/me/loans?status=ACTIVE` | token bạn đọc | `{"content": [{"id": "1b7160a4-1a30-456a-be5c-a9217cfc32bf", "bookId": "62d0a4f9-75de-46d6-ad27-46ed7c54e102", "bookTitle": "Kiến trúc SOA 73a921 (tái …` |
| 400 | SpringError | status không hợp lệ | `GET /api/v1/users/me/loans?status=abc` | token bạn đọc | `{"timestamp": "2026-11-30T10:06:25.031Z", "status": 400, "error": "Bad Request", "path": "/api/v1/users/me/loans"}` |
| 401 | UNAUTHORIZED | Không gửi token | `GET /api/v1/users/me/loans` | không gửi token | `{"status": 401, "code": "UNAUTHORIZED", "message": "not authenticated or invalid token", "timestamp": "2026-11-30T10:06:25.026958753Z"}` |
| 403 | ACCOUNT_DISABLED | Tài khoản đã bị khóa | `GET /api/v1/users/me/loans` | token tài khoản bị khóa | `{"status": 403, "code": "ACCOUNT_DISABLED", "message": "account is disabled", "timestamp": "2026-11-30T10:06:25.029548146Z"}` |

### POST `/api/v1/users/me/loans`

Mượn một cuốn sách

| HTTP | Mã lỗi | Tình huống | Request đã gọi | Xác thực | Phản hồi (rút gọn) |
|---|---|---|---|---|---|
| 201 | — | Sách còn bản | `POST /api/v1/users/me/loans` | token bạn đọc | `{"id": "1b7160a4-1a30-456a-be5c-a9217cfc32bf", "bookId": "62d0a4f9-75de-46d6-ad27-46ed7c54e102", "bookTitle": "Kiến trúc SOA 73a921 (tái bản)", "userI…` |
| 400 | VALIDATION_FAILED | Thiếu trường bắt buộc | `POST /api/v1/users/me/loans` | token bạn đọc | `{"status": 400, "code": "VALIDATION_FAILED", "message": "invalid request data", "timestamp": "2026-11-30T10:06:25.036923773Z", "fieldErrors": {"bookId…` |
| 401 | UNAUTHORIZED | Không gửi token | `POST /api/v1/users/me/loans` | không gửi token | `{"status": 401, "code": "UNAUTHORIZED", "message": "not authenticated or invalid token", "timestamp": "2026-11-30T10:06:25.032708385Z"}` |
| 403 | ACCOUNT_DISABLED | Tài khoản đã bị khóa | `POST /api/v1/users/me/loans` | token tài khoản bị khóa | `{"status": 403, "code": "ACCOUNT_DISABLED", "message": "account is disabled", "timestamp": "2026-11-30T10:06:25.034870290Z"}` |
| 404 | BOOK_NOT_FOUND | Sách không tồn tại | `POST /api/v1/users/me/loans` | token bạn đọc | `{"status": 404, "code": "BOOK_NOT_FOUND", "message": "Book not found: 00000000-0000-0000-0000-000000000000", "timestamp": "2026-11-30T10:06:23.6225889…` |
| 409 | LOAN_ALREADY_OPEN | Đang mượn cuốn này | `POST /api/v1/users/me/loans` | token bạn đọc | `{"status": 409, "code": "LOAN_ALREADY_OPEN", "message": "user already has an open loan for this book", "timestamp": "2026-11-30T10:06:23.618973473Z"}` |
| 422 | BOOK_RETIRED | Sách đã ngừng lưu hành | `POST /api/v1/users/me/loans` | token bạn đọc | `{"status": 422, "code": "BOOK_RETIRED", "message": "retired books cannot be borrowed", "timestamp": "2026-11-30T10:06:23.505686851Z"}` |
| 422 | NO_COPIES_AVAILABLE | Sách đã hết bản | `POST /api/v1/users/me/loans` | token bạn đọc | `{"status": 422, "code": "NO_COPIES_AVAILABLE", "message": "no available copies", "timestamp": "2026-11-30T10:06:23.528523504Z"}` |

### POST `/api/v1/users/me/loans/{loanId}/return`

Gửi yêu cầu trả sách

| HTTP | Mã lỗi | Tình huống | Request đã gọi | Xác thực | Phản hồi (rút gọn) |
|---|---|---|---|---|---|
| 200 | — | Gửi yêu cầu trả | `POST /api/v1/users/me/loans/1b7160a4-1a30-456a-be5c-a9217cfc32bf/return` | token bạn đọc | `{"id": "1b7160a4-1a30-456a-be5c-a9217cfc32bf", "bookId": "62d0a4f9-75de-46d6-ad27-46ed7c54e102", "bookTitle": "Kiến trúc SOA 73a921 (tái bản)", "userI…` |
| 400 | SpringError | loanId không phải UUID | `POST /api/v1/users/me/loans/abc/return` | token bạn đọc | `{"timestamp": "2026-11-30T10:06:25.041Z", "status": 400, "error": "Bad Request", "path": "/api/v1/users/me/loans/abc/return"}` |
| 401 | UNAUTHORIZED | Không gửi token | `POST /api/v1/users/me/loans/1b7160a4-1a30-456a-be5c-a9217cfc32bf/return` | không gửi token | `{"status": 401, "code": "UNAUTHORIZED", "message": "not authenticated or invalid token", "timestamp": "2026-11-30T10:06:25.037741643Z"}` |
| 403 | ACCOUNT_DISABLED | Tài khoản đã bị khóa | `POST /api/v1/users/me/loans/1b7160a4-1a30-456a-be5c-a9217cfc32bf/return` | token tài khoản bị khóa | `{"status": 403, "code": "ACCOUNT_DISABLED", "message": "account is disabled", "timestamp": "2026-11-30T10:06:25.039223363Z"}` |
| 404 | LOAN_NOT_FOUND | Lượt mượn của người khác | `POST /api/v1/users/me/loans/1b7160a4-1a30-456a-be5c-a9217cfc32bf/return` | token bạn đọc khác | `{"status": 404, "code": "LOAN_NOT_FOUND", "message": "Loan not found: 1b7160a4-1a30-456a-be5c-a9217cfc32bf", "timestamp": "2026-11-30T10:06:24.5107540…` |
| 409 | LOAN_ALREADY_CLOSED | Lượt mượn đã đóng | `POST /api/v1/users/me/loans/1b7160a4-1a30-456a-be5c-a9217cfc32bf/return` | token bạn đọc | `{"status": 409, "code": "LOAN_ALREADY_CLOSED", "message": "loan is already closed", "timestamp": "2026-11-30T10:06:24.554572985Z"}` |

### POST `/api/v1/users/me/loans/{loanId}/renew`

Gia hạn lượt mượn (tối đa 1 lần)

| HTTP | Mã lỗi | Tình huống | Request đã gọi | Xác thực | Phản hồi (rút gọn) |
|---|---|---|---|---|---|
| 200 | — | Gia hạn lần đầu | `POST /api/v1/users/me/loans/1b7160a4-1a30-456a-be5c-a9217cfc32bf/renew` | token bạn đọc | `{"id": "1b7160a4-1a30-456a-be5c-a9217cfc32bf", "bookId": "62d0a4f9-75de-46d6-ad27-46ed7c54e102", "bookTitle": "Kiến trúc SOA 73a921 (tái bản)", "userI…` |
| 400 | SpringError | loanId không phải UUID | `POST /api/v1/users/me/loans/abc/renew` | token bạn đọc | `{"timestamp": "2026-11-30T10:06:25.047Z", "status": 400, "error": "Bad Request", "path": "/api/v1/users/me/loans/abc/renew"}` |
| 401 | UNAUTHORIZED | Không gửi token | `POST /api/v1/users/me/loans/1b7160a4-1a30-456a-be5c-a9217cfc32bf/renew` | không gửi token | `{"status": 401, "code": "UNAUTHORIZED", "message": "not authenticated or invalid token", "timestamp": "2026-11-30T10:06:25.043201086Z"}` |
| 403 | ACCOUNT_DISABLED | Tài khoản đã bị khóa | `POST /api/v1/users/me/loans/1b7160a4-1a30-456a-be5c-a9217cfc32bf/renew` | token tài khoản bị khóa | `{"status": 403, "code": "ACCOUNT_DISABLED", "message": "account is disabled", "timestamp": "2026-11-30T10:06:25.045114458Z"}` |
| 404 | LOAN_NOT_FOUND | Lượt mượn không tồn tại | `POST /api/v1/users/me/loans/00000000-0000-0000-0000-000000000000/renew` | token bạn đọc | `{"status": 404, "code": "LOAN_NOT_FOUND", "message": "Loan not found: 00000000-0000-0000-0000-000000000000", "timestamp": "2026-11-30T10:06:24.5647558…` |
| 409 | LOAN_NOT_RENEWABLE | Lượt mượn đã đóng | `POST /api/v1/users/me/loans/1b7160a4-1a30-456a-be5c-a9217cfc32bf/renew` | token bạn đọc | `{"status": 409, "code": "LOAN_NOT_RENEWABLE", "message": "only active loans can be renewed", "timestamp": "2026-11-30T10:06:24.558858631Z"}` |
| 409 | RENEWAL_LIMIT_REACHED | Đã hết lượt gia hạn | `POST /api/v1/users/me/loans/1b7160a4-1a30-456a-be5c-a9217cfc32bf/renew` | token bạn đọc | `{"status": 409, "code": "RENEWAL_LIMIT_REACHED", "message": "loan renewal limit reached", "timestamp": "2026-11-30T10:06:23.636790444Z"}` |

## Quyền đọc & cấp link canary

### GET `/api/v1/users/me/books/{bookId}/reading-access`

Kiểm tra quyền đọc/preview của sách

| HTTP | Mã lỗi | Tình huống | Request đã gọi | Xác thực | Phản hồi (rút gọn) |
|---|---|---|---|---|---|
| 200 | — | Đang mượn sách | `GET /api/v1/users/me/books/62d0a4f9-75de-46d6-ad27-46ed7c54e102/reading-access` | token bạn đọc | `{"canRead": true, "canPreview": true, "loanId": "1b7160a4-1a30-456a-be5c-a9217cfc32bf", "dueAt": "2026-12-28T10:06:23.612364Z", "hasFullFile": true, "…` |
| 400 | SpringError | bookId không phải UUID | `GET /api/v1/users/me/books/abc/reading-access` | token bạn đọc | `{"timestamp": "2026-11-30T10:06:25.053Z", "status": 400, "error": "Bad Request", "path": "/api/v1/users/me/books/abc/reading-access"}` |
| 401 | UNAUTHORIZED | Không gửi token | `GET /api/v1/users/me/books/62d0a4f9-75de-46d6-ad27-46ed7c54e102/reading-access` | không gửi token | `{"status": 401, "code": "UNAUTHORIZED", "message": "not authenticated or invalid token", "timestamp": "2026-11-30T10:06:25.049041739Z"}` |
| 403 | ACCOUNT_DISABLED | Tài khoản đã bị khóa | `GET /api/v1/users/me/books/62d0a4f9-75de-46d6-ad27-46ed7c54e102/reading-access` | token tài khoản bị khóa | `{"status": 403, "code": "ACCOUNT_DISABLED", "message": "account is disabled", "timestamp": "2026-11-30T10:06:25.050942120Z"}` |
| 404 | BOOK_NOT_FOUND | Sách không tồn tại | `GET /api/v1/users/me/books/00000000-0000-0000-0000-000000000000/reading-access` | token bạn đọc | `{"status": 404, "code": "BOOK_NOT_FOUND", "message": "Book not found: 00000000-0000-0000-0000-000000000000", "timestamp": "2026-11-30T10:06:23.6438836…` |

### POST `/api/v1/users/me/books/{bookId}/access`

Cấp link đọc PDF có canary token

| HTTP | Mã lỗi | Tình huống | Request đã gọi | Xác thực | Phản hồi (rút gọn) |
|---|---|---|---|---|---|
| 200 | — | Đủ quyền đọc | `POST /api/v1/users/me/books/62d0a4f9-75de-46d6-ad27-46ed7c54e102/access` | token bạn đọc | `{"url": "/api/v1/reader/files/<canary-token>", "expiresAt": "2026-11-30T10:36:23.652131881Z", "tokenSuffix": "XZmFGQ", "watermarkText": "reader-73a921…` |
| 400 | SpringError | bookId không phải UUID | `POST /api/v1/users/me/books/abc/access` | token bạn đọc | `{"timestamp": "2026-11-30T10:06:25.057Z", "status": 400, "error": "Bad Request", "path": "/api/v1/users/me/books/abc/access"}` |
| 400 | VALIDATION_FAILED | Thiếu trường bắt buộc | `POST /api/v1/users/me/books/62d0a4f9-75de-46d6-ad27-46ed7c54e102/access` | token bạn đọc | `{"status": 400, "code": "VALIDATION_FAILED", "message": "invalid request data", "timestamp": "2026-11-30T10:06:25.060166368Z", "fieldErrors": {"purpos…` |
| 401 | UNAUTHORIZED | Không gửi token | `POST /api/v1/users/me/books/62d0a4f9-75de-46d6-ad27-46ed7c54e102/access` | không gửi token | `{"status": 401, "code": "UNAUTHORIZED", "message": "not authenticated or invalid token", "timestamp": "2026-11-30T10:06:25.054109744Z"}` |
| 403 | ACCOUNT_DISABLED | Tài khoản đã bị khóa | `POST /api/v1/users/me/books/62d0a4f9-75de-46d6-ad27-46ed7c54e102/access` | token tài khoản bị khóa | `{"status": 403, "code": "ACCOUNT_DISABLED", "message": "account is disabled", "timestamp": "2026-11-30T10:06:25.055803044Z"}` |
| 403 | LOAN_REQUIRED | Chưa mượn sách | `POST /api/v1/users/me/books/62d0a4f9-75de-46d6-ad27-46ed7c54e102/access` | token bạn đọc | `{"status": 403, "code": "LOAN_REQUIRED", "message": "an active loan is required to read this book", "timestamp": "2026-11-30T10:06:23.608009479Z"}` |
| 404 | BOOK_NOT_FOUND | Sách không tồn tại | `POST /api/v1/users/me/books/00000000-0000-0000-0000-000000000000/access` | token bạn đọc | `{"status": 404, "code": "BOOK_NOT_FOUND", "message": "Book not found: 00000000-0000-0000-0000-000000000000", "timestamp": "2026-11-30T10:06:23.6475921…` |
| 409 | BOOK_FILE_NOT_AVAILABLE | Sách chưa có tệp PREVIEW | `POST /api/v1/users/me/books/62d0a4f9-75de-46d6-ad27-46ed7c54e102/access` | token bạn đọc | `{"status": 409, "code": "BOOK_FILE_NOT_AVAILABLE", "message": "this book has no PDF for the requested purpose", "timestamp": "2026-11-30T10:06:23.5636…` |
| 429 | RATE_LIMITED | Quá 10 lần/phút | `POST /api/v1/users/me/books/62d0a4f9-75de-46d6-ad27-46ed7c54e102/access` | token bạn đọc khác | `{"status": 429, "code": "RATE_LIMITED", "message": "too many requests; try again later", "timestamp": "2026-11-30T10:06:24.503726893Z"}` |

## Đọc PDF bằng canary token

### GET `/api/v1/reader/files/{token}`

Stream PDF theo canary token

| HTTP | Mã lỗi | Tình huống | Request đã gọi | Xác thực | Phản hồi (rút gọn) |
|---|---|---|---|---|---|
| 200 | — | Token còn hạn, tải toàn bộ | `GET /api/v1/reader/files/<canary-token>` | không gửi token | `{"binary": true, "headers": {"Content-Type": "application/pdf", "Content-Length": "310", "Content-Disposition": "inline; filename*=UTF-8''giao-trinh.p…` |
| 200 | — | Token còn hạn, tải toàn bộ | `GET /api/v1/reader/files/<canary-token>` | không gửi token | `{"binary": true, "headers": {"Content-Type": "application/pdf", "Content-Length": "310", "Content-Disposition": "inline; filename*=UTF-8''giao-trinh.p…` |
| 206 | — | Tải 10 byte đầu | `GET /api/v1/reader/files/<canary-token> (Range: bytes=0-9)` | không gửi token | `{"binary": true, "headers": {"Content-Type": "application/pdf", "Content-Range": "bytes 0-9/310", "Content-Length": "10", "Content-Disposition": "inli…` |
| 206 | — | Tải 10 byte đầu | `GET /api/v1/reader/files/<canary-token> (Range: bytes=0-9)` | không gửi token | `{"binary": true, "headers": {"Content-Type": "application/pdf", "Content-Range": "bytes 0-9/310", "Content-Length": "10", "Content-Disposition": "inli…` |
| 401 | UNAUTHORIZED | Gửi kèm Bearer token không hợp lệ | `GET /api/v1/reader/files/<canary-token>` | token không hợp lệ | `{"status": 401, "code": "UNAUTHORIZED", "message": "not authenticated or invalid token", "timestamp": "2026-11-30T10:06:25.061067698Z"}` |
| 403 | CANARY_ACCESS_FORBIDDEN | Sách đã ngừng lưu hành | `GET /api/v1/reader/files/<canary-token>` | không gửi token | `{"status": 403, "code": "CANARY_ACCESS_FORBIDDEN", "message": "you are no longer allowed to read this book", "timestamp": "2026-11-30T10:06:23.8413397…` |
| 404 | CANARY_TOKEN_NOT_FOUND | Token không tồn tại | `GET /api/v1/reader/files/<canary-token>` | không gửi token | `{"status": 404, "code": "CANARY_TOKEN_NOT_FOUND", "message": "reading link not found", "timestamp": "2026-11-30T10:06:23.667546710Z"}` |
| 410 | CANARY_FILE_UNAVAILABLE | Tệp PDF không còn trên đĩa | `GET /api/v1/reader/files/<canary-token>` | không gửi token | `{"status": 410, "code": "CANARY_FILE_UNAVAILABLE", "message": "the stored PDF is no longer available", "timestamp": "2026-11-30T10:06:23.862571937Z"}` |
| 410 | CANARY_TOKEN_EXPIRED | Token đã hết hạn | `GET /api/v1/reader/files/<canary-token>` | không gửi token | `{"status": 410, "code": "CANARY_TOKEN_EXPIRED", "message": "reading link has expired", "timestamp": "2026-11-30T10:06:23.825260376Z"}` |
| 410 | CANARY_TOKEN_REVOKED | Token đã bị thu hồi | `GET /api/v1/reader/files/<canary-token>` | không gửi token | `{"status": 410, "code": "CANARY_TOKEN_REVOKED", "message": "reading link has been revoked", "timestamp": "2026-11-30T10:06:23.737545372Z"}` |
| 429 | RATE_LIMITED | Quá 120 request/phút | `GET /api/v1/reader/files/<canary-token>` | không gửi token | `{"status": 429, "code": "RATE_LIMITED", "message": "too many requests; try again later", "timestamp": "2026-11-30T10:06:24.438965806Z"}` |

### POST `/api/v1/reader/files/{token}/events`

Ghi sự kiện đọc (mở/đóng/tải lại/đáng ngờ)

| HTTP | Mã lỗi | Tình huống | Request đã gọi | Xác thực | Phản hồi (rút gọn) |
|---|---|---|---|---|---|
| 204 | — | Sự kiện mở sách | `POST /api/v1/reader/files/<canary-token>/events` | không gửi token | `(không có body)` |
| 204 | — | Sự kiện mở sách | `POST /api/v1/reader/files/<canary-token>/events` | không gửi token | `(không có body)` |
| 400 | SpringError | Thiếu tham số event | `POST /api/v1/reader/files/<canary-token>/events` | không gửi token | `{"timestamp": "2026-11-30T10:06:23.674Z", "status": 400, "error": "Bad Request", "path": "/api/v1/reader/files/<canary-token>/events"}` |
| 400 | VALIDATION_FAILED | Loại sự kiện không hợp lệ | `POST /api/v1/reader/files/<canary-token>/events` | không gửi token | `{"status": 400, "code": "VALIDATION_FAILED", "message": "invalid request data", "timestamp": "2026-11-30T10:06:23.672978142Z"}` |
| 401 | UNAUTHORIZED | Gửi kèm Bearer token không hợp lệ | `POST /api/v1/reader/files/<canary-token>/events` | token không hợp lệ | `{"status": 401, "code": "UNAUTHORIZED", "message": "not authenticated or invalid token", "timestamp": "2026-11-30T10:06:25.061859875Z"}` |

## Đánh giá sách (bạn đọc)

### POST `/api/v1/books/{bookId}/reviews`

Viết đánh giá sách đã mượn và đã trả

| HTTP | Mã lỗi | Tình huống | Request đã gọi | Xác thực | Phản hồi (rút gọn) |
|---|---|---|---|---|---|
| 201 | — | Đủ điều kiện | `POST /api/v1/books/62d0a4f9-75de-46d6-ad27-46ed7c54e102/reviews` | token bạn đọc | `{"id": "53d27fac-c774-45bf-a68b-02297300c08b", "bookId": "62d0a4f9-75de-46d6-ad27-46ed7c54e102", "userId": "8a52dd6a-2fcf-4407-90b9-dbbe5d3d1a5f", "us…` |
| 400 | SpringError | bookId không phải UUID | `POST /api/v1/books/abc/reviews` | token bạn đọc | `{"timestamp": "2026-11-30T10:06:25.068Z", "status": 400, "error": "Bad Request", "path": "/api/v1/books/abc/reviews"}` |
| 400 | VALIDATION_FAILED | Thiếu trường bắt buộc | `POST /api/v1/books/62d0a4f9-75de-46d6-ad27-46ed7c54e102/reviews` | token bạn đọc | `{"status": 400, "code": "VALIDATION_FAILED", "message": "invalid request data", "timestamp": "2026-11-30T10:06:25.070764645Z", "fieldErrors": {"rating…` |
| 401 | UNAUTHORIZED | Không gửi token | `POST /api/v1/books/62d0a4f9-75de-46d6-ad27-46ed7c54e102/reviews` | không gửi token | `{"status": 401, "code": "UNAUTHORIZED", "message": "not authenticated or invalid token", "timestamp": "2026-11-30T10:06:25.063042853Z"}` |
| 403 | ACCOUNT_DISABLED | Tài khoản đã bị khóa | `POST /api/v1/books/62d0a4f9-75de-46d6-ad27-46ed7c54e102/reviews` | token tài khoản bị khóa | `{"status": 403, "code": "ACCOUNT_DISABLED", "message": "account is disabled", "timestamp": "2026-11-30T10:06:25.065367795Z"}` |
| 403 | REVIEW_NOT_ELIGIBLE | Chưa từng trả cuốn sách | `POST /api/v1/books/8a29a127-1911-4e1d-9a36-833a20bb417b/reviews` | token bạn đọc | `{"status": 403, "code": "REVIEW_NOT_ELIGIBLE", "message": "You must borrow and return this book before reviewing", "timestamp": "2026-11-30T10:06:24.7…` |
| 404 | BOOK_NOT_FOUND | Sách không tồn tại | `POST /api/v1/books/00000000-0000-0000-0000-000000000000/reviews` | token bạn đọc | `{"status": 404, "code": "BOOK_NOT_FOUND", "message": "Book not found: 00000000-0000-0000-0000-000000000000", "timestamp": "2026-11-30T10:06:24.7212955…` |
| 409 | REVIEW_ALREADY_EXISTS | Đã đánh giá cuốn này | `POST /api/v1/books/62d0a4f9-75de-46d6-ad27-46ed7c54e102/reviews` | token bạn đọc | `{"status": 409, "code": "REVIEW_ALREADY_EXISTS", "message": "You have already reviewed this book", "timestamp": "2026-11-30T10:06:24.730466002Z"}` |
| 422 | COMMENT_LENGTH_INVALID | Bình luận ngắn hơn 10 ký tự | `POST /api/v1/books/62d0a4f9-75de-46d6-ad27-46ed7c54e102/reviews` | token bạn đọc | `{"status": 422, "code": "COMMENT_LENGTH_INVALID", "message": "Comment must be between 10 and 1000 characters", "timestamp": "2026-11-30T10:06:24.71293…` |

### GET `/api/v1/books/{bookId}/reviews/eligibility`

Kiểm tra điều kiện viết đánh giá

| HTTP | Mã lỗi | Tình huống | Request đã gọi | Xác thực | Phản hồi (rút gọn) |
|---|---|---|---|---|---|
| 200 | — | Đã mượn và đã trả | `GET /api/v1/books/62d0a4f9-75de-46d6-ad27-46ed7c54e102/reviews/eligibility` | token bạn đọc | `{"eligible": true, "alreadyReviewed": false, "reason": null}` |
| 400 | SpringError | bookId không phải UUID | `GET /api/v1/books/abc/reviews/eligibility` | token bạn đọc | `{"timestamp": "2026-11-30T10:06:25.075Z", "status": 400, "error": "Bad Request", "path": "/api/v1/books/abc/reviews/eligibility"}` |
| 401 | UNAUTHORIZED | Không gửi token | `GET /api/v1/books/62d0a4f9-75de-46d6-ad27-46ed7c54e102/reviews/eligibility` | không gửi token | `{"status": 401, "code": "UNAUTHORIZED", "message": "not authenticated or invalid token", "timestamp": "2026-11-30T10:06:25.071670379Z"}` |
| 403 | ACCOUNT_DISABLED | Tài khoản đã bị khóa | `GET /api/v1/books/62d0a4f9-75de-46d6-ad27-46ed7c54e102/reviews/eligibility` | token tài khoản bị khóa | `{"status": 403, "code": "ACCOUNT_DISABLED", "message": "account is disabled", "timestamp": "2026-11-30T10:06:25.073216104Z"}` |
| 404 | BOOK_NOT_FOUND | Sách không tồn tại | `GET /api/v1/books/00000000-0000-0000-0000-000000000000/reviews/eligibility` | token bạn đọc | `{"status": 404, "code": "BOOK_NOT_FOUND", "message": "Book not found: 00000000-0000-0000-0000-000000000000", "timestamp": "2026-11-30T10:06:24.7025756…` |

### GET `/api/v1/books/{bookId}/reviews/me`

Đánh giá của tôi cho một cuốn sách

| HTTP | Mã lỗi | Tình huống | Request đã gọi | Xác thực | Phản hồi (rút gọn) |
|---|---|---|---|---|---|
| 200 | — | Đã có đánh giá | `GET /api/v1/books/62d0a4f9-75de-46d6-ad27-46ed7c54e102/reviews/me` | token bạn đọc | `{"id": "53d27fac-c774-45bf-a68b-02297300c08b", "bookId": "62d0a4f9-75de-46d6-ad27-46ed7c54e102", "userId": "8a52dd6a-2fcf-4407-90b9-dbbe5d3d1a5f", "us…` |
| 400 | SpringError | bookId không phải UUID | `GET /api/v1/books/abc/reviews/me` | token bạn đọc | `{"timestamp": "2026-11-30T10:06:25.080Z", "status": 400, "error": "Bad Request", "path": "/api/v1/books/abc/reviews/me"}` |
| 401 | UNAUTHORIZED | Không gửi token | `GET /api/v1/books/62d0a4f9-75de-46d6-ad27-46ed7c54e102/reviews/me` | không gửi token | `{"status": 401, "code": "UNAUTHORIZED", "message": "not authenticated or invalid token", "timestamp": "2026-11-30T10:06:25.076131398Z"}` |
| 403 | ACCOUNT_DISABLED | Tài khoản đã bị khóa | `GET /api/v1/books/62d0a4f9-75de-46d6-ad27-46ed7c54e102/reviews/me` | token tài khoản bị khóa | `{"status": 403, "code": "ACCOUNT_DISABLED", "message": "account is disabled", "timestamp": "2026-11-30T10:06:25.077871617Z"}` |
| 404 | — | Chưa viết đánh giá | `GET /api/v1/books/62d0a4f9-75de-46d6-ad27-46ed7c54e102/reviews/me` | token bạn đọc | `(không có body)` |
| 404 | — | Chưa viết đánh giá | `GET /api/v1/books/62d0a4f9-75de-46d6-ad27-46ed7c54e102/reviews/me` | token bạn đọc | `(không có body)` |

### GET `/api/v1/users/me/reviews`

Danh sách đánh giá của tôi

| HTTP | Mã lỗi | Tình huống | Request đã gọi | Xác thực | Phản hồi (rút gọn) |
|---|---|---|---|---|---|
| 200 | — | Có đánh giá | `GET /api/v1/users/me/reviews` | token bạn đọc | `{"content": [{"id": "53d27fac-c774-45bf-a68b-02297300c08b", "bookId": "62d0a4f9-75de-46d6-ad27-46ed7c54e102", "userId": "8a52dd6a-2fcf-4407-90b9-dbbe5…` |
| 401 | UNAUTHORIZED | Không gửi token | `GET /api/v1/users/me/reviews` | không gửi token | `{"status": 401, "code": "UNAUTHORIZED", "message": "not authenticated or invalid token", "timestamp": "2026-11-30T10:06:25.082443679Z"}` |
| 403 | ACCOUNT_DISABLED | Tài khoản đã bị khóa | `GET /api/v1/users/me/reviews` | token tài khoản bị khóa | `{"status": 403, "code": "ACCOUNT_DISABLED", "message": "account is disabled", "timestamp": "2026-11-30T10:06:25.084385706Z"}` |

### PUT `/api/v1/reviews/{reviewId}`

Sửa đánh giá của tôi

| HTTP | Mã lỗi | Tình huống | Request đã gọi | Xác thực | Phản hồi (rút gọn) |
|---|---|---|---|---|---|
| 200 | — | Chủ đánh giá sửa | `PUT /api/v1/reviews/53d27fac-c774-45bf-a68b-02297300c08b` | token bạn đọc | `{"id": "53d27fac-c774-45bf-a68b-02297300c08b", "bookId": "62d0a4f9-75de-46d6-ad27-46ed7c54e102", "userId": "8a52dd6a-2fcf-4407-90b9-dbbe5d3d1a5f", "us…` |
| 400 | SpringError | reviewId không phải UUID | `PUT /api/v1/reviews/abc` | token bạn đọc | `{"timestamp": "2026-11-30T10:06:25.089Z", "status": 400, "error": "Bad Request", "path": "/api/v1/reviews/abc"}` |
| 400 | VALIDATION_FAILED | Thiếu trường bắt buộc | `PUT /api/v1/reviews/00000000-0000-0000-0000-000000000000` | token bạn đọc | `{"status": 400, "code": "VALIDATION_FAILED", "message": "invalid request data", "timestamp": "2026-11-30T10:06:25.092201225Z", "fieldErrors": {"rating…` |
| 401 | UNAUTHORIZED | Không gửi token | `PUT /api/v1/reviews/00000000-0000-0000-0000-000000000000` | không gửi token | `{"status": 401, "code": "UNAUTHORIZED", "message": "not authenticated or invalid token", "timestamp": "2026-11-30T10:06:25.085259025Z"}` |
| 403 | ACCOUNT_DISABLED | Tài khoản đã bị khóa | `PUT /api/v1/reviews/00000000-0000-0000-0000-000000000000` | token tài khoản bị khóa | `{"status": 403, "code": "ACCOUNT_DISABLED", "message": "account is disabled", "timestamp": "2026-11-30T10:06:25.087132080Z"}` |
| 403 | REVIEW_FORBIDDEN | Sửa đánh giá của người khác | `PUT /api/v1/reviews/53d27fac-c774-45bf-a68b-02297300c08b` | token bạn đọc khác | `{"status": 403, "code": "REVIEW_FORBIDDEN", "message": "You are not allowed to modify this review", "timestamp": "2026-11-30T10:06:24.749865877Z"}` |
| 404 | REVIEW_NOT_FOUND | Đánh giá không tồn tại | `PUT /api/v1/reviews/00000000-0000-0000-0000-000000000000` | token bạn đọc | `{"status": 404, "code": "REVIEW_NOT_FOUND", "message": "Review not found: 00000000-0000-0000-0000-000000000000", "timestamp": "2026-11-30T10:06:24.756…` |
| 422 | COMMENT_LENGTH_INVALID | Bình luận ngắn hơn 10 ký tự | `PUT /api/v1/reviews/53d27fac-c774-45bf-a68b-02297300c08b` | token bạn đọc | `{"status": 422, "code": "COMMENT_LENGTH_INVALID", "message": "Comment must be between 10 and 1000 characters", "timestamp": "2026-11-30T10:06:24.74661…` |
| 422 | REVIEW_INACTIVE | Đánh giá đang bị ẩn | `PUT /api/v1/reviews/53d27fac-c774-45bf-a68b-02297300c08b` | token bạn đọc | `{"status": 422, "code": "REVIEW_INACTIVE", "message": "cannot update an inactive or hidden review", "timestamp": "2026-11-30T10:06:24.814705601Z"}` |

### DELETE `/api/v1/reviews/{reviewId}`

Xóa đánh giá của tôi

| HTTP | Mã lỗi | Tình huống | Request đã gọi | Xác thực | Phản hồi (rút gọn) |
|---|---|---|---|---|---|
| 204 | — | Chủ đánh giá xóa | `DELETE /api/v1/reviews/53d27fac-c774-45bf-a68b-02297300c08b` | token bạn đọc | `(không có body)` |
| 204 | — | Chủ đánh giá xóa | `DELETE /api/v1/reviews/53d27fac-c774-45bf-a68b-02297300c08b` | token bạn đọc | `(không có body)` |
| 400 | SpringError | reviewId không phải UUID | `DELETE /api/v1/reviews/abc` | token bạn đọc | `{"timestamp": "2026-11-30T10:06:25.097Z", "status": 400, "error": "Bad Request", "path": "/api/v1/reviews/abc"}` |
| 401 | UNAUTHORIZED | Không gửi token | `DELETE /api/v1/reviews/00000000-0000-0000-0000-000000000000` | không gửi token | `{"status": 401, "code": "UNAUTHORIZED", "message": "not authenticated or invalid token", "timestamp": "2026-11-30T10:06:25.093498720Z"}` |
| 403 | ACCOUNT_DISABLED | Tài khoản đã bị khóa | `DELETE /api/v1/reviews/00000000-0000-0000-0000-000000000000` | token tài khoản bị khóa | `{"status": 403, "code": "ACCOUNT_DISABLED", "message": "account is disabled", "timestamp": "2026-11-30T10:06:25.095248297Z"}` |
| 403 | REVIEW_FORBIDDEN | Xóa đánh giá của người khác | `DELETE /api/v1/reviews/53d27fac-c774-45bf-a68b-02297300c08b` | token bạn đọc khác | `{"status": 403, "code": "REVIEW_FORBIDDEN", "message": "You are not allowed to modify this review", "timestamp": "2026-11-30T10:06:24.753362847Z"}` |
| 404 | REVIEW_NOT_FOUND | Đánh giá không tồn tại | `DELETE /api/v1/reviews/00000000-0000-0000-0000-000000000000` | token bạn đọc | `{"status": 404, "code": "REVIEW_NOT_FOUND", "message": "Review not found: 00000000-0000-0000-0000-000000000000", "timestamp": "2026-11-30T10:06:24.759…` |

## Sự kiện bảo mật (bạn đọc)

### POST `/api/v1/security-events`

Báo một sự kiện bảo mật từ trình duyệt

| HTTP | Mã lỗi | Tình huống | Request đã gọi | Xác thực | Phản hồi (rút gọn) |
|---|---|---|---|---|---|
| 202 | — | Trình duyệt báo thao tác in | `POST /api/v1/security-events` | token bạn đọc | `{"id": "04dc793b-5116-4dc8-8d54-dbf63ed71d12", "userId": "8a52dd6a-2fcf-4407-90b9-dbbe5d3d1a5f", "userEmail": "reader-73a921@example.com", "eventType"…` |
| 400 | VALIDATION_FAILED | Thiếu trường bắt buộc | `POST /api/v1/security-events` | token bạn đọc | `{"status": 400, "code": "VALIDATION_FAILED", "message": "invalid request data", "timestamp": "2026-11-30T10:06:25.103245008Z", "fieldErrors": {"severi…` |
| 401 | UNAUTHORIZED | Không gửi token | `POST /api/v1/security-events` | không gửi token | `{"status": 401, "code": "UNAUTHORIZED", "message": "not authenticated or invalid token", "timestamp": "2026-11-30T10:06:25.099163660Z"}` |
| 403 | ACCOUNT_DISABLED | Tài khoản đã bị khóa | `POST /api/v1/security-events` | token tài khoản bị khóa | `{"status": 403, "code": "ACCOUNT_DISABLED", "message": "account is disabled", "timestamp": "2026-11-30T10:06:25.101082778Z"}` |

## Quản trị — Sách

### GET `/api/v1/admin/books`

Danh sách sách cho quản trị

| HTTP | Mã lỗi | Tình huống | Request đã gọi | Xác thực | Phản hồi (rút gọn) |
|---|---|---|---|---|---|
| 200 | — | Tìm theo tên | `GET /api/v1/admin/books?q=73a921` | token ADMIN | `{"content": [{"id": "62d0a4f9-75de-46d6-ad27-46ed7c54e102", "isbn13": "9780007579937", "title": "Kiến trúc SOA 73a921 (tái bản)", "subtitle": null, "d…` |
| 401 | UNAUTHORIZED | Không gửi token | `GET /api/v1/admin/books` | không gửi token | `{"status": 401, "code": "UNAUTHORIZED", "message": "not authenticated or invalid token", "timestamp": "2026-11-30T10:06:25.104197102Z"}` |
| 403 | ACCOUNT_DISABLED | Tài khoản đã bị khóa | `GET /api/v1/admin/books` | token tài khoản bị khóa | `{"status": 403, "code": "ACCOUNT_DISABLED", "message": "account is disabled", "timestamp": "2026-11-30T10:06:25.106409982Z"}` |
| 403 | FORBIDDEN | Token không có quyền ADMIN | `GET /api/v1/admin/books` | token bạn đọc | `{"status": 403, "code": "FORBIDDEN", "message": "access denied", "timestamp": "2026-11-30T10:06:25.108151400Z"}` |

### POST `/api/v1/admin/books`

Thêm sách mới

| HTTP | Mã lỗi | Tình huống | Request đã gọi | Xác thực | Phản hồi (rút gọn) |
|---|---|---|---|---|---|
| 201 | — | Đủ thông tin hợp lệ | `POST /api/v1/admin/books` | token ADMIN | `{"id": "62d0a4f9-75de-46d6-ad27-46ed7c54e102", "isbn13": "9780007579937", "title": "Kiến trúc SOA 73a921", "subtitle": null, "description": null, "lan…` |
| 400 | VALIDATION_FAILED | Thiếu trường bắt buộc | `POST /api/v1/admin/books` | token ADMIN | `{"status": 400, "code": "VALIDATION_FAILED", "message": "invalid request data", "timestamp": "2026-11-30T10:06:25.114180619Z"}` |
| 401 | UNAUTHORIZED | Không gửi token | `POST /api/v1/admin/books` | không gửi token | `{"status": 401, "code": "UNAUTHORIZED", "message": "not authenticated or invalid token", "timestamp": "2026-11-30T10:06:25.109012649Z"}` |
| 403 | ACCOUNT_DISABLED | Tài khoản đã bị khóa | `POST /api/v1/admin/books` | token tài khoản bị khóa | `{"status": 403, "code": "ACCOUNT_DISABLED", "message": "account is disabled", "timestamp": "2026-11-30T10:06:25.110945234Z"}` |
| 403 | FORBIDDEN | Token không có quyền ADMIN | `POST /api/v1/admin/books` | token bạn đọc | `{"status": 403, "code": "FORBIDDEN", "message": "access denied", "timestamp": "2026-11-30T10:06:25.112249934Z"}` |
| 409 | ISBN13_ALREADY_EXISTS | ISBN-13 đã thuộc sách khác | `POST /api/v1/admin/books` | token ADMIN | `{"status": 409, "code": "ISBN13_ALREADY_EXISTS", "message": "a book with this isbn13 already exists", "timestamp": "2026-11-30T10:06:23.455694062Z"}` |
| 422 | ISBN13_INVALID | ISBN-13 không phải 13 chữ số | `POST /api/v1/admin/books` | token ADMIN | `{"status": 422, "code": "ISBN13_INVALID", "message": "isbn13 must be exactly 13 digits", "timestamp": "2026-11-30T10:06:23.458241076Z"}` |
| 422 | PUBLISHED_YEAR_INVALID | Năm xuất bản ngoài khoảng | `POST /api/v1/admin/books` | token ADMIN | `{"status": 422, "code": "PUBLISHED_YEAR_INVALID", "message": "publishedYear is out of range", "timestamp": "2026-11-30T10:06:23.460603101Z"}` |

### PUT `/api/v1/admin/books/{bookId}`

Cập nhật thông tin sách

| HTTP | Mã lỗi | Tình huống | Request đã gọi | Xác thực | Phản hồi (rút gọn) |
|---|---|---|---|---|---|
| 200 | — | Cập nhật thông tin | `PUT /api/v1/admin/books/62d0a4f9-75de-46d6-ad27-46ed7c54e102` | token ADMIN | `{"id": "62d0a4f9-75de-46d6-ad27-46ed7c54e102", "isbn13": "9780007579937", "title": "Kiến trúc SOA 73a921 (tái bản)", "subtitle": null, "description": …` |
| 400 | SpringError | bookId không phải UUID | `PUT /api/v1/admin/books/abc` | token ADMIN | `{"timestamp": "2026-11-30T10:06:25.120Z", "status": 400, "error": "Bad Request", "path": "/api/v1/admin/books/abc"}` |
| 400 | VALIDATION_FAILED | Thiếu trường bắt buộc | `PUT /api/v1/admin/books/62d0a4f9-75de-46d6-ad27-46ed7c54e102` | token ADMIN | `{"status": 400, "code": "VALIDATION_FAILED", "message": "invalid request data", "timestamp": "2026-11-30T10:06:25.123603535Z"}` |
| 401 | UNAUTHORIZED | Không gửi token | `PUT /api/v1/admin/books/62d0a4f9-75de-46d6-ad27-46ed7c54e102` | không gửi token | `{"status": 401, "code": "UNAUTHORIZED", "message": "not authenticated or invalid token", "timestamp": "2026-11-30T10:06:25.115339803Z"}` |
| 403 | ACCOUNT_DISABLED | Tài khoản đã bị khóa | `PUT /api/v1/admin/books/62d0a4f9-75de-46d6-ad27-46ed7c54e102` | token tài khoản bị khóa | `{"status": 403, "code": "ACCOUNT_DISABLED", "message": "account is disabled", "timestamp": "2026-11-30T10:06:25.117116015Z"}` |
| 403 | FORBIDDEN | Token không có quyền ADMIN | `PUT /api/v1/admin/books/62d0a4f9-75de-46d6-ad27-46ed7c54e102` | token bạn đọc | `{"status": 403, "code": "FORBIDDEN", "message": "access denied", "timestamp": "2026-11-30T10:06:25.118721044Z"}` |
| 404 | BOOK_NOT_FOUND | Sách không tồn tại | `PUT /api/v1/admin/books/00000000-0000-0000-0000-000000000000` | token ADMIN | `{"status": 404, "code": "BOOK_NOT_FOUND", "message": "Book not found: 00000000-0000-0000-0000-000000000000", "timestamp": "2026-11-30T10:06:23.4842787…` |
| 409 | ISBN13_ALREADY_EXISTS | ISBN-13 đã thuộc sách khác | `PUT /api/v1/admin/books/8a29a127-1911-4e1d-9a36-833a20bb417b` | token ADMIN | `{"status": 409, "code": "ISBN13_ALREADY_EXISTS", "message": "a book with this isbn13 already exists", "timestamp": "2026-11-30T10:06:23.464366011Z"}` |
| 422 | ISBN13_INVALID | ISBN-13 không phải 13 chữ số | `PUT /api/v1/admin/books/8a29a127-1911-4e1d-9a36-833a20bb417b` | token ADMIN | `{"status": 422, "code": "ISBN13_INVALID", "message": "isbn13 must be exactly 13 digits", "timestamp": "2026-11-30T10:06:23.469235927Z"}` |
| 422 | PUBLISHED_YEAR_INVALID | Năm xuất bản ngoài khoảng | `PUT /api/v1/admin/books/8a29a127-1911-4e1d-9a36-833a20bb417b` | token ADMIN | `{"status": 422, "code": "PUBLISHED_YEAR_INVALID", "message": "publishedYear is out of range", "timestamp": "2026-11-30T10:06:23.473063508Z"}` |

### PATCH `/api/v1/admin/books/{bookId}/copies`

Điều chỉnh số bản và số bản còn

| HTTP | Mã lỗi | Tình huống | Request đã gọi | Xác thực | Phản hồi (rút gọn) |
|---|---|---|---|---|---|
| 200 | — | Số bản hợp lệ | `PATCH /api/v1/admin/books/62d0a4f9-75de-46d6-ad27-46ed7c54e102/copies` | token ADMIN | `{"id": "62d0a4f9-75de-46d6-ad27-46ed7c54e102", "isbn13": "9780007579937", "title": "Kiến trúc SOA 73a921 (tái bản)", "subtitle": null, "description": …` |
| 400 | SpringError | bookId không phải UUID | `PATCH /api/v1/admin/books/abc/copies` | token ADMIN | `{"timestamp": "2026-11-30T10:06:25.130Z", "status": 400, "error": "Bad Request", "path": "/api/v1/admin/books/abc/copies"}` |
| 400 | VALIDATION_FAILED | JSON sai cú pháp | `PATCH /api/v1/admin/books/62d0a4f9-75de-46d6-ad27-46ed7c54e102/copies` | token ADMIN | `{"status": 400, "code": "VALIDATION_FAILED", "message": "invalid request data", "timestamp": "2026-11-30T10:06:25.132650789Z"}` |
| 401 | UNAUTHORIZED | Không gửi token | `PATCH /api/v1/admin/books/62d0a4f9-75de-46d6-ad27-46ed7c54e102/copies` | không gửi token | `{"status": 401, "code": "UNAUTHORIZED", "message": "not authenticated or invalid token", "timestamp": "2026-11-30T10:06:25.124431027Z"}` |
| 403 | ACCOUNT_DISABLED | Tài khoản đã bị khóa | `PATCH /api/v1/admin/books/62d0a4f9-75de-46d6-ad27-46ed7c54e102/copies` | token tài khoản bị khóa | `{"status": 403, "code": "ACCOUNT_DISABLED", "message": "account is disabled", "timestamp": "2026-11-30T10:06:25.126165099Z"}` |
| 403 | FORBIDDEN | Token không có quyền ADMIN | `PATCH /api/v1/admin/books/62d0a4f9-75de-46d6-ad27-46ed7c54e102/copies` | token bạn đọc | `{"status": 403, "code": "FORBIDDEN", "message": "access denied", "timestamp": "2026-11-30T10:06:25.127998180Z"}` |
| 404 | BOOK_NOT_FOUND | Sách không tồn tại | `PATCH /api/v1/admin/books/00000000-0000-0000-0000-000000000000/copies` | token ADMIN | `{"status": 404, "code": "BOOK_NOT_FOUND", "message": "Book not found: 00000000-0000-0000-0000-000000000000", "timestamp": "2026-11-30T10:06:23.4959642…` |
| 422 | INVALID_COPY_COUNTS | Số bản còn lớn hơn tổng số | `PATCH /api/v1/admin/books/62d0a4f9-75de-46d6-ad27-46ed7c54e102/copies` | token ADMIN | `{"status": 422, "code": "INVALID_COPY_COUNTS", "message": "availableCopies must be between 0 and totalCopies", "timestamp": "2026-11-30T10:06:23.49237…` |

### POST `/api/v1/admin/books/{bookId}/retire`

Ngừng lưu hành sách

| HTTP | Mã lỗi | Tình huống | Request đã gọi | Xác thực | Phản hồi (rút gọn) |
|---|---|---|---|---|---|
| 200 | — | Ngừng lưu hành | `POST /api/v1/admin/books/62d0a4f9-75de-46d6-ad27-46ed7c54e102/retire` | token ADMIN | `{"id": "62d0a4f9-75de-46d6-ad27-46ed7c54e102", "isbn13": "9780007579937", "title": "Kiến trúc SOA 73a921 (tái bản)", "subtitle": null, "description": …` |
| 400 | SpringError | bookId không phải UUID | `POST /api/v1/admin/books/abc/retire` | token ADMIN | `{"timestamp": "2026-11-30T10:06:25.139Z", "status": 400, "error": "Bad Request", "path": "/api/v1/admin/books/abc/retire"}` |
| 401 | UNAUTHORIZED | Không gửi token | `POST /api/v1/admin/books/62d0a4f9-75de-46d6-ad27-46ed7c54e102/retire` | không gửi token | `{"status": 401, "code": "UNAUTHORIZED", "message": "not authenticated or invalid token", "timestamp": "2026-11-30T10:06:25.133836566Z"}` |
| 403 | ACCOUNT_DISABLED | Tài khoản đã bị khóa | `POST /api/v1/admin/books/62d0a4f9-75de-46d6-ad27-46ed7c54e102/retire` | token tài khoản bị khóa | `{"status": 403, "code": "ACCOUNT_DISABLED", "message": "account is disabled", "timestamp": "2026-11-30T10:06:25.135498986Z"}` |
| 403 | FORBIDDEN | Token không có quyền ADMIN | `POST /api/v1/admin/books/62d0a4f9-75de-46d6-ad27-46ed7c54e102/retire` | token bạn đọc | `{"status": 403, "code": "FORBIDDEN", "message": "access denied", "timestamp": "2026-11-30T10:06:25.137054172Z"}` |
| 404 | BOOK_NOT_FOUND | Sách không tồn tại | `POST /api/v1/admin/books/00000000-0000-0000-0000-000000000000/retire` | token ADMIN | `{"status": 404, "code": "BOOK_NOT_FOUND", "message": "Book not found: 00000000-0000-0000-0000-000000000000", "timestamp": "2026-11-30T10:06:23.5140351…` |

### POST `/api/v1/admin/books/{bookId}/activate`

Kích hoạt lại sách

| HTTP | Mã lỗi | Tình huống | Request đã gọi | Xác thực | Phản hồi (rút gọn) |
|---|---|---|---|---|---|
| 200 | — | Kích hoạt lại | `POST /api/v1/admin/books/62d0a4f9-75de-46d6-ad27-46ed7c54e102/activate` | token ADMIN | `{"id": "62d0a4f9-75de-46d6-ad27-46ed7c54e102", "isbn13": "9780007579937", "title": "Kiến trúc SOA 73a921 (tái bản)", "subtitle": null, "description": …` |
| 400 | SpringError | bookId không phải UUID | `POST /api/v1/admin/books/abc/activate` | token ADMIN | `{"timestamp": "2026-11-30T10:06:25.147Z", "status": 400, "error": "Bad Request", "path": "/api/v1/admin/books/abc/activate"}` |
| 401 | UNAUTHORIZED | Không gửi token | `POST /api/v1/admin/books/62d0a4f9-75de-46d6-ad27-46ed7c54e102/activate` | không gửi token | `{"status": 401, "code": "UNAUTHORIZED", "message": "not authenticated or invalid token", "timestamp": "2026-11-30T10:06:25.141002584Z"}` |
| 403 | ACCOUNT_DISABLED | Tài khoản đã bị khóa | `POST /api/v1/admin/books/62d0a4f9-75de-46d6-ad27-46ed7c54e102/activate` | token tài khoản bị khóa | `{"status": 403, "code": "ACCOUNT_DISABLED", "message": "account is disabled", "timestamp": "2026-11-30T10:06:25.142662947Z"}` |
| 403 | FORBIDDEN | Token không có quyền ADMIN | `POST /api/v1/admin/books/62d0a4f9-75de-46d6-ad27-46ed7c54e102/activate` | token bạn đọc | `{"status": 403, "code": "FORBIDDEN", "message": "access denied", "timestamp": "2026-11-30T10:06:25.144517543Z"}` |
| 404 | BOOK_NOT_FOUND | Sách không tồn tại | `POST /api/v1/admin/books/00000000-0000-0000-0000-000000000000/activate` | token ADMIN | `{"status": 404, "code": "BOOK_NOT_FOUND", "message": "Book not found: 00000000-0000-0000-0000-000000000000", "timestamp": "2026-11-30T10:06:23.5172165…` |

## Quản trị — Tệp PDF

### GET `/api/v1/admin/books/{bookId}/files`

Danh sách tệp PDF của sách

| HTTP | Mã lỗi | Tình huống | Request đã gọi | Xác thực | Phản hồi (rút gọn) |
|---|---|---|---|---|---|
| 200 | — | Danh sách tệp | `GET /api/v1/admin/books/62d0a4f9-75de-46d6-ad27-46ed7c54e102/files` | token ADMIN | `[{"id": "376eb593-9b9e-4b3c-9bd9-d1092b20521b", "kind": "PREVIEW", "originalName": "giao-trinh.pdf", "contentType": "application/pdf", "sizeBytes": 31…` |
| 400 | SpringError | bookId không phải UUID | `GET /api/v1/admin/books/abc/files` | token ADMIN | `{"timestamp": "2026-11-30T10:06:25.154Z", "status": 400, "error": "Bad Request", "path": "/api/v1/admin/books/abc/files"}` |
| 401 | UNAUTHORIZED | Không gửi token | `GET /api/v1/admin/books/62d0a4f9-75de-46d6-ad27-46ed7c54e102/files` | không gửi token | `{"status": 401, "code": "UNAUTHORIZED", "message": "not authenticated or invalid token", "timestamp": "2026-11-30T10:06:25.148460507Z"}` |
| 403 | ACCOUNT_DISABLED | Tài khoản đã bị khóa | `GET /api/v1/admin/books/62d0a4f9-75de-46d6-ad27-46ed7c54e102/files` | token tài khoản bị khóa | `{"status": 403, "code": "ACCOUNT_DISABLED", "message": "account is disabled", "timestamp": "2026-11-30T10:06:25.150646215Z"}` |
| 403 | FORBIDDEN | Token không có quyền ADMIN | `GET /api/v1/admin/books/62d0a4f9-75de-46d6-ad27-46ed7c54e102/files` | token bạn đọc | `{"status": 403, "code": "FORBIDDEN", "message": "access denied", "timestamp": "2026-11-30T10:06:25.152418209Z"}` |
| 404 | BOOK_NOT_FOUND | Sách không tồn tại | `GET /api/v1/admin/books/00000000-0000-0000-0000-000000000000/files` | token ADMIN | `{"status": 404, "code": "BOOK_NOT_FOUND", "message": "Book not found: 00000000-0000-0000-0000-000000000000", "timestamp": "2026-11-30T10:06:23.5944581…` |

### POST `/api/v1/admin/books/{bookId}/files`

Upload PDF preview/full (multipart)

| HTTP | Mã lỗi | Tình huống | Request đã gọi | Xác thực | Phản hồi (rút gọn) |
|---|---|---|---|---|---|
| 201 | — | PDF hợp lệ | `POST /api/v1/admin/books/62d0a4f9-75de-46d6-ad27-46ed7c54e102/files` | token ADMIN | `{"id": "942811ed-b31e-4bd0-b8cc-1c2d33a02307", "kind": "FULL", "originalName": "giao-trinh.pdf", "contentType": "application/pdf", "sizeBytes": 310, "…` |
| 400 | SpringError | Thiếu phần kind | `POST /api/v1/admin/books/62d0a4f9-75de-46d6-ad27-46ed7c54e102/files` | token ADMIN | `{"timestamp": "2026-11-30T10:06:25.161Z", "status": 400, "error": "Bad Request", "path": "/api/v1/admin/books/62d0a4f9-75de-46d6-ad27-46ed7c54e102/fil…` |
| 401 | UNAUTHORIZED | Không gửi token | `POST /api/v1/admin/books/62d0a4f9-75de-46d6-ad27-46ed7c54e102/files` | không gửi token | `{"status": 401, "code": "UNAUTHORIZED", "message": "not authenticated or invalid token", "timestamp": "2026-11-30T10:06:25.155309767Z"}` |
| 403 | ACCOUNT_DISABLED | Tài khoản đã bị khóa | `POST /api/v1/admin/books/62d0a4f9-75de-46d6-ad27-46ed7c54e102/files` | token tài khoản bị khóa | `{"status": 403, "code": "ACCOUNT_DISABLED", "message": "account is disabled", "timestamp": "2026-11-30T10:06:25.157149337Z"}` |
| 403 | FORBIDDEN | Token không có quyền ADMIN | `POST /api/v1/admin/books/62d0a4f9-75de-46d6-ad27-46ed7c54e102/files` | token bạn đọc | `{"status": 403, "code": "FORBIDDEN", "message": "access denied", "timestamp": "2026-11-30T10:06:25.158940544Z"}` |
| 404 | BOOK_NOT_FOUND | Sách không tồn tại | `POST /api/v1/admin/books/00000000-0000-0000-0000-000000000000/files` | token ADMIN | `{"status": 404, "code": "BOOK_NOT_FOUND", "message": "Book not found: 00000000-0000-0000-0000-000000000000", "timestamp": "2026-11-30T10:06:23.5882859…` |
| 413 | BOOK_FILE_TOO_LARGE | Tệp vượt giới hạn (lúc thử đặt 1 MB) | `POST /api/v1/admin/books/62d0a4f9-75de-46d6-ad27-46ed7c54e102/files` | token ADMIN | `{"status": 413, "code": "BOOK_FILE_TOO_LARGE", "message": "file exceeds the allowed size", "timestamp": "2026-11-30T10:06:23.585009415Z"}` |
| 415 | BOOK_FILE_TYPE_UNSUPPORTED | Tệp không phải PDF | `POST /api/v1/admin/books/62d0a4f9-75de-46d6-ad27-46ed7c54e102/files` | token ADMIN | `{"status": 415, "code": "BOOK_FILE_TYPE_UNSUPPORTED", "message": "only application/pdf is accepted", "timestamp": "2026-11-30T10:06:23.577435633Z"}` |
| 422 | BOOK_FILE_INVALID | Nội dung không đọc được như PDF | `POST /api/v1/admin/books/62d0a4f9-75de-46d6-ad27-46ed7c54e102/files` | token ADMIN | `{"status": 422, "code": "BOOK_FILE_INVALID", "message": "file is not a valid PDF", "timestamp": "2026-11-30T10:06:23.580436617Z"}` |

### DELETE `/api/v1/admin/books/{bookId}/files/{fileId}`

Lưu trữ tệp PDF

| HTTP | Mã lỗi | Tình huống | Request đã gọi | Xác thực | Phản hồi (rút gọn) |
|---|---|---|---|---|---|
| 204 | — | Lưu trữ tệp | `DELETE /api/v1/admin/books/62d0a4f9-75de-46d6-ad27-46ed7c54e102/files/376eb593-9b9e-4b3c-9bd9-d1092b20521b` | token ADMIN | `(không có body)` |
| 204 | — | Lưu trữ tệp | `DELETE /api/v1/admin/books/62d0a4f9-75de-46d6-ad27-46ed7c54e102/files/376eb593-9b9e-4b3c-9bd9-d1092b20521b` | token ADMIN | `(không có body)` |
| 400 | SpringError | bookId không phải UUID | `DELETE /api/v1/admin/books/abc/files/942811ed-b31e-4bd0-b8cc-1c2d33a02307` | token ADMIN | `{"timestamp": "2026-11-30T10:06:25.170Z", "status": 400, "error": "Bad Request", "path": "/api/v1/admin/books/abc/files/942811ed-b31e-4bd0-b8cc-1c2d33…` |
| 401 | UNAUTHORIZED | Không gửi token | `DELETE /api/v1/admin/books/62d0a4f9-75de-46d6-ad27-46ed7c54e102/files/942811ed-b31e-4bd0-b8cc-1c2d33a02307` | không gửi token | `{"status": 401, "code": "UNAUTHORIZED", "message": "not authenticated or invalid token", "timestamp": "2026-11-30T10:06:25.162624641Z"}` |
| 403 | ACCOUNT_DISABLED | Tài khoản đã bị khóa | `DELETE /api/v1/admin/books/62d0a4f9-75de-46d6-ad27-46ed7c54e102/files/942811ed-b31e-4bd0-b8cc-1c2d33a02307` | token tài khoản bị khóa | `{"status": 403, "code": "ACCOUNT_DISABLED", "message": "account is disabled", "timestamp": "2026-11-30T10:06:25.165013134Z"}` |
| 403 | FORBIDDEN | Token không có quyền ADMIN | `DELETE /api/v1/admin/books/62d0a4f9-75de-46d6-ad27-46ed7c54e102/files/942811ed-b31e-4bd0-b8cc-1c2d33a02307` | token bạn đọc | `{"status": 403, "code": "FORBIDDEN", "message": "access denied", "timestamp": "2026-11-30T10:06:25.167110237Z"}` |
| 404 | BOOK_FILE_NOT_FOUND | Tệp không tồn tại | `DELETE /api/v1/admin/books/62d0a4f9-75de-46d6-ad27-46ed7c54e102/files/00000000-0000-0000-0000-000000000000` | token ADMIN | `{"status": 404, "code": "BOOK_FILE_NOT_FOUND", "message": "book file not found", "timestamp": "2026-11-30T10:06:23.603147523Z"}` |

### GET `/api/v1/admin/books/{bookId}/files/{fileId}/content`

Tải nội dung PDF để kiểm tra

| HTTP | Mã lỗi | Tình huống | Request đã gọi | Xác thực | Phản hồi (rút gọn) |
|---|---|---|---|---|---|
| 200 | — | Tải tệp đang hoạt động | `GET /api/v1/admin/books/62d0a4f9-75de-46d6-ad27-46ed7c54e102/files/942811ed-b31e-4bd0-b8cc-1c2d33a02307/content` | token ADMIN | `{"binary": true, "headers": {"Content-Type": "application/pdf", "Content-Length": "310", "Content-Disposition": "inline; filename*=UTF-8''giao-trinh.p…` |
| 200 | — | Tải tệp đang hoạt động | `GET /api/v1/admin/books/62d0a4f9-75de-46d6-ad27-46ed7c54e102/files/942811ed-b31e-4bd0-b8cc-1c2d33a02307/content` | token ADMIN | `{"binary": true, "headers": {"Content-Type": "application/pdf", "Content-Length": "310", "Content-Disposition": "inline; filename*=UTF-8''giao-trinh.p…` |
| 400 | SpringError | bookId không phải UUID | `GET /api/v1/admin/books/abc/files/942811ed-b31e-4bd0-b8cc-1c2d33a02307/content` | token ADMIN | `{"timestamp": "2026-11-30T10:06:25.176Z", "status": 400, "error": "Bad Request", "path": "/api/v1/admin/books/abc/files/942811ed-b31e-4bd0-b8cc-1c2d33…` |
| 401 | UNAUTHORIZED | Không gửi token | `GET /api/v1/admin/books/62d0a4f9-75de-46d6-ad27-46ed7c54e102/files/942811ed-b31e-4bd0-b8cc-1c2d33a02307/content` | không gửi token | `{"status": 401, "code": "UNAUTHORIZED", "message": "not authenticated or invalid token", "timestamp": "2026-11-30T10:06:25.171320518Z"}` |
| 403 | ACCOUNT_DISABLED | Tài khoản đã bị khóa | `GET /api/v1/admin/books/62d0a4f9-75de-46d6-ad27-46ed7c54e102/files/942811ed-b31e-4bd0-b8cc-1c2d33a02307/content` | token tài khoản bị khóa | `{"status": 403, "code": "ACCOUNT_DISABLED", "message": "account is disabled", "timestamp": "2026-11-30T10:06:25.173251627Z"}` |
| 403 | FORBIDDEN | Token không có quyền ADMIN | `GET /api/v1/admin/books/62d0a4f9-75de-46d6-ad27-46ed7c54e102/files/942811ed-b31e-4bd0-b8cc-1c2d33a02307/content` | token bạn đọc | `{"status": 403, "code": "FORBIDDEN", "message": "access denied", "timestamp": "2026-11-30T10:06:25.174767330Z"}` |
| 404 | BOOK_FILE_NOT_FOUND | Tệp không tồn tại | `GET /api/v1/admin/books/62d0a4f9-75de-46d6-ad27-46ed7c54e102/files/00000000-0000-0000-0000-000000000000/content` | token ADMIN | `{"status": 404, "code": "BOOK_FILE_NOT_FOUND", "message": "book file not found", "timestamp": "2026-11-30T10:06:23.600309800Z"}` |

## Quản trị — Danh mục

### GET `/api/v1/admin/categories`

Danh sách thể loại kèm số sách

| HTTP | Mã lỗi | Tình huống | Request đã gọi | Xác thực | Phản hồi (rút gọn) |
|---|---|---|---|---|---|
| 200 | — | Danh sách thể loại kèm số sách | `GET /api/v1/admin/categories` | token ADMIN | `[{"id": "5e9c6c1e-eaae-4a27-8f22-182402b30144", "name": "Công nghệ 5122b3", "bookCount": 2}, {"id": "a83c08cb-079c-4592-aafc-5b4b3e55441c", "name": "C…` |
| 401 | UNAUTHORIZED | Không gửi token | `GET /api/v1/admin/categories` | không gửi token | `{"status": 401, "code": "UNAUTHORIZED", "message": "not authenticated or invalid token", "timestamp": "2026-11-30T10:06:25.177934116Z"}` |
| 403 | ACCOUNT_DISABLED | Tài khoản đã bị khóa | `GET /api/v1/admin/categories` | token tài khoản bị khóa | `{"status": 403, "code": "ACCOUNT_DISABLED", "message": "account is disabled", "timestamp": "2026-11-30T10:06:25.179628322Z"}` |
| 403 | FORBIDDEN | Token không có quyền ADMIN | `GET /api/v1/admin/categories` | token bạn đọc | `{"status": 403, "code": "FORBIDDEN", "message": "access denied", "timestamp": "2026-11-30T10:06:25.181433102Z"}` |

### POST `/api/v1/admin/categories`

Thêm thể loại

| HTTP | Mã lỗi | Tình huống | Request đã gọi | Xác thực | Phản hồi (rút gọn) |
|---|---|---|---|---|---|
| 201 | — | Tên thể loại mới | `POST /api/v1/admin/categories` | token ADMIN | `{"id": "a83c08cb-079c-4592-aafc-5b4b3e55441c", "name": "Công nghệ 73a921", "bookCount": 0}` |
| 400 | VALIDATION_FAILED | Thiếu trường bắt buộc | `POST /api/v1/admin/categories` | token ADMIN | `{"status": 400, "code": "VALIDATION_FAILED", "message": "invalid request data", "timestamp": "2026-11-30T10:06:25.188835747Z", "fieldErrors": {"name":…` |
| 401 | UNAUTHORIZED | Không gửi token | `POST /api/v1/admin/categories` | không gửi token | `{"status": 401, "code": "UNAUTHORIZED", "message": "not authenticated or invalid token", "timestamp": "2026-11-30T10:06:25.182573007Z"}` |
| 403 | ACCOUNT_DISABLED | Tài khoản đã bị khóa | `POST /api/v1/admin/categories` | token tài khoản bị khóa | `{"status": 403, "code": "ACCOUNT_DISABLED", "message": "account is disabled", "timestamp": "2026-11-30T10:06:25.184386283Z"}` |
| 403 | FORBIDDEN | Token không có quyền ADMIN | `POST /api/v1/admin/categories` | token bạn đọc | `{"status": 403, "code": "FORBIDDEN", "message": "access denied", "timestamp": "2026-11-30T10:06:25.186334694Z"}` |
| 409 | CATEGORY_ALREADY_EXISTS | Tên đã tồn tại | `POST /api/v1/admin/categories` | token ADMIN | `{"status": 409, "code": "CATEGORY_ALREADY_EXISTS", "message": "a category with this name already exists", "timestamp": "2026-11-30T10:06:23.389800202Z…` |

### PUT `/api/v1/admin/categories/{id}`

Đổi tên thể loại

| HTTP | Mã lỗi | Tình huống | Request đã gọi | Xác thực | Phản hồi (rút gọn) |
|---|---|---|---|---|---|
| 200 | — | Đổi tên | `PUT /api/v1/admin/categories/a6a216ac-8347-4533-bf28-c1d827943418` | token ADMIN | `{"id": "a6a216ac-8347-4533-bf28-c1d827943418", "name": "Tạm 2 73a921", "bookCount": 0}` |
| 400 | SpringError | id không phải UUID | `PUT /api/v1/admin/categories/abc` | token ADMIN | `{"timestamp": "2026-11-30T10:06:25.195Z", "status": 400, "error": "Bad Request", "path": "/api/v1/admin/categories/abc"}` |
| 400 | VALIDATION_FAILED | Thiếu trường bắt buộc | `PUT /api/v1/admin/categories/a83c08cb-079c-4592-aafc-5b4b3e55441c` | token ADMIN | `{"status": 400, "code": "VALIDATION_FAILED", "message": "invalid request data", "timestamp": "2026-11-30T10:06:25.198004276Z", "fieldErrors": {"name":…` |
| 401 | UNAUTHORIZED | Không gửi token | `PUT /api/v1/admin/categories/a83c08cb-079c-4592-aafc-5b4b3e55441c` | không gửi token | `{"status": 401, "code": "UNAUTHORIZED", "message": "not authenticated or invalid token", "timestamp": "2026-11-30T10:06:25.190040050Z"}` |
| 403 | ACCOUNT_DISABLED | Tài khoản đã bị khóa | `PUT /api/v1/admin/categories/a83c08cb-079c-4592-aafc-5b4b3e55441c` | token tài khoản bị khóa | `{"status": 403, "code": "ACCOUNT_DISABLED", "message": "account is disabled", "timestamp": "2026-11-30T10:06:25.191646711Z"}` |
| 403 | FORBIDDEN | Token không có quyền ADMIN | `PUT /api/v1/admin/categories/a83c08cb-079c-4592-aafc-5b4b3e55441c` | token bạn đọc | `{"status": 403, "code": "FORBIDDEN", "message": "access denied", "timestamp": "2026-11-30T10:06:25.193503683Z"}` |
| 404 | CATEGORY_NOT_FOUND | Thể loại không tồn tại | `PUT /api/v1/admin/categories/00000000-0000-0000-0000-000000000000` | token ADMIN | `{"status": 404, "code": "CATEGORY_NOT_FOUND", "message": "Category not found: 00000000-0000-0000-0000-000000000000", "timestamp": "2026-11-30T10:06:23…` |
| 409 | CATEGORY_ALREADY_EXISTS | Đổi sang tên đã tồn tại | `PUT /api/v1/admin/categories/a6a216ac-8347-4533-bf28-c1d827943418` | token ADMIN | `{"status": 409, "code": "CATEGORY_ALREADY_EXISTS", "message": "a category with this name already exists", "timestamp": "2026-11-30T10:06:23.405564742Z…` |

### DELETE `/api/v1/admin/categories/{id}`

Xóa thể loại rỗng

| HTTP | Mã lỗi | Tình huống | Request đã gọi | Xác thực | Phản hồi (rút gọn) |
|---|---|---|---|---|---|
| 204 | — | Xóa thể loại rỗng | `DELETE /api/v1/admin/categories/a30821a9-79f1-4ab6-9154-1c51ad8f5a25` | token ADMIN | `(không có body)` |
| 204 | — | Xóa thể loại rỗng | `DELETE /api/v1/admin/categories/a30821a9-79f1-4ab6-9154-1c51ad8f5a25` | token ADMIN | `(không có body)` |
| 400 | SpringError | id không phải UUID | `DELETE /api/v1/admin/categories/abc` | token ADMIN | `{"timestamp": "2026-11-30T10:06:25.205Z", "status": 400, "error": "Bad Request", "path": "/api/v1/admin/categories/abc"}` |
| 401 | UNAUTHORIZED | Không gửi token | `DELETE /api/v1/admin/categories/a83c08cb-079c-4592-aafc-5b4b3e55441c` | không gửi token | `{"status": 401, "code": "UNAUTHORIZED", "message": "not authenticated or invalid token", "timestamp": "2026-11-30T10:06:25.198867963Z"}` |
| 403 | ACCOUNT_DISABLED | Tài khoản đã bị khóa | `DELETE /api/v1/admin/categories/a83c08cb-079c-4592-aafc-5b4b3e55441c` | token tài khoản bị khóa | `{"status": 403, "code": "ACCOUNT_DISABLED", "message": "account is disabled", "timestamp": "2026-11-30T10:06:25.200914660Z"}` |
| 403 | FORBIDDEN | Token không có quyền ADMIN | `DELETE /api/v1/admin/categories/a83c08cb-079c-4592-aafc-5b4b3e55441c` | token bạn đọc | `{"status": 403, "code": "FORBIDDEN", "message": "access denied", "timestamp": "2026-11-30T10:06:25.202747934Z"}` |
| 404 | CATEGORY_NOT_FOUND | Thể loại không tồn tại | `DELETE /api/v1/admin/categories/00000000-0000-0000-0000-000000000000` | token ADMIN | `{"status": 404, "code": "CATEGORY_NOT_FOUND", "message": "Category not found: 00000000-0000-0000-0000-000000000000", "timestamp": "2026-11-30T10:06:23…` |
| 409 | CATEGORY_IN_USE | Thể loại còn sách | `DELETE /api/v1/admin/categories/a83c08cb-079c-4592-aafc-5b4b3e55441c` | token ADMIN | `{"status": 409, "code": "CATEGORY_IN_USE", "message": "category still has books; merge it into another category instead", "timestamp": "2026-11-30T10:…` |

### POST `/api/v1/admin/categories/{id}/merge`

Gộp thể loại vào thể loại khác

| HTTP | Mã lỗi | Tình huống | Request đã gọi | Xác thực | Phản hồi (rút gọn) |
|---|---|---|---|---|---|
| 200 | — | Gộp hai thể loại | `POST /api/v1/admin/categories/a6a216ac-8347-4533-bf28-c1d827943418/merge` | token ADMIN | `{"id": "a83c08cb-079c-4592-aafc-5b4b3e55441c", "name": "Công nghệ 73a921", "bookCount": 0}` |
| 400 | SpringError | id không phải UUID | `POST /api/v1/admin/categories/abc/merge` | token ADMIN | `{"timestamp": "2026-11-30T10:06:25.212Z", "status": 400, "error": "Bad Request", "path": "/api/v1/admin/categories/abc/merge"}` |
| 400 | VALIDATION_FAILED | Thiếu trường bắt buộc | `POST /api/v1/admin/categories/a83c08cb-079c-4592-aafc-5b4b3e55441c/merge` | token ADMIN | `{"status": 400, "code": "VALIDATION_FAILED", "message": "invalid request data", "timestamp": "2026-11-30T10:06:25.215096796Z", "fieldErrors": {"target…` |
| 401 | UNAUTHORIZED | Không gửi token | `POST /api/v1/admin/categories/a83c08cb-079c-4592-aafc-5b4b3e55441c/merge` | không gửi token | `{"status": 401, "code": "UNAUTHORIZED", "message": "not authenticated or invalid token", "timestamp": "2026-11-30T10:06:25.206752654Z"}` |
| 403 | ACCOUNT_DISABLED | Tài khoản đã bị khóa | `POST /api/v1/admin/categories/a83c08cb-079c-4592-aafc-5b4b3e55441c/merge` | token tài khoản bị khóa | `{"status": 403, "code": "ACCOUNT_DISABLED", "message": "account is disabled", "timestamp": "2026-11-30T10:06:25.208765488Z"}` |
| 403 | FORBIDDEN | Token không có quyền ADMIN | `POST /api/v1/admin/categories/a83c08cb-079c-4592-aafc-5b4b3e55441c/merge` | token bạn đọc | `{"status": 403, "code": "FORBIDDEN", "message": "access denied", "timestamp": "2026-11-30T10:06:25.210575670Z"}` |
| 404 | CATEGORY_NOT_FOUND | Thể loại nguồn không tồn tại | `POST /api/v1/admin/categories/00000000-0000-0000-0000-000000000000/merge` | token ADMIN | `{"status": 404, "code": "CATEGORY_NOT_FOUND", "message": "Category not found: 00000000-0000-0000-0000-000000000000", "timestamp": "2026-11-30T10:06:23…` |
| 422 | CATEGORY_MERGE_SAME | Gộp vào chính nó | `POST /api/v1/admin/categories/a6a216ac-8347-4533-bf28-c1d827943418/merge` | token ADMIN | `{"status": 422, "code": "CATEGORY_MERGE_SAME", "message": "cannot merge a category into itself", "timestamp": "2026-11-30T10:06:23.412046062Z"}` |

## Quản trị — Mượn/trả

### GET `/api/v1/admin/loans`

Danh sách lượt mượn (lọc theo trạng thái)

| HTTP | Mã lỗi | Tình huống | Request đã gọi | Xác thực | Phản hồi (rút gọn) |
|---|---|---|---|---|---|
| 200 | — | Danh sách lượt mượn | `GET /api/v1/admin/loans` | token ADMIN | `{"content": [{"id": "e58b1155-a5db-4d94-afe2-2e6c0d4f8668", "bookId": "220dfdf7-6276-467b-96ce-01e7fddc5527", "bookTitle": "REST API 5122b3", "userId"…` |
| 400 | SpringError | status không hợp lệ | `GET /api/v1/admin/loans?status=abc` | token ADMIN | `{"timestamp": "2026-11-30T10:06:25.221Z", "status": 400, "error": "Bad Request", "path": "/api/v1/admin/loans"}` |
| 401 | UNAUTHORIZED | Không gửi token | `GET /api/v1/admin/loans` | không gửi token | `{"status": 401, "code": "UNAUTHORIZED", "message": "not authenticated or invalid token", "timestamp": "2026-11-30T10:06:25.215914234Z"}` |
| 403 | ACCOUNT_DISABLED | Tài khoản đã bị khóa | `GET /api/v1/admin/loans` | token tài khoản bị khóa | `{"status": 403, "code": "ACCOUNT_DISABLED", "message": "account is disabled", "timestamp": "2026-11-30T10:06:25.217507823Z"}` |
| 403 | FORBIDDEN | Token không có quyền ADMIN | `GET /api/v1/admin/loans` | token bạn đọc | `{"status": 403, "code": "FORBIDDEN", "message": "access denied", "timestamp": "2026-11-30T10:06:25.219306548Z"}` |

### GET `/api/v1/admin/loans/{loanId}`

Chi tiết lượt mượn

| HTTP | Mã lỗi | Tình huống | Request đã gọi | Xác thực | Phản hồi (rút gọn) |
|---|---|---|---|---|---|
| 200 | — | Lượt mượn tồn tại | `GET /api/v1/admin/loans/1b7160a4-1a30-456a-be5c-a9217cfc32bf` | token ADMIN | `{"id": "1b7160a4-1a30-456a-be5c-a9217cfc32bf", "bookId": "62d0a4f9-75de-46d6-ad27-46ed7c54e102", "bookTitle": "Kiến trúc SOA 73a921 (tái bản)", "userI…` |
| 400 | SpringError | loanId không phải UUID | `GET /api/v1/admin/loans/abc` | token ADMIN | `{"timestamp": "2026-11-30T10:06:25.228Z", "status": 400, "error": "Bad Request", "path": "/api/v1/admin/loans/abc"}` |
| 401 | UNAUTHORIZED | Không gửi token | `GET /api/v1/admin/loans/1b7160a4-1a30-456a-be5c-a9217cfc32bf` | không gửi token | `{"status": 401, "code": "UNAUTHORIZED", "message": "not authenticated or invalid token", "timestamp": "2026-11-30T10:06:25.222213766Z"}` |
| 403 | ACCOUNT_DISABLED | Tài khoản đã bị khóa | `GET /api/v1/admin/loans/1b7160a4-1a30-456a-be5c-a9217cfc32bf` | token tài khoản bị khóa | `{"status": 403, "code": "ACCOUNT_DISABLED", "message": "account is disabled", "timestamp": "2026-11-30T10:06:25.224359794Z"}` |
| 403 | FORBIDDEN | Token không có quyền ADMIN | `GET /api/v1/admin/loans/1b7160a4-1a30-456a-be5c-a9217cfc32bf` | token bạn đọc | `{"status": 403, "code": "FORBIDDEN", "message": "access denied", "timestamp": "2026-11-30T10:06:25.226156890Z"}` |
| 404 | LOAN_NOT_FOUND | Lượt mượn không tồn tại | `GET /api/v1/admin/loans/00000000-0000-0000-0000-000000000000` | token ADMIN | `{"status": 404, "code": "LOAN_NOT_FOUND", "message": "Loan not found: 00000000-0000-0000-0000-000000000000", "timestamp": "2026-11-30T10:06:24.5967009…` |

### POST `/api/v1/admin/loans/{loanId}/return`

Xác nhận đã trả sách

| HTTP | Mã lỗi | Tình huống | Request đã gọi | Xác thực | Phản hồi (rút gọn) |
|---|---|---|---|---|---|
| 200 | — | Xác nhận đã trả | `POST /api/v1/admin/loans/1b7160a4-1a30-456a-be5c-a9217cfc32bf/return` | token ADMIN | `{"id": "1b7160a4-1a30-456a-be5c-a9217cfc32bf", "bookId": "62d0a4f9-75de-46d6-ad27-46ed7c54e102", "bookTitle": "Kiến trúc SOA 73a921 (tái bản)", "userI…` |
| 400 | SpringError | loanId không phải UUID | `POST /api/v1/admin/loans/abc/return` | token ADMIN | `{"timestamp": "2026-11-30T10:06:25.236Z", "status": 400, "error": "Bad Request", "path": "/api/v1/admin/loans/abc/return"}` |
| 401 | UNAUTHORIZED | Không gửi token | `POST /api/v1/admin/loans/1b7160a4-1a30-456a-be5c-a9217cfc32bf/return` | không gửi token | `{"status": 401, "code": "UNAUTHORIZED", "message": "not authenticated or invalid token", "timestamp": "2026-11-30T10:06:25.229793295Z"}` |
| 403 | ACCOUNT_DISABLED | Tài khoản đã bị khóa | `POST /api/v1/admin/loans/1b7160a4-1a30-456a-be5c-a9217cfc32bf/return` | token tài khoản bị khóa | `{"status": 403, "code": "ACCOUNT_DISABLED", "message": "account is disabled", "timestamp": "2026-11-30T10:06:25.231439719Z"}` |
| 403 | FORBIDDEN | Token không có quyền ADMIN | `POST /api/v1/admin/loans/1b7160a4-1a30-456a-be5c-a9217cfc32bf/return` | token bạn đọc | `{"status": 403, "code": "FORBIDDEN", "message": "access denied", "timestamp": "2026-11-30T10:06:25.233191424Z"}` |
| 404 | LOAN_NOT_FOUND | Lượt mượn không tồn tại | `POST /api/v1/admin/loans/00000000-0000-0000-0000-000000000000/return` | token ADMIN | `{"status": 404, "code": "LOAN_NOT_FOUND", "message": "Loan not found: 00000000-0000-0000-0000-000000000000", "timestamp": "2026-11-30T10:06:24.5865212…` |
| 409 | LOAN_ALREADY_CLOSED | Lượt mượn đã đóng | `POST /api/v1/admin/loans/1b7160a4-1a30-456a-be5c-a9217cfc32bf/return` | token ADMIN | `{"status": 409, "code": "LOAN_ALREADY_CLOSED", "message": "loan is already closed", "timestamp": "2026-11-30T10:06:24.547942286Z"}` |
| 422 | ALL_COPIES_ALREADY_AVAILABLE | Số bản còn đã bằng tổng số | `POST /api/v1/admin/loans/1b7160a4-1a30-456a-be5c-a9217cfc32bf/return` | token ADMIN | `{"status": 422, "code": "ALL_COPIES_ALREADY_AVAILABLE", "message": "all copies are already available", "timestamp": "2026-11-30T10:06:24.531394726Z"}` |

### POST `/api/v1/admin/loans/{loanId}/reject-return`

Từ chối yêu cầu trả sách

| HTTP | Mã lỗi | Tình huống | Request đã gọi | Xác thực | Phản hồi (rút gọn) |
|---|---|---|---|---|---|
| 200 | — | Từ chối yêu cầu trả | `POST /api/v1/admin/loans/1b7160a4-1a30-456a-be5c-a9217cfc32bf/reject-return` | token ADMIN | `{"id": "1b7160a4-1a30-456a-be5c-a9217cfc32bf", "bookId": "62d0a4f9-75de-46d6-ad27-46ed7c54e102", "bookTitle": "Kiến trúc SOA 73a921 (tái bản)", "userI…` |
| 400 | SpringError | loanId không phải UUID | `POST /api/v1/admin/loans/abc/reject-return` | token ADMIN | `{"timestamp": "2026-11-30T10:06:25.244Z", "status": 400, "error": "Bad Request", "path": "/api/v1/admin/loans/abc/reject-return"}` |
| 401 | UNAUTHORIZED | Không gửi token | `POST /api/v1/admin/loans/1b7160a4-1a30-456a-be5c-a9217cfc32bf/reject-return` | không gửi token | `{"status": 401, "code": "UNAUTHORIZED", "message": "not authenticated or invalid token", "timestamp": "2026-11-30T10:06:25.237749497Z"}` |
| 403 | ACCOUNT_DISABLED | Tài khoản đã bị khóa | `POST /api/v1/admin/loans/1b7160a4-1a30-456a-be5c-a9217cfc32bf/reject-return` | token tài khoản bị khóa | `{"status": 403, "code": "ACCOUNT_DISABLED", "message": "account is disabled", "timestamp": "2026-11-30T10:06:25.239429064Z"}` |
| 403 | FORBIDDEN | Token không có quyền ADMIN | `POST /api/v1/admin/loans/1b7160a4-1a30-456a-be5c-a9217cfc32bf/reject-return` | token bạn đọc | `{"status": 403, "code": "FORBIDDEN", "message": "access denied", "timestamp": "2026-11-30T10:06:25.241549583Z"}` |
| 404 | LOAN_NOT_FOUND | Lượt mượn không tồn tại | `POST /api/v1/admin/loans/00000000-0000-0000-0000-000000000000/reject-return` | token ADMIN | `{"status": 404, "code": "LOAN_NOT_FOUND", "message": "Loan not found: 00000000-0000-0000-0000-000000000000", "timestamp": "2026-11-30T10:06:24.5886868…` |
| 409 | LOAN_NOT_PENDING_RETURN | Lượt mượn không chờ trả | `POST /api/v1/admin/loans/1b7160a4-1a30-456a-be5c-a9217cfc32bf/reject-return` | token ADMIN | `{"status": 409, "code": "LOAN_NOT_PENDING_RETURN", "message": "only pending-return loans can be rejected", "timestamp": "2026-11-30T10:06:24.522279355…` |

### POST `/api/v1/admin/loans/{loanId}/lost`

Đánh dấu mất sách

| HTTP | Mã lỗi | Tình huống | Request đã gọi | Xác thực | Phản hồi (rút gọn) |
|---|---|---|---|---|---|
| 200 | — | Báo mất sách | `POST /api/v1/admin/loans/da075356-9fb5-4c63-90a8-82ca353f04eb/lost` | token ADMIN | `{"id": "da075356-9fb5-4c63-90a8-82ca353f04eb", "bookId": "62d0a4f9-75de-46d6-ad27-46ed7c54e102", "bookTitle": "Kiến trúc SOA 73a921 (tái bản)", "userI…` |
| 400 | SpringError | loanId không phải UUID | `POST /api/v1/admin/loans/abc/lost` | token ADMIN | `{"timestamp": "2026-11-30T10:06:25.252Z", "status": 400, "error": "Bad Request", "path": "/api/v1/admin/loans/abc/lost"}` |
| 401 | UNAUTHORIZED | Không gửi token | `POST /api/v1/admin/loans/1b7160a4-1a30-456a-be5c-a9217cfc32bf/lost` | không gửi token | `{"status": 401, "code": "UNAUTHORIZED", "message": "not authenticated or invalid token", "timestamp": "2026-11-30T10:06:25.246130673Z"}` |
| 403 | ACCOUNT_DISABLED | Tài khoản đã bị khóa | `POST /api/v1/admin/loans/1b7160a4-1a30-456a-be5c-a9217cfc32bf/lost` | token tài khoản bị khóa | `{"status": 403, "code": "ACCOUNT_DISABLED", "message": "account is disabled", "timestamp": "2026-11-30T10:06:25.248297820Z"}` |
| 403 | FORBIDDEN | Token không có quyền ADMIN | `POST /api/v1/admin/loans/1b7160a4-1a30-456a-be5c-a9217cfc32bf/lost` | token bạn đọc | `{"status": 403, "code": "FORBIDDEN", "message": "access denied", "timestamp": "2026-11-30T10:06:25.250259385Z"}` |
| 404 | LOAN_NOT_FOUND | Lượt mượn không tồn tại | `POST /api/v1/admin/loans/00000000-0000-0000-0000-000000000000/lost` | token ADMIN | `{"status": 404, "code": "LOAN_NOT_FOUND", "message": "Loan not found: 00000000-0000-0000-0000-000000000000", "timestamp": "2026-11-30T10:06:24.5910913…` |
| 409 | LOAN_ALREADY_CLOSED | Lượt mượn đã đóng | `POST /api/v1/admin/loans/1b7160a4-1a30-456a-be5c-a9217cfc32bf/lost` | token ADMIN | `{"status": 409, "code": "LOAN_ALREADY_CLOSED", "message": "loan is already closed", "timestamp": "2026-11-30T10:06:24.550575035Z"}` |
| 422 | NO_BORROWED_COPY | Không còn bản đang mượn để trừ | `POST /api/v1/admin/loans/1b7160a4-1a30-456a-be5c-a9217cfc32bf/lost` | token ADMIN | `{"status": 422, "code": "NO_BORROWED_COPY", "message": "no borrowed copy exists to write off", "timestamp": "2026-11-30T10:06:24.534868694Z"}` |

### POST `/api/v1/admin/loans/{loanId}/recover`

Thu hồi sách báo mất

| HTTP | Mã lỗi | Tình huống | Request đã gọi | Xác thực | Phản hồi (rút gọn) |
|---|---|---|---|---|---|
| 200 | — | Tìm lại được sách | `POST /api/v1/admin/loans/da075356-9fb5-4c63-90a8-82ca353f04eb/recover` | token ADMIN | `{"id": "da075356-9fb5-4c63-90a8-82ca353f04eb", "bookId": "62d0a4f9-75de-46d6-ad27-46ed7c54e102", "bookTitle": "Kiến trúc SOA 73a921 (tái bản)", "userI…` |
| 400 | SpringError | loanId không phải UUID | `POST /api/v1/admin/loans/abc/recover` | token ADMIN | `{"timestamp": "2026-11-30T10:06:25.259Z", "status": 400, "error": "Bad Request", "path": "/api/v1/admin/loans/abc/recover"}` |
| 401 | UNAUTHORIZED | Không gửi token | `POST /api/v1/admin/loans/1b7160a4-1a30-456a-be5c-a9217cfc32bf/recover` | không gửi token | `{"status": 401, "code": "UNAUTHORIZED", "message": "not authenticated or invalid token", "timestamp": "2026-11-30T10:06:25.253800732Z"}` |
| 403 | ACCOUNT_DISABLED | Tài khoản đã bị khóa | `POST /api/v1/admin/loans/1b7160a4-1a30-456a-be5c-a9217cfc32bf/recover` | token tài khoản bị khóa | `{"status": 403, "code": "ACCOUNT_DISABLED", "message": "account is disabled", "timestamp": "2026-11-30T10:06:25.255853323Z"}` |
| 403 | FORBIDDEN | Token không có quyền ADMIN | `POST /api/v1/admin/loans/1b7160a4-1a30-456a-be5c-a9217cfc32bf/recover` | token bạn đọc | `{"status": 403, "code": "FORBIDDEN", "message": "access denied", "timestamp": "2026-11-30T10:06:25.257332276Z"}` |
| 404 | LOAN_NOT_FOUND | Lượt mượn không tồn tại | `POST /api/v1/admin/loans/00000000-0000-0000-0000-000000000000/recover` | token ADMIN | `{"status": 404, "code": "LOAN_NOT_FOUND", "message": "Loan not found: 00000000-0000-0000-0000-000000000000", "timestamp": "2026-11-30T10:06:24.5939940…` |
| 409 | LOAN_NOT_LOST | Lượt mượn không ở trạng thái mất | `POST /api/v1/admin/loans/da075356-9fb5-4c63-90a8-82ca353f04eb/recover` | token ADMIN | `{"status": 409, "code": "LOAN_NOT_LOST", "message": "only lost loans can be recovered", "timestamp": "2026-11-30T10:06:24.583839977Z"}` |

### POST `/api/v1/admin/loans/mark-overdue`

Đánh dấu các lượt mượn quá hạn

| HTTP | Mã lỗi | Tình huống | Request đã gọi | Xác thực | Phản hồi (rút gọn) |
|---|---|---|---|---|---|
| 200 | — | Có một lượt quá hạn | `POST /api/v1/admin/loans/mark-overdue` | token ADMIN | `{"updated": 1}` |
| 401 | UNAUTHORIZED | Không gửi token | `POST /api/v1/admin/loans/mark-overdue` | không gửi token | `{"status": 401, "code": "UNAUTHORIZED", "message": "not authenticated or invalid token", "timestamp": "2026-11-30T10:06:25.260473203Z"}` |
| 403 | ACCOUNT_DISABLED | Tài khoản đã bị khóa | `POST /api/v1/admin/loans/mark-overdue` | token tài khoản bị khóa | `{"status": 403, "code": "ACCOUNT_DISABLED", "message": "account is disabled", "timestamp": "2026-11-30T10:06:25.262492028Z"}` |
| 403 | FORBIDDEN | Token không có quyền ADMIN | `POST /api/v1/admin/loans/mark-overdue` | token bạn đọc | `{"status": 403, "code": "FORBIDDEN", "message": "access denied", "timestamp": "2026-11-30T10:06:25.264346662Z"}` |

### GET `/api/v1/admin/users/{userId}/loans`

Lịch sử mượn của một người dùng

| HTTP | Mã lỗi | Tình huống | Request đã gọi | Xác thực | Phản hồi (rút gọn) |
|---|---|---|---|---|---|
| 200 | — | Lịch sử mượn | `GET /api/v1/admin/users/8a52dd6a-2fcf-4407-90b9-dbbe5d3d1a5f/loans` | token ADMIN | `{"content": [{"id": "1b7160a4-1a30-456a-be5c-a9217cfc32bf", "bookId": "62d0a4f9-75de-46d6-ad27-46ed7c54e102", "bookTitle": "Kiến trúc SOA 73a921 (tái …` |
| 400 | SpringError | userId không phải UUID | `GET /api/v1/admin/users/abc/loans` | token ADMIN | `{"timestamp": "2026-11-30T10:06:25.271Z", "status": 400, "error": "Bad Request", "path": "/api/v1/admin/users/abc/loans"}` |
| 401 | UNAUTHORIZED | Không gửi token | `GET /api/v1/admin/users/8a52dd6a-2fcf-4407-90b9-dbbe5d3d1a5f/loans` | không gửi token | `{"status": 401, "code": "UNAUTHORIZED", "message": "not authenticated or invalid token", "timestamp": "2026-11-30T10:06:25.265208675Z"}` |
| 403 | ACCOUNT_DISABLED | Tài khoản đã bị khóa | `GET /api/v1/admin/users/8a52dd6a-2fcf-4407-90b9-dbbe5d3d1a5f/loans` | token tài khoản bị khóa | `{"status": 403, "code": "ACCOUNT_DISABLED", "message": "account is disabled", "timestamp": "2026-11-30T10:06:25.267138731Z"}` |
| 403 | FORBIDDEN | Token không có quyền ADMIN | `GET /api/v1/admin/users/8a52dd6a-2fcf-4407-90b9-dbbe5d3d1a5f/loans` | token bạn đọc | `{"status": 403, "code": "FORBIDDEN", "message": "access denied", "timestamp": "2026-11-30T10:06:25.268674106Z"}` |

## Quản trị — Người dùng

### GET `/api/v1/admin/users`

Tìm kiếm người dùng (lọc trạng thái, vai trò)

| HTTP | Mã lỗi | Tình huống | Request đã gọi | Xác thực | Phản hồi (rút gọn) |
|---|---|---|---|---|---|
| 200 | — | Tìm bạn đọc | `GET /api/v1/admin/users?q=73a921&role=USER` | token ADMIN | `{"content": [{"id": "b9d10946-cae2-4245-b96e-335c2b2509c0", "email": "nomail-73a921@example.com", "fullName": "Người dùng nomail", "role": "USER", "st…` |
| 400 | SpringError | status không hợp lệ | `GET /api/v1/admin/users?status=abc` | token ADMIN | `{"timestamp": "2026-11-30T10:06:25.277Z", "status": 400, "error": "Bad Request", "path": "/api/v1/admin/users"}` |
| 401 | UNAUTHORIZED | Không gửi token | `GET /api/v1/admin/users` | không gửi token | `{"status": 401, "code": "UNAUTHORIZED", "message": "not authenticated or invalid token", "timestamp": "2026-11-30T10:06:25.272068816Z"}` |
| 403 | ACCOUNT_DISABLED | Tài khoản đã bị khóa | `GET /api/v1/admin/users` | token tài khoản bị khóa | `{"status": 403, "code": "ACCOUNT_DISABLED", "message": "account is disabled", "timestamp": "2026-11-30T10:06:25.273477335Z"}` |
| 403 | FORBIDDEN | Token không có quyền ADMIN | `GET /api/v1/admin/users` | token bạn đọc | `{"status": 403, "code": "FORBIDDEN", "message": "access denied", "timestamp": "2026-11-30T10:06:25.274843791Z"}` |

### GET `/api/v1/admin/users/{userId}`

Chi tiết người dùng

| HTTP | Mã lỗi | Tình huống | Request đã gọi | Xác thực | Phản hồi (rút gọn) |
|---|---|---|---|---|---|
| 200 | — | Người dùng tồn tại | `GET /api/v1/admin/users/8a52dd6a-2fcf-4407-90b9-dbbe5d3d1a5f` | token ADMIN | `{"id": "8a52dd6a-2fcf-4407-90b9-dbbe5d3d1a5f", "email": "reader-73a921@example.com", "fullName": "Nguyễn Văn Đọc", "role": "USER", "status": "ACTIVE",…` |
| 400 | SpringError | userId không phải UUID | `GET /api/v1/admin/users/abc` | token ADMIN | `{"timestamp": "2026-11-30T10:06:25.283Z", "status": 400, "error": "Bad Request", "path": "/api/v1/admin/users/abc"}` |
| 401 | UNAUTHORIZED | Không gửi token | `GET /api/v1/admin/users/8a52dd6a-2fcf-4407-90b9-dbbe5d3d1a5f` | không gửi token | `{"status": 401, "code": "UNAUTHORIZED", "message": "not authenticated or invalid token", "timestamp": "2026-11-30T10:06:25.278085649Z"}` |
| 403 | ACCOUNT_DISABLED | Tài khoản đã bị khóa | `GET /api/v1/admin/users/8a52dd6a-2fcf-4407-90b9-dbbe5d3d1a5f` | token tài khoản bị khóa | `{"status": 403, "code": "ACCOUNT_DISABLED", "message": "account is disabled", "timestamp": "2026-11-30T10:06:25.279649283Z"}` |
| 403 | FORBIDDEN | Token không có quyền ADMIN | `GET /api/v1/admin/users/8a52dd6a-2fcf-4407-90b9-dbbe5d3d1a5f` | token bạn đọc | `{"status": 403, "code": "FORBIDDEN", "message": "access denied", "timestamp": "2026-11-30T10:06:25.281556205Z"}` |
| 404 | USER_NOT_FOUND | Người dùng không tồn tại | `GET /api/v1/admin/users/00000000-0000-0000-0000-000000000000` | token ADMIN | `{"status": 404, "code": "USER_NOT_FOUND", "message": "user not found", "timestamp": "2026-11-30T10:06:24.876963648Z"}` |

### POST `/api/v1/admin/users/{userId}/suspend`

Khóa tài khoản

| HTTP | Mã lỗi | Tình huống | Request đã gọi | Xác thực | Phản hồi (rút gọn) |
|---|---|---|---|---|---|
| 200 | — | Khóa tài khoản | `POST /api/v1/admin/users/c6522e10-ccbf-4b6d-9eec-09f68f1a7a63/suspend` | token ADMIN | `{"id": "c6522e10-ccbf-4b6d-9eec-09f68f1a7a63", "email": "banned-73a921@example.com", "fullName": "Người dùng banned", "role": "USER", "status": "SUSPE…` |
| 400 | SpringError | userId không phải UUID | `POST /api/v1/admin/users/abc/suspend` | token ADMIN | `{"timestamp": "2026-11-30T10:06:25.289Z", "status": 400, "error": "Bad Request", "path": "/api/v1/admin/users/abc/suspend"}` |
| 401 | UNAUTHORIZED | Không gửi token | `POST /api/v1/admin/users/8a52dd6a-2fcf-4407-90b9-dbbe5d3d1a5f/suspend` | không gửi token | `{"status": 401, "code": "UNAUTHORIZED", "message": "not authenticated or invalid token", "timestamp": "2026-11-30T10:06:25.284456102Z"}` |
| 403 | ACCOUNT_DISABLED | Tài khoản đã bị khóa | `POST /api/v1/admin/users/8a52dd6a-2fcf-4407-90b9-dbbe5d3d1a5f/suspend` | token tài khoản bị khóa | `{"status": 403, "code": "ACCOUNT_DISABLED", "message": "account is disabled", "timestamp": "2026-11-30T10:06:25.286068743Z"}` |
| 403 | FORBIDDEN | Token không có quyền ADMIN | `POST /api/v1/admin/users/8a52dd6a-2fcf-4407-90b9-dbbe5d3d1a5f/suspend` | token bạn đọc | `{"status": 403, "code": "FORBIDDEN", "message": "access denied", "timestamp": "2026-11-30T10:06:25.287590400Z"}` |
| 404 | USER_NOT_FOUND | Người dùng không tồn tại | `POST /api/v1/admin/users/00000000-0000-0000-0000-000000000000/suspend` | token ADMIN | `{"status": 404, "code": "USER_NOT_FOUND", "message": "user not found", "timestamp": "2026-11-30T10:06:24.970310831Z"}` |
| 422 | CANNOT_SUSPEND_LAST_ACTIVE_ADMIN | ⚠ chưa tái hiện được | — | — | — |
| 422 | CANNOT_SUSPEND_SELF | Tự khóa chính mình | `POST /api/v1/admin/users/9121d6ae-b047-474e-b43e-8b05e0a8337b/suspend` | token ADMIN | `{"status": 422, "code": "CANNOT_SUSPEND_SELF", "message": "admins cannot suspend their own account", "timestamp": "2026-11-30T10:06:24.879454869Z"}` |

### POST `/api/v1/admin/users/{userId}/reactivate`

Mở khóa tài khoản

| HTTP | Mã lỗi | Tình huống | Request đã gọi | Xác thực | Phản hồi (rút gọn) |
|---|---|---|---|---|---|
| 200 | — | Mở khóa | `POST /api/v1/admin/users/ab73f26d-d360-403a-b2d8-4fa19c83d9ee/reactivate` | token ADMIN | `{"id": "ab73f26d-d360-403a-b2d8-4fa19c83d9ee", "email": "second-73a921@example.com", "fullName": "Người dùng second", "role": "USER", "status": "ACTIV…` |
| 400 | SpringError | userId không phải UUID | `POST /api/v1/admin/users/abc/reactivate` | token ADMIN | `{"timestamp": "2026-11-30T10:06:25.296Z", "status": 400, "error": "Bad Request", "path": "/api/v1/admin/users/abc/reactivate"}` |
| 401 | UNAUTHORIZED | Không gửi token | `POST /api/v1/admin/users/8a52dd6a-2fcf-4407-90b9-dbbe5d3d1a5f/reactivate` | không gửi token | `{"status": 401, "code": "UNAUTHORIZED", "message": "not authenticated or invalid token", "timestamp": "2026-11-30T10:06:25.290387780Z"}` |
| 403 | ACCOUNT_DISABLED | Tài khoản đã bị khóa | `POST /api/v1/admin/users/8a52dd6a-2fcf-4407-90b9-dbbe5d3d1a5f/reactivate` | token tài khoản bị khóa | `{"status": 403, "code": "ACCOUNT_DISABLED", "message": "account is disabled", "timestamp": "2026-11-30T10:06:25.292005300Z"}` |
| 403 | FORBIDDEN | Token không có quyền ADMIN | `POST /api/v1/admin/users/8a52dd6a-2fcf-4407-90b9-dbbe5d3d1a5f/reactivate` | token bạn đọc | `{"status": 403, "code": "FORBIDDEN", "message": "access denied", "timestamp": "2026-11-30T10:06:25.293838754Z"}` |
| 404 | USER_NOT_FOUND | Người dùng không tồn tại | `POST /api/v1/admin/users/00000000-0000-0000-0000-000000000000/reactivate` | token ADMIN | `{"status": 404, "code": "USER_NOT_FOUND", "message": "user not found", "timestamp": "2026-11-30T10:06:24.974367480Z"}` |

### POST `/api/v1/admin/users/{userId}/promote`

Cấp quyền admin

| HTTP | Mã lỗi | Tình huống | Request đã gọi | Xác thực | Phản hồi (rút gọn) |
|---|---|---|---|---|---|
| 200 | — | Cấp quyền admin | `POST /api/v1/admin/users/ab73f26d-d360-403a-b2d8-4fa19c83d9ee/promote` | token ADMIN | `{"id": "ab73f26d-d360-403a-b2d8-4fa19c83d9ee", "email": "second-73a921@example.com", "fullName": "Người dùng second", "role": "ADMIN", "status": "ACTI…` |
| 400 | SpringError | userId không phải UUID | `POST /api/v1/admin/users/abc/promote` | token ADMIN | `{"timestamp": "2026-11-30T10:06:25.301Z", "status": 400, "error": "Bad Request", "path": "/api/v1/admin/users/abc/promote"}` |
| 401 | UNAUTHORIZED | Không gửi token | `POST /api/v1/admin/users/8a52dd6a-2fcf-4407-90b9-dbbe5d3d1a5f/promote` | không gửi token | `{"status": 401, "code": "UNAUTHORIZED", "message": "not authenticated or invalid token", "timestamp": "2026-11-30T10:06:25.296960377Z"}` |
| 403 | ACCOUNT_DISABLED | Tài khoản đã bị khóa | `POST /api/v1/admin/users/8a52dd6a-2fcf-4407-90b9-dbbe5d3d1a5f/promote` | token tài khoản bị khóa | `{"status": 403, "code": "ACCOUNT_DISABLED", "message": "account is disabled", "timestamp": "2026-11-30T10:06:25.298357989Z"}` |
| 403 | FORBIDDEN | Token không có quyền ADMIN | `POST /api/v1/admin/users/8a52dd6a-2fcf-4407-90b9-dbbe5d3d1a5f/promote` | token bạn đọc | `{"status": 403, "code": "FORBIDDEN", "message": "access denied", "timestamp": "2026-11-30T10:06:25.299756750Z"}` |
| 404 | USER_NOT_FOUND | Người dùng không tồn tại | `POST /api/v1/admin/users/00000000-0000-0000-0000-000000000000/promote` | token ADMIN | `{"status": 404, "code": "USER_NOT_FOUND", "message": "user not found", "timestamp": "2026-11-30T10:06:24.978964603Z"}` |

### POST `/api/v1/admin/users/{userId}/demote`

Hạ quyền admin

| HTTP | Mã lỗi | Tình huống | Request đã gọi | Xác thực | Phản hồi (rút gọn) |
|---|---|---|---|---|---|
| 200 | — | Hạ quyền admin | `POST /api/v1/admin/users/ab73f26d-d360-403a-b2d8-4fa19c83d9ee/demote` | token ADMIN | `{"id": "ab73f26d-d360-403a-b2d8-4fa19c83d9ee", "email": "second-73a921@example.com", "fullName": "Người dùng second", "role": "USER", "status": "ACTIV…` |
| 400 | SpringError | userId không phải UUID | `POST /api/v1/admin/users/abc/demote` | token ADMIN | `{"timestamp": "2026-11-30T10:06:25.308Z", "status": 400, "error": "Bad Request", "path": "/api/v1/admin/users/abc/demote"}` |
| 401 | UNAUTHORIZED | Không gửi token | `POST /api/v1/admin/users/8a52dd6a-2fcf-4407-90b9-dbbe5d3d1a5f/demote` | không gửi token | `{"status": 401, "code": "UNAUTHORIZED", "message": "not authenticated or invalid token", "timestamp": "2026-11-30T10:06:25.302802964Z"}` |
| 403 | ACCOUNT_DISABLED | Tài khoản đã bị khóa | `POST /api/v1/admin/users/8a52dd6a-2fcf-4407-90b9-dbbe5d3d1a5f/demote` | token tài khoản bị khóa | `{"status": 403, "code": "ACCOUNT_DISABLED", "message": "account is disabled", "timestamp": "2026-11-30T10:06:25.304219614Z"}` |
| 403 | FORBIDDEN | Token không có quyền ADMIN | `POST /api/v1/admin/users/8a52dd6a-2fcf-4407-90b9-dbbe5d3d1a5f/demote` | token bạn đọc | `{"status": 403, "code": "FORBIDDEN", "message": "access denied", "timestamp": "2026-11-30T10:06:25.305601737Z"}` |
| 404 | USER_NOT_FOUND | Người dùng không tồn tại | `POST /api/v1/admin/users/00000000-0000-0000-0000-000000000000/demote` | token ADMIN | `{"status": 404, "code": "USER_NOT_FOUND", "message": "user not found", "timestamp": "2026-11-30T10:06:24.985850411Z"}` |
| 422 | CANNOT_DEMOTE_LAST_ACTIVE_ADMIN | ⚠ chưa tái hiện được | — | — | — |
| 422 | CANNOT_DEMOTE_SELF | Tự hạ quyền chính mình | `POST /api/v1/admin/users/9121d6ae-b047-474e-b43e-8b05e0a8337b/demote` | token ADMIN | `{"status": 422, "code": "CANNOT_DEMOTE_SELF", "message": "admins cannot demote their own account", "timestamp": "2026-11-30T10:06:24.881464512Z"}` |

## Quản trị — Thống kê

### GET `/api/v1/admin/stats/overview`

Số liệu tổng quan bảng điều khiển

| HTTP | Mã lỗi | Tình huống | Request đã gọi | Xác thực | Phản hồi (rút gọn) |
|---|---|---|---|---|---|
| 200 | — | Số liệu tổng quan | `GET /api/v1/admin/stats/overview` | token ADMIN | `{"totalUsers": 23, "totalAdmins": 3, "activeBooks": 6, "totalCopies": 18, "availableCopies": 15, "loansByStatus": {"ACTIVE": 0, "PENDING_RETURN": 0, "…` |
| 401 | UNAUTHORIZED | Không gửi token | `GET /api/v1/admin/stats/overview` | không gửi token | `{"status": 401, "code": "UNAUTHORIZED", "message": "not authenticated or invalid token", "timestamp": "2026-11-30T10:06:25.309371916Z"}` |
| 403 | ACCOUNT_DISABLED | Tài khoản đã bị khóa | `GET /api/v1/admin/stats/overview` | token tài khoản bị khóa | `{"status": 403, "code": "ACCOUNT_DISABLED", "message": "account is disabled", "timestamp": "2026-11-30T10:06:25.311294401Z"}` |
| 403 | FORBIDDEN | Token không có quyền ADMIN | `GET /api/v1/admin/stats/overview` | token bạn đọc | `{"status": 403, "code": "FORBIDDEN", "message": "access denied", "timestamp": "2026-11-30T10:06:25.312899903Z"}` |

## Quản trị — Canary

### GET `/api/v1/admin/canary-tokens`

Danh sách canary token (lọc, phân trang)

| HTTP | Mã lỗi | Tình huống | Request đã gọi | Xác thực | Phản hồi (rút gọn) |
|---|---|---|---|---|---|
| 200 | — | Lọc token còn hạn của sách | `GET /api/v1/admin/canary-tokens?status=ACTIVE&bookId=62d0a4f9-75de-46d6-ad27-46ed7c54e102` | token ADMIN | `{"content": [{"id": "6ff2db79-d4ae-42a9-b161-7cd07aa2ec42", "tokenPrefix": "cnr_S6vKKQ", "book": {"id": "62d0a4f9-75de-46d6-ad27-46ed7c54e102", "title…` |
| 400 | SpringError | bookId không hợp lệ | `GET /api/v1/admin/canary-tokens?bookId=abc` | token ADMIN | `{"timestamp": "2026-11-30T10:06:25.318Z", "status": 400, "error": "Bad Request", "path": "/api/v1/admin/canary-tokens"}` |
| 401 | UNAUTHORIZED | Không gửi token | `GET /api/v1/admin/canary-tokens` | không gửi token | `{"status": 401, "code": "UNAUTHORIZED", "message": "not authenticated or invalid token", "timestamp": "2026-11-30T10:06:25.313680172Z"}` |
| 403 | ACCOUNT_DISABLED | Tài khoản đã bị khóa | `GET /api/v1/admin/canary-tokens` | token tài khoản bị khóa | `{"status": 403, "code": "ACCOUNT_DISABLED", "message": "account is disabled", "timestamp": "2026-11-30T10:06:25.315135903Z"}` |
| 403 | FORBIDDEN | Token không có quyền ADMIN | `GET /api/v1/admin/canary-tokens` | token bạn đọc | `{"status": 403, "code": "FORBIDDEN", "message": "access denied", "timestamp": "2026-11-30T10:06:25.316669615Z"}` |

### GET `/api/v1/admin/canary-tokens/groups`

Token gom nhóm theo người đọc và sách

| HTTP | Mã lỗi | Tình huống | Request đã gọi | Xác thực | Phản hồi (rút gọn) |
|---|---|---|---|---|---|
| 200 | — | Gom theo người đọc và sách | `GET /api/v1/admin/canary-tokens/groups` | token ADMIN | `{"content": [{"book": {"id": "5032c3ca-88ef-4038-9406-a79967e37929", "title": "Kiến trúc SOA b06fc3 (tái bản)"}, "user": {"id": "1540095e-0e29-4f4b-88…` |
| 400 | SpringError | bookId không hợp lệ | `GET /api/v1/admin/canary-tokens/groups?bookId=abc` | token ADMIN | `{"timestamp": "2026-11-30T10:06:25.325Z", "status": 400, "error": "Bad Request", "path": "/api/v1/admin/canary-tokens/groups"}` |
| 401 | UNAUTHORIZED | Không gửi token | `GET /api/v1/admin/canary-tokens/groups` | không gửi token | `{"status": 401, "code": "UNAUTHORIZED", "message": "not authenticated or invalid token", "timestamp": "2026-11-30T10:06:25.319769093Z"}` |
| 403 | ACCOUNT_DISABLED | Tài khoản đã bị khóa | `GET /api/v1/admin/canary-tokens/groups` | token tài khoản bị khóa | `{"status": 403, "code": "ACCOUNT_DISABLED", "message": "account is disabled", "timestamp": "2026-11-30T10:06:25.321435280Z"}` |
| 403 | FORBIDDEN | Token không có quyền ADMIN | `GET /api/v1/admin/canary-tokens/groups` | token bạn đọc | `{"status": 403, "code": "FORBIDDEN", "message": "access denied", "timestamp": "2026-11-30T10:06:25.323411640Z"}` |

### GET `/api/v1/admin/canary-tokens/{tokenId}`

Chi tiết canary token và cờ rủi ro

| HTTP | Mã lỗi | Tình huống | Request đã gọi | Xác thực | Phản hồi (rút gọn) |
|---|---|---|---|---|---|
| 200 | — | Token tồn tại | `GET /api/v1/admin/canary-tokens/6ff2db79-d4ae-42a9-b161-7cd07aa2ec42` | token ADMIN | `{"summary": {"id": "6ff2db79-d4ae-42a9-b161-7cd07aa2ec42", "tokenPrefix": "cnr_S6vKKQ", "book": {"id": "62d0a4f9-75de-46d6-ad27-46ed7c54e102", "title"…` |
| 400 | SpringError | tokenId không phải UUID | `GET /api/v1/admin/canary-tokens/abc` | token ADMIN | `{"timestamp": "2026-11-30T10:06:25.331Z", "status": 400, "error": "Bad Request", "path": "/api/v1/admin/canary-tokens/abc"}` |
| 401 | UNAUTHORIZED | Không gửi token | `GET /api/v1/admin/canary-tokens/6ff2db79-d4ae-42a9-b161-7cd07aa2ec42` | không gửi token | `{"status": 401, "code": "UNAUTHORIZED", "message": "not authenticated or invalid token", "timestamp": "2026-11-30T10:06:25.326701944Z"}` |
| 403 | ACCOUNT_DISABLED | Tài khoản đã bị khóa | `GET /api/v1/admin/canary-tokens/6ff2db79-d4ae-42a9-b161-7cd07aa2ec42` | token tài khoản bị khóa | `{"status": 403, "code": "ACCOUNT_DISABLED", "message": "account is disabled", "timestamp": "2026-11-30T10:06:25.328341847Z"}` |
| 403 | FORBIDDEN | Token không có quyền ADMIN | `GET /api/v1/admin/canary-tokens/6ff2db79-d4ae-42a9-b161-7cd07aa2ec42` | token bạn đọc | `{"status": 403, "code": "FORBIDDEN", "message": "access denied", "timestamp": "2026-11-30T10:06:25.329791404Z"}` |
| 404 | CANARY_TOKEN_NOT_FOUND | Token không tồn tại | `GET /api/v1/admin/canary-tokens/00000000-0000-0000-0000-000000000000` | token ADMIN | `{"status": 404, "code": "CANARY_TOKEN_NOT_FOUND", "message": "reading link not found", "timestamp": "2026-11-30T10:06:23.718187278Z"}` |

### GET `/api/v1/admin/canary-tokens/{tokenId}/accesses`

Lịch sử truy cập của token

| HTTP | Mã lỗi | Tình huống | Request đã gọi | Xác thực | Phản hồi (rút gọn) |
|---|---|---|---|---|---|
| 200 | — | Token đã được đọc | `GET /api/v1/admin/canary-tokens/6ff2db79-d4ae-42a9-b161-7cd07aa2ec42/accesses` | token ADMIN | `{"content": [{"id": 256, "accessedAt": "2026-11-30T10:06:23.662967Z", "ipHash": "ce7099dac5b4b73bb777dc8f53fd2b5a72e8bfc3c889c051ebed77c51e935b9a", "u…` |
| 400 | SpringError | tokenId không phải UUID | `GET /api/v1/admin/canary-tokens/abc/accesses` | token ADMIN | `{"timestamp": "2026-11-30T10:06:25.337Z", "status": 400, "error": "Bad Request", "path": "/api/v1/admin/canary-tokens/abc/accesses"}` |
| 401 | UNAUTHORIZED | Không gửi token | `GET /api/v1/admin/canary-tokens/6ff2db79-d4ae-42a9-b161-7cd07aa2ec42/accesses` | không gửi token | `{"status": 401, "code": "UNAUTHORIZED", "message": "not authenticated or invalid token", "timestamp": "2026-11-30T10:06:25.332565654Z"}` |
| 403 | ACCOUNT_DISABLED | Tài khoản đã bị khóa | `GET /api/v1/admin/canary-tokens/6ff2db79-d4ae-42a9-b161-7cd07aa2ec42/accesses` | token tài khoản bị khóa | `{"status": 403, "code": "ACCOUNT_DISABLED", "message": "account is disabled", "timestamp": "2026-11-30T10:06:25.334138910Z"}` |
| 403 | FORBIDDEN | Token không có quyền ADMIN | `GET /api/v1/admin/canary-tokens/6ff2db79-d4ae-42a9-b161-7cd07aa2ec42/accesses` | token bạn đọc | `{"status": 403, "code": "FORBIDDEN", "message": "access denied", "timestamp": "2026-11-30T10:06:25.335648170Z"}` |
| 404 | CANARY_TOKEN_NOT_FOUND | Token không tồn tại | `GET /api/v1/admin/canary-tokens/00000000-0000-0000-0000-000000000000/accesses` | token ADMIN | `{"status": 404, "code": "CANARY_TOKEN_NOT_FOUND", "message": "reading link not found", "timestamp": "2026-11-30T10:06:23.721424544Z"}` |

### GET `/api/v1/admin/canary-tokens/{tokenId}/events`

Dòng thời gian sự kiện đọc của token

| HTTP | Mã lỗi | Tình huống | Request đã gọi | Xác thực | Phản hồi (rút gọn) |
|---|---|---|---|---|---|
| 200 | — | Token có sự kiện | `GET /api/v1/admin/canary-tokens/6ff2db79-d4ae-42a9-b161-7cd07aa2ec42/events` | token ADMIN | `{"content": [{"id": 3, "occurredAt": "2026-11-30T10:06:23.669966Z", "event": "OPEN", "detail": "mở trình đọc", "ipAddress": "127.0.0.1"}], "empty": fa…` |
| 400 | SpringError | tokenId không phải UUID | `GET /api/v1/admin/canary-tokens/abc/events` | token ADMIN | `{"timestamp": "2026-11-30T10:06:25.344Z", "status": 400, "error": "Bad Request", "path": "/api/v1/admin/canary-tokens/abc/events"}` |
| 401 | UNAUTHORIZED | Không gửi token | `GET /api/v1/admin/canary-tokens/6ff2db79-d4ae-42a9-b161-7cd07aa2ec42/events` | không gửi token | `{"status": 401, "code": "UNAUTHORIZED", "message": "not authenticated or invalid token", "timestamp": "2026-11-30T10:06:25.338628044Z"}` |
| 403 | ACCOUNT_DISABLED | Tài khoản đã bị khóa | `GET /api/v1/admin/canary-tokens/6ff2db79-d4ae-42a9-b161-7cd07aa2ec42/events` | token tài khoản bị khóa | `{"status": 403, "code": "ACCOUNT_DISABLED", "message": "account is disabled", "timestamp": "2026-11-30T10:06:25.340553116Z"}` |
| 403 | FORBIDDEN | Token không có quyền ADMIN | `GET /api/v1/admin/canary-tokens/6ff2db79-d4ae-42a9-b161-7cd07aa2ec42/events` | token bạn đọc | `{"status": 403, "code": "FORBIDDEN", "message": "access denied", "timestamp": "2026-11-30T10:06:25.342205867Z"}` |
| 404 | CANARY_TOKEN_NOT_FOUND | Token không tồn tại | `GET /api/v1/admin/canary-tokens/00000000-0000-0000-0000-000000000000/events` | token ADMIN | `{"status": 404, "code": "CANARY_TOKEN_NOT_FOUND", "message": "reading link not found", "timestamp": "2026-11-30T10:06:23.724221290Z"}` |

### GET `/api/v1/admin/canary-tokens/lookup`

Tra cứu theo token, URL hoặc tiền tố

| HTTP | Mã lỗi | Tình huống | Request đã gọi | Xác thực | Phản hồi (rút gọn) |
|---|---|---|---|---|---|
| 200 | — | Tra theo token đầy đủ | `GET /api/v1/admin/canary-tokens/lookup?value=<canary-token>` | token ADMIN | `{"matched": true, "matchType": "TOKEN", "tokens": [{"id": "6ff2db79-d4ae-42a9-b161-7cd07aa2ec42", "tokenPrefix": "cnr_S6vKKQ", "book": {"id": "62d0a4f…` |
| 400 | SpringError | Thiếu tham số value | `GET /api/v1/admin/canary-tokens/lookup` | token ADMIN | `{"timestamp": "2026-11-30T10:06:23.715Z", "status": 400, "error": "Bad Request", "path": "/api/v1/admin/canary-tokens/lookup"}` |
| 400 | VALIDATION_FAILED | Tiền tố ngắn hơn 6 ký tự | `GET /api/v1/admin/canary-tokens/lookup?value=ab` | token ADMIN | `{"status": 400, "code": "VALIDATION_FAILED", "message": "invalid request data", "timestamp": "2026-11-30T10:06:23.712568455Z"}` |
| 401 | UNAUTHORIZED | Không gửi token | `GET /api/v1/admin/canary-tokens/lookup` | không gửi token | `{"status": 401, "code": "UNAUTHORIZED", "message": "not authenticated or invalid token", "timestamp": "2026-11-30T10:06:25.345523115Z"}` |
| 403 | ACCOUNT_DISABLED | Tài khoản đã bị khóa | `GET /api/v1/admin/canary-tokens/lookup` | token tài khoản bị khóa | `{"status": 403, "code": "ACCOUNT_DISABLED", "message": "account is disabled", "timestamp": "2026-11-30T10:06:25.347377306Z"}` |
| 403 | FORBIDDEN | Token không có quyền ADMIN | `GET /api/v1/admin/canary-tokens/lookup` | token bạn đọc | `{"status": 403, "code": "FORBIDDEN", "message": "access denied", "timestamp": "2026-11-30T10:06:25.349594530Z"}` |

### POST `/api/v1/admin/canary-tokens/{tokenId}/revoke`

Thu hồi một canary token

| HTTP | Mã lỗi | Tình huống | Request đã gọi | Xác thực | Phản hồi (rút gọn) |
|---|---|---|---|---|---|
| 200 | — | Thu hồi token | `POST /api/v1/admin/canary-tokens/6ff2db79-d4ae-42a9-b161-7cd07aa2ec42/revoke` | token ADMIN | `{"summary": {"id": "6ff2db79-d4ae-42a9-b161-7cd07aa2ec42", "tokenPrefix": "cnr_S6vKKQ", "book": {"id": "62d0a4f9-75de-46d6-ad27-46ed7c54e102", "title"…` |
| 400 | SpringError | tokenId không phải UUID | `POST /api/v1/admin/canary-tokens/abc/revoke` | token ADMIN | `{"timestamp": "2026-11-30T10:06:25.357Z", "status": 400, "error": "Bad Request", "path": "/api/v1/admin/canary-tokens/abc/revoke"}` |
| 400 | VALIDATION_FAILED | JSON sai cú pháp | `POST /api/v1/admin/canary-tokens/6ff2db79-d4ae-42a9-b161-7cd07aa2ec42/revoke` | token ADMIN | `{"status": 400, "code": "VALIDATION_FAILED", "message": "invalid request data", "timestamp": "2026-11-30T10:06:25.359794299Z"}` |
| 401 | UNAUTHORIZED | Không gửi token | `POST /api/v1/admin/canary-tokens/6ff2db79-d4ae-42a9-b161-7cd07aa2ec42/revoke` | không gửi token | `{"status": 401, "code": "UNAUTHORIZED", "message": "not authenticated or invalid token", "timestamp": "2026-11-30T10:06:25.350799854Z"}` |
| 403 | ACCOUNT_DISABLED | Tài khoản đã bị khóa | `POST /api/v1/admin/canary-tokens/6ff2db79-d4ae-42a9-b161-7cd07aa2ec42/revoke` | token tài khoản bị khóa | `{"status": 403, "code": "ACCOUNT_DISABLED", "message": "account is disabled", "timestamp": "2026-11-30T10:06:25.352380658Z"}` |
| 403 | FORBIDDEN | Token không có quyền ADMIN | `POST /api/v1/admin/canary-tokens/6ff2db79-d4ae-42a9-b161-7cd07aa2ec42/revoke` | token bạn đọc | `{"status": 403, "code": "FORBIDDEN", "message": "access denied", "timestamp": "2026-11-30T10:06:25.354313179Z"}` |
| 404 | CANARY_TOKEN_NOT_FOUND | Token không tồn tại | `POST /api/v1/admin/canary-tokens/00000000-0000-0000-0000-000000000000/revoke` | token ADMIN | `{"status": 404, "code": "CANARY_TOKEN_NOT_FOUND", "message": "reading link not found", "timestamp": "2026-11-30T10:06:23.727220978Z"}` |

### POST `/api/v1/admin/canary-tokens/revoke-for-user`

Thu hồi mọi token của một người dùng

| HTTP | Mã lỗi | Tình huống | Request đã gọi | Xác thực | Phản hồi (rút gọn) |
|---|---|---|---|---|---|
| 200 | — | Thu hồi mọi token của bạn đọc | `POST /api/v1/admin/canary-tokens/revoke-for-user` | token ADMIN | `{"revoked": 4}` |
| 400 | VALIDATION_FAILED | Thiếu trường bắt buộc | `POST /api/v1/admin/canary-tokens/revoke-for-user` | token ADMIN | `{"status": 400, "code": "VALIDATION_FAILED", "message": "invalid request data", "timestamp": "2026-11-30T10:06:25.366089086Z", "fieldErrors": {"userId…` |
| 401 | UNAUTHORIZED | Không gửi token | `POST /api/v1/admin/canary-tokens/revoke-for-user` | không gửi token | `{"status": 401, "code": "UNAUTHORIZED", "message": "not authenticated or invalid token", "timestamp": "2026-11-30T10:06:25.360759203Z"}` |
| 403 | ACCOUNT_DISABLED | Tài khoản đã bị khóa | `POST /api/v1/admin/canary-tokens/revoke-for-user` | token tài khoản bị khóa | `{"status": 403, "code": "ACCOUNT_DISABLED", "message": "account is disabled", "timestamp": "2026-11-30T10:06:25.362219311Z"}` |
| 403 | FORBIDDEN | Token không có quyền ADMIN | `POST /api/v1/admin/canary-tokens/revoke-for-user` | token bạn đọc | `{"status": 403, "code": "FORBIDDEN", "message": "access denied", "timestamp": "2026-11-30T10:06:25.363774624Z"}` |

## Quản trị — Sự kiện bảo mật

### GET `/api/v1/admin/security-events`

Danh sách sự kiện bảo mật (lọc, phân trang)

| HTTP | Mã lỗi | Tình huống | Request đã gọi | Xác thực | Phản hồi (rút gọn) |
|---|---|---|---|---|---|
| 200 | — | Lọc theo mức độ và người dùng | `GET /api/v1/admin/security-events?severity=MEDIUM&userId=8a52dd6a-2fcf-4407-90b9-dbbe5d3d1a5f` | token ADMIN | `{"content": [{"id": "04dc793b-5116-4dc8-8d54-dbf63ed71d12", "userId": "8a52dd6a-2fcf-4407-90b9-dbbe5d3d1a5f", "userEmail": "reader-73a921@example.com"…` |
| 400 | SpringError | eventType không hợp lệ | `GET /api/v1/admin/security-events?eventType=abc` | token ADMIN | `{"timestamp": "2026-11-30T10:06:25.374Z", "status": 400, "error": "Bad Request", "path": "/api/v1/admin/security-events"}` |
| 401 | UNAUTHORIZED | Không gửi token | `GET /api/v1/admin/security-events` | không gửi token | `{"status": 401, "code": "UNAUTHORIZED", "message": "not authenticated or invalid token", "timestamp": "2026-11-30T10:06:25.367385471Z"}` |
| 403 | ACCOUNT_DISABLED | Tài khoản đã bị khóa | `GET /api/v1/admin/security-events` | token tài khoản bị khóa | `{"status": 403, "code": "ACCOUNT_DISABLED", "message": "account is disabled", "timestamp": "2026-11-30T10:06:25.369189028Z"}` |
| 403 | FORBIDDEN | Token không có quyền ADMIN | `GET /api/v1/admin/security-events` | token bạn đọc | `{"status": 403, "code": "FORBIDDEN", "message": "access denied", "timestamp": "2026-11-30T10:06:25.371200450Z"}` |

## Quản trị — Kiểm duyệt đánh giá

### GET `/api/v1/admin/reviews`

Danh sách toàn bộ đánh giá

| HTTP | Mã lỗi | Tình huống | Request đã gọi | Xác thực | Phản hồi (rút gọn) |
|---|---|---|---|---|---|
| 200 | — | Danh sách đánh giá | `GET /api/v1/admin/reviews` | token ADMIN | `{"content": [{"id": "53d27fac-c774-45bf-a68b-02297300c08b", "bookId": "62d0a4f9-75de-46d6-ad27-46ed7c54e102", "userId": "8a52dd6a-2fcf-4407-90b9-dbbe5…` |
| 401 | UNAUTHORIZED | Không gửi token | `GET /api/v1/admin/reviews` | không gửi token | `{"status": 401, "code": "UNAUTHORIZED", "message": "not authenticated or invalid token", "timestamp": "2026-11-30T10:06:25.375602496Z"}` |
| 403 | ACCOUNT_DISABLED | Tài khoản đã bị khóa | `GET /api/v1/admin/reviews` | token tài khoản bị khóa | `{"status": 403, "code": "ACCOUNT_DISABLED", "message": "account is disabled", "timestamp": "2026-11-30T10:06:25.377643108Z"}` |
| 403 | FORBIDDEN | Token không có quyền ADMIN | `GET /api/v1/admin/reviews` | token bạn đọc | `{"status": 403, "code": "FORBIDDEN", "message": "access denied", "timestamp": "2026-11-30T10:06:25.379257545Z"}` |

### PATCH `/api/v1/admin/reviews/{reviewId}/hide`

Ẩn đánh giá

| HTTP | Mã lỗi | Tình huống | Request đã gọi | Xác thực | Phản hồi (rút gọn) |
|---|---|---|---|---|---|
| 200 | — | Ẩn đánh giá | `PATCH /api/v1/admin/reviews/53d27fac-c774-45bf-a68b-02297300c08b/hide` | token ADMIN | `{"message": "Review has been hidden successfully"}` |
| 400 | SpringError | reviewId không phải UUID | `PATCH /api/v1/admin/reviews/abc/hide` | token ADMIN | `{"timestamp": "2026-11-30T10:06:25.386Z", "status": 400, "error": "Bad Request", "path": "/api/v1/admin/reviews/abc/hide"}` |
| 401 | UNAUTHORIZED | Không gửi token | `PATCH /api/v1/admin/reviews/00000000-0000-0000-0000-000000000000/hide` | không gửi token | `{"status": 401, "code": "UNAUTHORIZED", "message": "not authenticated or invalid token", "timestamp": "2026-11-30T10:06:25.380301093Z"}` |
| 403 | ACCOUNT_DISABLED | Tài khoản đã bị khóa | `PATCH /api/v1/admin/reviews/00000000-0000-0000-0000-000000000000/hide` | token tài khoản bị khóa | `{"status": 403, "code": "ACCOUNT_DISABLED", "message": "account is disabled", "timestamp": "2026-11-30T10:06:25.381892654Z"}` |
| 403 | FORBIDDEN | Token không có quyền ADMIN | `PATCH /api/v1/admin/reviews/00000000-0000-0000-0000-000000000000/hide` | token bạn đọc | `{"status": 403, "code": "FORBIDDEN", "message": "access denied", "timestamp": "2026-11-30T10:06:25.384029665Z"}` |
| 404 | REVIEW_NOT_FOUND | Đánh giá không tồn tại | `PATCH /api/v1/admin/reviews/00000000-0000-0000-0000-000000000000/hide` | token ADMIN | `{"status": 404, "code": "REVIEW_NOT_FOUND", "message": "Review not found: 00000000-0000-0000-0000-000000000000", "timestamp": "2026-11-30T10:06:24.844…` |

### PATCH `/api/v1/admin/reviews/{reviewId}/restore`

Khôi phục đánh giá

| HTTP | Mã lỗi | Tình huống | Request đã gọi | Xác thực | Phản hồi (rút gọn) |
|---|---|---|---|---|---|
| 200 | — | Khôi phục | `PATCH /api/v1/admin/reviews/53d27fac-c774-45bf-a68b-02297300c08b/restore` | token ADMIN | `{"message": "Review has been restored successfully"}` |
| 400 | SpringError | reviewId không phải UUID | `PATCH /api/v1/admin/reviews/abc/restore` | token ADMIN | `{"timestamp": "2026-11-30T10:06:25.394Z", "status": 400, "error": "Bad Request", "path": "/api/v1/admin/reviews/abc/restore"}` |
| 401 | UNAUTHORIZED | Không gửi token | `PATCH /api/v1/admin/reviews/00000000-0000-0000-0000-000000000000/restore` | không gửi token | `{"status": 401, "code": "UNAUTHORIZED", "message": "not authenticated or invalid token", "timestamp": "2026-11-30T10:06:25.387983598Z"}` |
| 403 | ACCOUNT_DISABLED | Tài khoản đã bị khóa | `PATCH /api/v1/admin/reviews/00000000-0000-0000-0000-000000000000/restore` | token tài khoản bị khóa | `{"status": 403, "code": "ACCOUNT_DISABLED", "message": "account is disabled", "timestamp": "2026-11-30T10:06:25.390056666Z"}` |
| 403 | FORBIDDEN | Token không có quyền ADMIN | `PATCH /api/v1/admin/reviews/00000000-0000-0000-0000-000000000000/restore` | token bạn đọc | `{"status": 403, "code": "FORBIDDEN", "message": "access denied", "timestamp": "2026-11-30T10:06:25.392004184Z"}` |
| 404 | REVIEW_NOT_FOUND | Đánh giá không tồn tại | `PATCH /api/v1/admin/reviews/00000000-0000-0000-0000-000000000000/restore` | token ADMIN | `{"status": 404, "code": "REVIEW_NOT_FOUND", "message": "Review not found: 00000000-0000-0000-0000-000000000000", "timestamp": "2026-11-30T10:06:24.846…` |

### DELETE `/api/v1/admin/reviews/{reviewId}`

Xóa đánh giá

| HTTP | Mã lỗi | Tình huống | Request đã gọi | Xác thực | Phản hồi (rút gọn) |
|---|---|---|---|---|---|
| 204 | — | Admin xóa | `DELETE /api/v1/admin/reviews/b68df915-fccd-4b80-96b7-a488a3560d90` | token ADMIN | `(không có body)` |
| 204 | — | Admin xóa | `DELETE /api/v1/admin/reviews/b68df915-fccd-4b80-96b7-a488a3560d90` | token ADMIN | `(không có body)` |
| 400 | SpringError | reviewId không phải UUID | `DELETE /api/v1/admin/reviews/abc` | token ADMIN | `{"timestamp": "2026-11-30T10:06:25.402Z", "status": 400, "error": "Bad Request", "path": "/api/v1/admin/reviews/abc"}` |
| 401 | UNAUTHORIZED | Không gửi token | `DELETE /api/v1/admin/reviews/00000000-0000-0000-0000-000000000000` | không gửi token | `{"status": 401, "code": "UNAUTHORIZED", "message": "not authenticated or invalid token", "timestamp": "2026-11-30T10:06:25.396075588Z"}` |
| 403 | ACCOUNT_DISABLED | Tài khoản đã bị khóa | `DELETE /api/v1/admin/reviews/00000000-0000-0000-0000-000000000000` | token tài khoản bị khóa | `{"status": 403, "code": "ACCOUNT_DISABLED", "message": "account is disabled", "timestamp": "2026-11-30T10:06:25.398177429Z"}` |
| 403 | FORBIDDEN | Token không có quyền ADMIN | `DELETE /api/v1/admin/reviews/00000000-0000-0000-0000-000000000000` | token bạn đọc | `{"status": 403, "code": "FORBIDDEN", "message": "access denied", "timestamp": "2026-11-30T10:06:25.400188176Z"}` |
| 404 | REVIEW_NOT_FOUND | Đánh giá không tồn tại | `DELETE /api/v1/admin/reviews/00000000-0000-0000-0000-000000000000` | token ADMIN | `{"status": 404, "code": "REVIEW_NOT_FOUND", "message": "Review not found: 00000000-0000-0000-0000-000000000000", "timestamp": "2026-11-30T10:06:24.849…` |

## Quản trị — Điều tra rò rỉ

### POST `/api/v1/admin/leak-predictions/analyze`

Xếp hạng nghi vấn rò rỉ (Re(w) + nhận định AI)

| HTTP | Mã lỗi | Tình huống | Request đã gọi | Xác thực | Phản hồi (rút gọn) |
|---|---|---|---|---|---|
| 200 | — | ⚠ chưa tái hiện được | — | — | — |
| 400 | VALIDATION_FAILED | ⚠ chưa tái hiện được | — | — | — |
| 401 | UNAUTHORIZED | ⚠ chưa tái hiện được | — | — | — |
| 403 | ACCOUNT_DISABLED | ⚠ chưa tái hiện được | — | — | — |
| 403 | FORBIDDEN | ⚠ chưa tái hiện được | — | — | — |
| 404 | CANARY_TOKEN_NOT_FOUND | ⚠ chưa tái hiện được | — | — | — |
| 429 | RATE_LIMITED | ⚠ chưa tái hiện được | — | — | — |
| 502 | AI_SERVICE_AUTH_FAILED | ⚠ chưa tái hiện được | — | — | — |
| 502 | AI_SERVICE_ERROR | ⚠ chưa tái hiện được | — | — | — |
| 503 | AI_ANALYSIS_UNAVAILABLE | ⚠ chưa tái hiện được | — | — | — |
| 503 | AI_SERVICE_NOT_CONFIGURED | ⚠ chưa tái hiện được | — | — | — |
| 503 | AI_SERVICE_UNREACHABLE | ⚠ chưa tái hiện được | — | — | — |

### GET `/api/v1/admin/leak-predictions/investigations`

Lịch sử điều tra rò rỉ (phân trang)

| HTTP | Mã lỗi | Tình huống | Request đã gọi | Xác thực | Phản hồi (rút gọn) |
|---|---|---|---|---|---|
| 200 | — | ⚠ chưa tái hiện được | — | — | — |
| 400 | VALIDATION_FAILED | ⚠ chưa tái hiện được | — | — | — |
| 401 | UNAUTHORIZED | ⚠ chưa tái hiện được | — | — | — |
| 403 | ACCOUNT_DISABLED | ⚠ chưa tái hiện được | — | — | — |
| 403 | FORBIDDEN | ⚠ chưa tái hiện được | — | — | — |

### GET `/api/v1/admin/leak-predictions/investigations/{id}`

Chi tiết một lần điều tra rò rỉ

| HTTP | Mã lỗi | Tình huống | Request đã gọi | Xác thực | Phản hồi (rút gọn) |
|---|---|---|---|---|---|
| 200 | — | ⚠ chưa tái hiện được | — | — | — |
| 400 | — | ⚠ chưa tái hiện được | — | — | — |
| 401 | UNAUTHORIZED | ⚠ chưa tái hiện được | — | — | — |
| 403 | ACCOUNT_DISABLED | ⚠ chưa tái hiện được | — | — | — |
| 403 | FORBIDDEN | ⚠ chưa tái hiện được | — | — | — |
| 404 | LEAK_INVESTIGATION_NOT_FOUND | ⚠ chưa tái hiện được | — | — | — |
