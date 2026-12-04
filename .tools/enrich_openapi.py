"""Làm giàu spec springdoc của LMS rồi ghi ra docs/api/openapi.json + openapi.yaml.

Chỉ dùng cho mục đích tài liệu; không ảnh hưởng mã nguồn backend.

Cách chạy:
    python .tools/enrich_openapi.py                 # lấy từ backend dev ở cổng 8080
    python .tools/enrich_openapi.py <url|file.json> # lấy từ nguồn khác

Nếu có docs/api/examples.json (sinh bởi .tools/capture_api_examples.py), request/response đã
gọi thật được nhúng vào spec và tổng hợp ra docs/api/api-evidence.md. Spec cũng được chép vào
resources/static/openapi/ để Swagger UI của backend hiển thị.

Script dừng với lỗi nếu backend có endpoint chưa được khai báo trong OPERATIONS
(hoặc OPERATIONS còn endpoint đã bị xoá), để tài liệu không âm thầm lệch khỏi code.
"""
import json
import sys
import urllib.request
from pathlib import Path

import yaml

ROOT = Path(__file__).resolve().parent.parent
OUT = ROOT / "docs" / "api"
EVIDENCE = OUT / "examples.json"  # sinh bởi .tools/capture_api_examples.py
# Bản sao để Swagger UI của backend hiển thị (springdoc.swagger-ui.url).
STATIC_COPY = ROOT / "backend/src/lms/src/main/resources/static/openapi/openapi.json"
SOURCE = sys.argv[1] if len(sys.argv) > 1 else "http://localhost:8080/v3/api-docs"
METHODS = ("get", "post", "put", "patch", "delete")

# --------------------------------------------------------------------------- mã lỗi
# code -> (HTTP status, message). Nguồn: ErrorCode.java và các DomainException.
ERRORS = {
    "VALIDATION_FAILED": (400, "invalid request data"),
    "PASSWORD_MISMATCH": (400, "current password is incorrect"),
    "EMAIL_VERIFICATION_INVALID": (400, "verification code or link is invalid or expired"),
    "UNAUTHORIZED": (401, "not authenticated or invalid token"),
    "ACCOUNT_DISABLED": (403, "account is disabled"),
    "FORBIDDEN": (403, "access denied"),
    "EMAIL_NOT_VERIFIED": (403, "verify your email before signing in"),
    "LOAN_REQUIRED": (403, "an active loan is required to read this book"),
    "CANARY_ACCESS_FORBIDDEN": (403, "you are no longer allowed to read this book"),
    "REVIEW_FORBIDDEN": (403, "You are not allowed to modify this review"),
    "REVIEW_NOT_ELIGIBLE": (403, "You must borrow and return this book before reviewing"),
    "USER_NOT_FOUND": (404, "user not found"),
    "BOOK_NOT_FOUND": (404, "Book not found: {bookId}"),
    "BOOK_FILE_NOT_FOUND": (404, "book file not found"),
    "CATEGORY_NOT_FOUND": (404, "Category not found: {categoryId}"),
    "LOAN_NOT_FOUND": (404, "Loan not found: {loanId}"),
    "REVIEW_NOT_FOUND": (404, "Review not found: {reviewId}"),
    "CANARY_TOKEN_NOT_FOUND": (404, "reading link not found"),
    "EMAIL_ALREADY_REGISTERED": (409, "email is already registered"),
    "EMAIL_REGISTERED_WITH_PASSWORD": (
        409, "this email is already registered with a password; log in with email and password instead"),
    "GOOGLE_ACCOUNT_ONLY": (409, "this account signs in with Google"),
    "BOOK_FILE_NOT_AVAILABLE": (409, "this book has no PDF for the requested purpose"),
    "ISBN13_ALREADY_EXISTS": (409, "a book with this isbn13 already exists"),
    "CATEGORY_ALREADY_EXISTS": (409, "a category with this name already exists"),
    "CATEGORY_IN_USE": (409, "category still has books; merge it into another category instead"),
    "LOAN_ALREADY_OPEN": (409, "user already has an open loan for this book"),
    "LOAN_ALREADY_CLOSED": (409, "loan is already closed"),
    "LOAN_NOT_PENDING_RETURN": (409, "only pending-return loans can be rejected"),
    "LOAN_NOT_LOST": (409, "only lost loans can be recovered"),
    "LOAN_NOT_RENEWABLE": (409, "only active loans can be renewed"),
    "RENEWAL_LIMIT_REACHED": (409, "loan renewal limit reached"),
    "REVIEW_ALREADY_EXISTS": (409, "You have already reviewed this book"),
    "CANARY_TOKEN_EXPIRED": (410, "reading link has expired"),
    "CANARY_TOKEN_REVOKED": (410, "reading link has been revoked"),
    "CANARY_FILE_UNAVAILABLE": (410, "the stored PDF is no longer available"),
    "BOOK_FILE_TOO_LARGE": (413, "file exceeds the allowed size"),
    "BOOK_FILE_TYPE_UNSUPPORTED": (415, "only application/pdf is accepted"),
    "BOOK_FILE_INVALID": (422, "file is not a valid PDF"),
    "BOOK_RETIRED": (422, "retired books cannot be borrowed"),
    "NO_COPIES_AVAILABLE": (422, "no available copies"),
    "ALL_COPIES_ALREADY_AVAILABLE": (422, "all copies are already available"),
    "NO_BORROWED_COPY": (422, "no borrowed copy exists to write off"),
    "INVALID_COPY_COUNTS": (422, "availableCopies must be between 0 and totalCopies"),
    "ISBN13_INVALID": (422, "isbn13 must be exactly 13 digits"),
    "PUBLISHED_YEAR_INVALID": (422, "publishedYear is out of range"),
    "COMMENT_LENGTH_INVALID": (422, "Comment must be between 10 and 1000 characters"),
    "REVIEW_INACTIVE": (422, "cannot update an inactive or hidden review"),
    "CATEGORY_MERGE_SAME": (422, "cannot merge a category into itself"),
    "CANNOT_SUSPEND_SELF": (422, "admins cannot suspend their own account"),
    "CANNOT_SUSPEND_LAST_ACTIVE_ADMIN": (422, "the last active admin account cannot be suspended"),
    "CANNOT_DEMOTE_SELF": (422, "admins cannot demote their own account"),
    "CANNOT_DEMOTE_LAST_ACTIVE_ADMIN": (422, "the last active admin account cannot be demoted"),
    "RATE_LIMITED": (429, "too many requests; try again later"),
    "EMAIL_VERIFICATION_DELIVERY_FAILED": (
        503, "verification email could not be delivered; request a new email and try again"),
}
STATUS_TITLE = {
    400: "Yêu cầu không hợp lệ", 401: "Chưa xác thực", 403: "Bị từ chối", 404: "Không tìm thấy",
    409: "Xung đột trạng thái", 410: "Không còn hiệu lực", 413: "Tệp quá lớn",
    415: "Sai loại tệp", 422: "Vi phạm quy tắc nghiệp vụ", 429: "Vượt giới hạn tần suất",
    503: "Dịch vụ tạm thời không khả dụng",
}

# --------------------------------------------------------------------------- tag
TAGS = [
    ("Xác thực công khai", "Đăng ký, đăng nhập mật khẩu/Google, refresh/logout, quên mật khẩu, xác thực email bằng OTP."),
    ("Tra cứu sách", "Tìm kiếm/lọc sách công khai, chi tiết sách, danh sách thể loại. Không cần đăng nhập."),
    ("Đánh giá sách (công khai)", "Đọc đánh giá đã công bố và thống kê điểm của một cuốn sách."),
    ("Hồ sơ cá nhân", "Xem/cập nhật hồ sơ và đổi mật khẩu của người dùng đang đăng nhập."),
    ("Mượn trả (bạn đọc)", "Danh sách lượt mượn của tôi, mượn sách, gửi trả, gia hạn. Kỳ mượn 14 ngày."),
    ("Quyền đọc & cấp link canary", "Kiểm tra quyền đọc và xin link PDF có canary token (TTL ngắn, thu hồi được)."),
    ("Đọc PDF bằng canary token", "Stream PDF và ghi sự kiện đọc theo token; không dùng header Authorization."),
    ("Đánh giá sách (bạn đọc)", "Tạo/sửa/xóa đánh giá; chỉ người đã mượn và đã trả sách mới đủ điều kiện."),
    ("Sự kiện bảo mật (bạn đọc)", "Trình duyệt báo hành vi đáng ngờ: mở DevTools, in, chụp màn hình, phím tắt bị chặn."),
    ("Quản trị — Sách", "Tạo/sửa sách, số bản, ngừng/kích hoạt lưu hành."),
    ("Quản trị — Tệp PDF", "Upload/list/archive PDF preview & full; tải nội dung để kiểm tra. Không lộ storage key."),
    ("Quản trị — Danh mục", "Thêm/đổi tên/gộp/xóa thể loại."),
    ("Quản trị — Mượn/trả", "Xác nhận/từ chối trả, đánh dấu quá hạn, mất sách, thu hồi sách báo mất."),
    ("Quản trị — Người dùng", "Tìm kiếm, xem chi tiết, khóa/mở khóa, cấp/hạ quyền admin."),
    ("Quản trị — Thống kê", "Số liệu tổng quan cho bảng điều khiển."),
    ("Quản trị — Canary", "Danh sách/gom nhóm token, chi tiết, lịch sử đọc, sự kiện đọc, tra cứu, thu hồi."),
    ("Quản trị — Sự kiện bảo mật", "Xem và lọc nhật ký sự kiện bảo mật."),
    ("Quản trị — Kiểm duyệt đánh giá", "Xem toàn bộ đánh giá, ẩn/khôi phục/xóa."),
]

AUTH, PUB, ME = "/api/v1/public/auth", "/api/v1/public/books", "/api/v1/users/me"
ADM = "/api/v1/admin"
USER_404 = ["USER_NOT_FOUND"]

# --------------------------------------------------------------------------- operation
# (method, path): (tag, summary, [mã lỗi riêng], mô tả thêm)
# Lỗi chung 401/403 (xác thực, quyền admin) và 400 (validation) được thêm tự động.
OPERATIONS = {
    ("post", f"{AUTH}/register"): (0, "Đăng ký tài khoản bằng email (gửi OTP xác thực)",
        ["EMAIL_ALREADY_REGISTERED", "EMAIL_VERIFICATION_DELIVERY_FAILED"],
        "Trả `200` kèm thông báo; tài khoản phải xác thực email trước khi đăng nhập. Nếu gửi mail lỗi (`503`), đăng ký không được lưu nên có thể đăng ký lại bằng cùng email."),
    ("post", f"{AUTH}/login"): (0, "Đăng nhập bằng email và mật khẩu",
        ["UNAUTHORIZED", "EMAIL_NOT_VERIFIED", "ACCOUNT_DISABLED", "GOOGLE_ACCOUNT_ONLY"], None),
    ("post", f"{AUTH}/google"): (0, "Đăng nhập bằng Google ID token",
        ["UNAUTHORIZED", "ACCOUNT_DISABLED", "EMAIL_ALREADY_REGISTERED", "EMAIL_REGISTERED_WITH_PASSWORD"],
        "Tự tạo tài khoản ở lần đăng nhập đầu. Email đã xác thực nằm trong `APP_BOOTSTRAP_ADMIN_EMAILS` được cấp ADMIN."),
    ("post", f"{AUTH}/refresh"): (0, "Đổi refresh token lấy cặp token mới", ["UNAUTHORIZED"],
        "Refresh token được xoay vòng: dùng token mới trả về cho lần sau."),
    ("post", f"{AUTH}/logout"): (0, "Thu hồi refresh token (đăng xuất)", [], None),
    ("post", f"{AUTH}/password-reset/request"): (0, "Yêu cầu gửi email đặt lại mật khẩu", [],
        "Phản hồi giống nhau dù email có tồn tại hay không."),
    ("post", f"{AUTH}/password-reset/confirm"): (0, "Đặt lại mật khẩu bằng token trong email", ["EMAIL_VERIFICATION_INVALID"],
        "Token có hạn 30 phút, dùng một lần; token sai/hết hạn trả `400` với mã `EMAIL_VERIFICATION_INVALID`. Thành công thì mọi phiên bị đăng xuất."),
    ("post", f"{AUTH}/email-verification/confirm"): (0, "Xác thực email bằng mã OTP hoặc token",
        ["EMAIL_VERIFICATION_INVALID"], "Gửi **hoặc** `email` + `code`, **hoặc** chỉ `token`."),
    ("post", f"{AUTH}/email-verification/resend"): (0, "Gửi lại email xác thực", [],
        "Phản hồi luôn giống nhau, kể cả khi gửi mail thất bại."),

    ("get", PUB): (1, "Tìm kiếm/lọc sách (phân trang)", [], None),
    ("get", f"{PUB}/categories"): (1, "Danh sách thể loại đang có sách", [], None),
    ("get", f"{PUB}/{{bookId}}"): (1, "Chi tiết một cuốn sách", ["BOOK_NOT_FOUND"], None),
    ("get", f"{PUB}/{{bookId}}/reviews"): (2, "Đánh giá công khai của một cuốn sách", ["BOOK_NOT_FOUND"],
        "Chỉ trả đánh giá `VISIBLE`."),
    ("get", f"{PUB}/{{bookId}}/reviews/stats"): (2, "Thống kê điểm đánh giá của sách", ["BOOK_NOT_FOUND"], None),

    ("get", ME): (3, "Thông tin người dùng đang đăng nhập", [], None),
    ("patch", ME): (3, "Cập nhật họ tên của tôi", [], None),
    ("post", f"{ME}/password"): (3, "Đổi mật khẩu (thu hồi các phiên khác)",
        ["PASSWORD_MISMATCH", "GOOGLE_ACCOUNT_ONLY"], None),

    ("get", f"{ME}/loans"): (4, "Lịch sử mượn của tôi (lọc theo trạng thái)", [], None),
    ("post", f"{ME}/loans"): (4, "Mượn một cuốn sách",
        ["BOOK_NOT_FOUND", "LOAN_ALREADY_OPEN", "BOOK_RETIRED", "NO_COPIES_AVAILABLE"], "Hạn trả: 14 ngày."),
    ("post", f"{ME}/loans/{{loanId}}/return"): (4, "Gửi yêu cầu trả sách",
        ["LOAN_NOT_FOUND", "LOAN_ALREADY_CLOSED"],
        "Chuyển sang `PENDING_RETURN`, chờ admin xác nhận. Lượt mượn của người khác trả `404`."),
    ("post", f"{ME}/loans/{{loanId}}/renew"): (4, "Gia hạn lượt mượn (tối đa 1 lần)",
        ["LOAN_NOT_FOUND", "LOAN_NOT_RENEWABLE", "RENEWAL_LIMIT_REACHED"], "Cộng thêm 14 ngày."),

    ("get", f"{ME}/books/{{bookId}}/reading-access"): (5, "Kiểm tra quyền đọc/preview của sách",
        ["BOOK_NOT_FOUND"], None),
    ("post", f"{ME}/books/{{bookId}}/access"): (5, "Cấp link đọc PDF có canary token",
        ["BOOK_NOT_FOUND", "BOOK_FILE_NOT_AVAILABLE", "LOAN_REQUIRED", "RATE_LIMITED"],
        "`READ` cần lượt mượn đang mở và tệp `FULL`; `PREVIEW` cần tệp `PREVIEW`. Thời hạn mặc định: READ 30 phút, PREVIEW 15 phút. Giới hạn mặc định 10 lần/phút cho mỗi cặp người dùng–sách."),

    ("get", "/api/v1/reader/files/{token}"): (6, "Stream PDF theo canary token",
        ["CANARY_TOKEN_NOT_FOUND", "CANARY_ACCESS_FORBIDDEN", "CANARY_TOKEN_EXPIRED",
         "CANARY_TOKEN_REVOKED", "CANARY_FILE_UNAVAILABLE", "RATE_LIMITED"],
        "Token trong URL chính là credential. Quyền đọc được kiểm tra lại ở mỗi request. Giới hạn mặc định 120 request/phút/token. `Range` không hợp lệ bị bỏ qua và trả toàn bộ tệp."),
    ("post", "/api/v1/reader/files/{token}/events"): (6, "Ghi sự kiện đọc (mở/đóng/tải lại/đáng ngờ)",
        ["VALIDATION_FAILED"],
        "Gửi dạng form để dùng được `navigator.sendBeacon`. Token không tồn tại hoặc vượt giới hạn (mặc định 120/phút) vẫn trả `204` và không ghi gì."),

    ("post", "/api/v1/books/{bookId}/reviews"): (7, "Viết đánh giá sách đã mượn và đã trả",
        ["BOOK_NOT_FOUND", "REVIEW_ALREADY_EXISTS", "REVIEW_NOT_ELIGIBLE", "COMMENT_LENGTH_INVALID"], None),
    ("get", "/api/v1/books/{bookId}/reviews/eligibility"): (7, "Kiểm tra điều kiện viết đánh giá",
        ["BOOK_NOT_FOUND"], None),
    ("get", "/api/v1/books/{bookId}/reviews/me"): (7, "Đánh giá của tôi cho một cuốn sách", [], None),
    ("get", f"{ME}/reviews"): (7, "Danh sách đánh giá của tôi", [], None),
    ("put", "/api/v1/reviews/{reviewId}"): (7, "Sửa đánh giá của tôi",
        ["REVIEW_NOT_FOUND", "REVIEW_FORBIDDEN", "REVIEW_INACTIVE", "COMMENT_LENGTH_INVALID"], None),
    ("delete", "/api/v1/reviews/{reviewId}"): (7, "Xóa đánh giá của tôi",
        ["REVIEW_NOT_FOUND", "REVIEW_FORBIDDEN"], None),

    ("post", "/api/v1/security-events"): (8, "Báo một sự kiện bảo mật từ trình duyệt", [],
        "Server tự gắn người dùng, IP và User-Agent."),

    ("get", f"{ADM}/books"): (9, "Danh sách sách cho quản trị", [], "`q` tìm theo tên hoặc ISBN-13."),
    ("post", f"{ADM}/books"): (9, "Thêm sách mới",
        ["ISBN13_ALREADY_EXISTS", "ISBN13_INVALID", "PUBLISHED_YEAR_INVALID"],
        "Số bản còn ban đầu bằng `totalCopies`. Thể loại chưa có sẽ được tạo."),
    ("put", f"{ADM}/books/{{bookId}}"): (9, "Cập nhật thông tin sách",
        ["BOOK_NOT_FOUND", "ISBN13_ALREADY_EXISTS", "ISBN13_INVALID", "PUBLISHED_YEAR_INVALID"],
        "Không đổi số bản (dùng `/copies`). Bỏ trống `categories` thì giữ nguyên thể loại."),
    ("patch", f"{ADM}/books/{{bookId}}/copies"): (9, "Điều chỉnh số bản và số bản còn",
        ["BOOK_NOT_FOUND", "INVALID_COPY_COUNTS"], None),
    ("post", f"{ADM}/books/{{bookId}}/retire"): (9, "Ngừng lưu hành sách", ["BOOK_NOT_FOUND"], None),
    ("post", f"{ADM}/books/{{bookId}}/activate"): (9, "Kích hoạt lại sách", ["BOOK_NOT_FOUND"], None),

    ("get", f"{ADM}/books/{{bookId}}/files"): (10, "Danh sách tệp PDF của sách", ["BOOK_NOT_FOUND"], None),
    ("post", f"{ADM}/books/{{bookId}}/files"): (10, "Upload PDF preview/full (multipart)",
        ["BOOK_NOT_FOUND", "BOOK_FILE_INVALID", "BOOK_FILE_TYPE_UNSUPPORTED",
         "BOOK_FILE_TOO_LARGE"], "Tệp đang hoạt động cùng loại sẽ được lưu trữ (archive)."),
    ("delete", f"{ADM}/books/{{bookId}}/files/{{fileId}}"): (10, "Lưu trữ tệp PDF", ["BOOK_FILE_NOT_FOUND"], None),
    ("get", f"{ADM}/books/{{bookId}}/files/{{fileId}}/content"): (10, "Tải nội dung PDF để kiểm tra",
        ["BOOK_FILE_NOT_FOUND"], "Chỉ tải được tệp đang `ACTIVE`."),

    ("get", f"{ADM}/categories"): (11, "Danh sách thể loại kèm số sách", [], None),
    ("post", f"{ADM}/categories"): (11, "Thêm thể loại", ["CATEGORY_ALREADY_EXISTS"], None),
    ("put", f"{ADM}/categories/{{id}}"): (11, "Đổi tên thể loại",
        ["CATEGORY_NOT_FOUND", "CATEGORY_ALREADY_EXISTS"], None),
    ("delete", f"{ADM}/categories/{{id}}"): (11, "Xóa thể loại rỗng",
        ["CATEGORY_NOT_FOUND", "CATEGORY_IN_USE"], None),
    ("post", f"{ADM}/categories/{{id}}/merge"): (11, "Gộp thể loại vào thể loại khác",
        ["CATEGORY_NOT_FOUND", "CATEGORY_MERGE_SAME"], "`{id}` bị xóa; sách chuyển sang `targetId`."),

    ("get", f"{ADM}/loans"): (12, "Danh sách lượt mượn (lọc theo trạng thái)", [], None),
    ("get", f"{ADM}/loans/{{loanId}}"): (12, "Chi tiết lượt mượn", ["LOAN_NOT_FOUND"], None),
    ("post", f"{ADM}/loans/{{loanId}}/return"): (12, "Xác nhận đã trả sách",
        ["LOAN_NOT_FOUND", "LOAN_ALREADY_CLOSED", "ALL_COPIES_ALREADY_AVAILABLE"], None),
    ("post", f"{ADM}/loans/{{loanId}}/reject-return"): (12, "Từ chối yêu cầu trả sách",
        ["LOAN_NOT_FOUND", "LOAN_NOT_PENDING_RETURN"], None),
    ("post", f"{ADM}/loans/{{loanId}}/lost"): (12, "Đánh dấu mất sách",
        ["LOAN_NOT_FOUND", "LOAN_ALREADY_CLOSED", "NO_BORROWED_COPY"], None),
    ("post", f"{ADM}/loans/{{loanId}}/recover"): (12, "Thu hồi sách báo mất",
        ["LOAN_NOT_FOUND", "LOAN_NOT_LOST"], None),
    ("post", f"{ADM}/loans/mark-overdue"): (12, "Đánh dấu các lượt mượn quá hạn", [], None),
    ("get", f"{ADM}/users/{{userId}}/loans"): (12, "Lịch sử mượn của một người dùng", [],
        "`userId` không tồn tại trả trang rỗng."),

    ("get", f"{ADM}/users"): (13, "Tìm kiếm người dùng (lọc trạng thái, vai trò)", [], None),
    ("get", f"{ADM}/users/{{userId}}"): (13, "Chi tiết người dùng", USER_404, None),
    ("post", f"{ADM}/users/{{userId}}/suspend"): (13, "Khóa tài khoản",
        USER_404 + ["CANNOT_SUSPEND_SELF", "CANNOT_SUSPEND_LAST_ACTIVE_ADMIN"], "Đồng thời thu hồi mọi phiên."),
    ("post", f"{ADM}/users/{{userId}}/reactivate"): (13, "Mở khóa tài khoản", USER_404, None),
    ("post", f"{ADM}/users/{{userId}}/promote"): (13, "Cấp quyền admin", USER_404, None),
    ("post", f"{ADM}/users/{{userId}}/demote"): (13, "Hạ quyền admin",
        USER_404 + ["CANNOT_DEMOTE_SELF", "CANNOT_DEMOTE_LAST_ACTIVE_ADMIN"], None),

    ("get", f"{ADM}/stats/overview"): (14, "Số liệu tổng quan bảng điều khiển", [], None),

    ("get", f"{ADM}/canary-tokens"): (15, "Danh sách canary token (lọc, phân trang)", [], None),
    ("get", f"{ADM}/canary-tokens/groups"): (15, "Token gom nhóm theo người đọc và sách", [],
        "Thứ tự cố định theo truy vấn; tham số `sort` bị bỏ qua."),
    ("get", f"{ADM}/canary-tokens/{{tokenId}}"): (15, "Chi tiết canary token và cờ rủi ro",
        ["CANARY_TOKEN_NOT_FOUND"], None),
    ("get", f"{ADM}/canary-tokens/{{tokenId}}/accesses"): (15, "Lịch sử truy cập của token",
        ["CANARY_TOKEN_NOT_FOUND"], "Mới nhất trước."),
    ("get", f"{ADM}/canary-tokens/{{tokenId}}/events"): (15, "Dòng thời gian sự kiện đọc của token",
        ["CANARY_TOKEN_NOT_FOUND"], "Mới nhất trước."),
    ("get", f"{ADM}/canary-tokens/lookup"): (15, "Tra cứu theo token, URL hoặc tiền tố",
        ["VALIDATION_FAILED"], "Tiền tố cần ít nhất 6 ký tự, trả tối đa 20 token."),
    ("post", f"{ADM}/canary-tokens/{{tokenId}}/revoke"): (15, "Thu hồi một canary token",
        ["CANARY_TOKEN_NOT_FOUND"], "Body tùy chọn; mặc định `reason=ADMIN`."),
    ("post", f"{ADM}/canary-tokens/revoke-for-user"): (15, "Thu hồi mọi token của một người dùng", [],
        "Có `bookId` thì chỉ thu hồi token của sách đó. Lý do ghi nhận là `SUSPENDED`."),

    ("get", f"{ADM}/security-events"): (16, "Danh sách sự kiện bảo mật (lọc, phân trang)", [], None),

    ("get", f"{ADM}/reviews"): (17, "Danh sách toàn bộ đánh giá", [], None),
    ("patch", f"{ADM}/reviews/{{reviewId}}/hide"): (17, "Ẩn đánh giá", ["REVIEW_NOT_FOUND"], None),
    ("patch", f"{ADM}/reviews/{{reviewId}}/restore"): (17, "Khôi phục đánh giá", ["REVIEW_NOT_FOUND"], None),
    ("delete", f"{ADM}/reviews/{{reviewId}}"): (17, "Xóa đánh giá", ["REVIEW_NOT_FOUND"], None),
}

# Hành vi sai đã quan sát được: tài liệu ghi đúng thực tế cho tới khi backend được sửa.
# Hiện không còn: PUT sách đổi sang ISBN-13 của sách khác đã trả `409 ISBN13_ALREADY_EXISTS`.
KNOWN_DEFECTS = {}
# Ca thành công không tự động gọi được (cần Google ID token thật).
ILLUSTRATIVE_SUCCESS = {
    ("post", f"{AUTH}/google"): {
        "accessToken": "<access-token>", "refreshToken": "<refresh-token>",
        "user": {"id": "3fa85f64-5717-4562-b3fc-2c963f66afa6", "fullName": "Nguyễn Văn A",
                 "email": "reader@example.com", "role": "USER"}},
}

# --------------------------------------------------------------------------- phân trang
# path -> (size mặc định, size tối đa, mô tả sort)
PAGING = {
    PUB: (20, 2000, "`title`, `ratingAvg`, `ratingCount`, `publishedYear`, `relevance` kèm `,asc|desc`. "
                    "Mặc định `relevance` khi có `q`, ngược lại `title,asc`."),
    f"{PUB}/{{bookId}}/reviews": (10, 100, "Mặc định `createdAt,desc`."),
    f"{ME}/reviews": (10, 100, "Mặc định `createdAt,desc`."),
    f"{ME}/loans": (20, 100, "Mặc định `borrowedAt,asc`."),
    f"{ADM}/books": (20, 100, "Mặc định `title,asc`."),
    f"{ADM}/loans": (20, 100, "Mặc định `borrowedAt,asc`."),
    f"{ADM}/users/{{userId}}/loans": (20, 100, "Mặc định `borrowedAt,asc`."),
    f"{ADM}/users": (20, 100, "Mặc định `createdAt,asc`."),
    f"{ADM}/reviews": (20, 100, "Mặc định `createdAt,desc`."),
    f"{ADM}/canary-tokens": (20, 100, "Mặc định `issuedAt,desc`."),
    f"{ADM}/canary-tokens/groups": (10, 100, None),
    f"{ADM}/canary-tokens/{{tokenId}}/accesses": (20, 100, None),
    f"{ADM}/canary-tokens/{{tokenId}}/events": (20, 100, None),
    f"{ADM}/security-events": (20, 2000, "Mặc định `createdAt,desc`."),
}

# --------------------------------------------------------------------------- schema
NULLABLE = {
    "BookResponse": "isbn13 subtitle description language publishedYear pageCount coverImageUrl ggId",
    "LoanResponse": "returnedAt",
    "BookFileResponse": "pageCount archivedAt",
    "CanaryAccessResponse": "ipHash uaHash ipAddress location bytesSent rangeHeader requestId",
    "CanaryGroupSummary": "lastSeenAt",
    "CanaryReadingEventResponse": "detail ipAddress",
    "CanaryTokenSummary": "loanId revokedAt lastSeenAt",
    "CanaryTokenDetail": "revokeReason createdIpAddress createdIpHash createdUaHash createdLocation",
    "ClientLocationResponse": "ipVersion countryCode country region city latitude longitude timezone isp source",
    "ReadingAccessResponse": "loanId dueAt",
    "ReviewResponse": "comment",
    "ReviewEligibilityResponse": "reason",
    "SecurityEventResponse": "userId pageUrl bookId bookTitle details ipAddress userAgent",
}
REVOKE_REASONS = ["RETURNED", "LOST", "SUSPENDED", "ADMIN", "PASSWORD_CHANGED"]
READ_EVENTS = ["OPEN", "CLOSE", "RELOAD", "SUSPICIOUS"]
LOAN_STATUS = ["ACTIVE", "RETURNED", "OVERDUE", "LOST", "PENDING_RETURN"]
ENUMS = {
    ("BookResponse", "status"): ["ACTIVE", "RETIRED"],
    ("LoanResponse", "status"): LOAN_STATUS,
    ("ReviewResponse", "status"): ["VISIBLE", "HIDDEN_BY_ADMIN", "DELETED"],
    ("BookFileResponse", "status"): ["ACTIVE", "ARCHIVED"],
    ("FileRef", "kind"): ["PREVIEW", "FULL"],
    ("CanaryTokenDetail", "revokeReason"): REVOKE_REASONS,
    ("CanaryReadingEventResponse", "event"): READ_EVENTS,
    ("CanaryLookupResult", "matchType"): ["TOKEN", "URL", "PREFIX"],
}
PASSWORD_RULE = "8–100 ký tự (tối đa 72 byte), gồm chữ hoa, chữ thường, chữ số và ký tự đặc biệt."
FIELD_PATCH = {
    ("RegisterRequest", "password"): {"description": PASSWORD_RULE, "format": "password"},
    ("PasswordResetConfirmRequest", "newPassword"): {"description": PASSWORD_RULE, "format": "password"},
    ("ChangePasswordRequest", "newPassword"): {"description": PASSWORD_RULE, "format": "password"},
    ("ChangePasswordRequest", "currentPassword"): {"format": "password"},
    ("PasswordLoginRequest", "password"): {"format": "password"},
    ("RegisterRequest", "fullName"): {"minLength": 1},
    ("UpdateProfileRequest", "fullName"): {"minLength": 1},
    ("CategoryRequest", "name"): {"minLength": 1},
    ("BookRequest", "title"): {"minLength": 1},
    ("BookRequest", "isbn13"): {"description": "Đúng 13 chữ số, hoặc bỏ trống."},
    ("BookRequest", "ggId"): {"description": "Đúng 12 ký tự nếu có. Hiện backend không lưu giá trị này khi tạo/sửa sách."},
    ("BookRequest", "publishedYear"): {"description": "Từ 1000 đến năm hiện tại + 1."},
    ("ReviewRequest", "comment"): {"description": "Tùy chọn. Nếu có nội dung: 10–1000 ký tự sau khi cắt khoảng trắng."},
}
EXAMPLES = {
    "RegisterRequest": {"email": "reader@example.com", "password": "<mật khẩu mạnh>", "fullName": "Nguyễn Văn A"},
    "PasswordLoginRequest": {"email": "reader@example.com", "password": "<mật khẩu>"},
    "GoogleLoginRequest": {"idToken": "<Google ID token>"},
    "RefreshRequest": {"refreshToken": "<refresh token>"},
    "LogoutRequest": {"refreshToken": "<refresh token>"},
    "PasswordResetRequest": {"email": "reader@example.com"},
    "PasswordResetConfirmRequest": {"token": "<token trong email>", "newPassword": "<mật khẩu mạnh>"},
    "EmailVerificationConfirmRequest": {"email": "reader@example.com", "code": "123456"},
    "EmailVerificationResendRequest": {"email": "reader@example.com"},
    "UpdateProfileRequest": {"fullName": "Nguyễn Văn A"},
    "ChangePasswordRequest": {"currentPassword": "<mật khẩu cũ>", "newPassword": "<mật khẩu mạnh>"},
    "BorrowRequest": {"bookId": "3fa85f64-5717-4562-b3fc-2c963f66afa6"},
    "ReadingAccessRequest": {"purpose": "READ"},
    "ReviewRequest": {"rating": 5, "comment": "Sách trình bày rõ ràng, dễ theo dõi."},
    "BookRequest": {"isbn13": "9780132350884", "title": "Clean Code", "language": "en",
                    "publishedYear": 2008, "pageCount": 464, "totalCopies": 3, "categories": ["Software"]},
    "CopyCountsRequest": {"totalCopies": 5, "availableCopies": 4},
    "CategoryRequest": {"name": "Software"},
    "CategoryMergeRequest": {"targetId": "3fa85f64-5717-4562-b3fc-2c963f66afa6"},
    "CanaryRevokeRequest": {"reason": "ADMIN"},
    "CanaryRevokeForUserRequest": {"userId": "3fa85f64-5717-4562-b3fc-2c963f66afa6"},
    "SecurityEventRequest": {"eventType": "PRINT_ATTEMPT", "severity": "MEDIUM", "pageUrl": "/books/demo"},
}


def load(source):
    if source.startswith(("http://", "https://")):
        with urllib.request.urlopen(source, timeout=20) as resp:
            return json.load(resp)
    return json.loads(Path(source).read_text(encoding="utf-8"))


def ref(name):
    return {"$ref": f"#/components/schemas/{name}"}


def text_header(description):
    return {"schema": {"type": "string"}, "description": description}


def error_response(status, codes, spring_error=False):
    schemas = [ref("ApiError")] if codes else []
    if spring_error:
        schemas.append(ref("SpringError"))
    parts = [STATUS_TITLE[status] + "."]
    if codes:
        parts.append("Mã: " + ", ".join(f"`{c}`" for c in codes) + ".")
    if spring_error:
        parts.append("Tham số sai kiểu hoặc thiếu trả cấu trúc `SpringError`.")
    media = {"schema": schemas[0] if len(schemas) == 1 else {"anyOf": schemas}}
    if codes:
        media["examples"] = {
            c: {"value": {"status": status, "code": c, "message": ERRORS[c][1],
                          "timestamp": "2026-11-30T06:00:00Z"}}
            for c in codes
        }
    return {"description": " ".join(parts), "content": {"application/json": media}}


def page_parameters(path):
    default, maximum, sort = PAGING[path]
    params = [
        {"name": "page", "in": "query", "required": False, "description": "Số trang, bắt đầu từ 0.",
         "schema": {"type": "integer", "format": "int32", "default": 0, "minimum": 0}},
        {"name": "size", "in": "query", "required": False,
         "description": f"Số phần tử mỗi trang; lớn hơn {maximum} bị cắt về {maximum}.",
         "schema": {"type": "integer", "format": "int32", "default": default, "minimum": 1}},
    ]
    if sort:
        params.append({"name": "sort", "in": "query", "required": False, "description": sort,
                       "schema": {"type": "string"}})
    return params


def patch_parameters(method, path, op):
    params = op.get("parameters", [])
    if any(p["name"] == "pageable" for p in params):
        params = [p for p in params if p["name"] != "pageable"] + page_parameters(path)
    for p in params:
        name = p["name"]
        if name == "availability":
            p["schema"] = {"type": "string", "enum": ["all", "available", "unavailable"]}
            p["description"] = "Giá trị khác trả danh sách rỗng."
        elif name == "category":
            p["description"] = "Tên thể loại, khớp chính xác."
        elif name == "status" and path == f"{ADM}/canary-tokens":
            p["schema"] = {"type": "string", "enum": ["ACTIVE", "EXPIRED", "REVOKED"]}
            p["description"] = "Không phân biệt hoa thường; giá trị khác bị bỏ qua."
        elif name == "token":
            p["description"] = "Canary token lấy từ `url` khi xin quyền đọc."
        elif name == "value":
            p["description"] = "Token đầy đủ, URL đọc, hoặc tiền tố token (≥ 6 ký tự)."
    return params


def patch_special(method, path, op):
    if (method, path) == ("post", f"{ADM}/books/{{bookId}}/files"):
        op["parameters"] = [p for p in op["parameters"] if p["name"] != "kind"]
        op["requestBody"] = {"required": True, "content": {"multipart/form-data": {"schema": {
            "type": "object", "required": ["kind", "file"], "properties": {
                "kind": {"type": "string", "enum": ["PREVIEW", "FULL"], "description": "Bản xem trước hay đầy đủ."},
                "file": {"type": "string", "format": "binary", "description": "PDF, mặc định tối đa 50 MB."},
            }}}}}
    if (method, path) == ("post", "/api/v1/reader/files/{token}/events"):
        op["parameters"] = [p for p in op["parameters"] if p["in"] == "path"]
        op["requestBody"] = {"required": True, "content": {"application/x-www-form-urlencoded": {"schema": {
            "type": "object", "required": ["event"], "properties": {
                "event": {"type": "string", "enum": READ_EVENTS, "description": "Không phân biệt hoa thường."},
                "detail": {"type": "string", "description": "Ghi chú; phần quá dài bị cắt."},
            }}}}}
    if path == "/api/v1/reader/files/{token}" and method == "get":
        pdf_response(op, ranged=True)
    if path.endswith("/files/{fileId}/content"):
        pdf_response(op, ranged=False)
    if (method, path) == ("get", "/api/v1/books/{bookId}/reviews/me"):
        op["responses"]["404"] = {"description": "Chưa có đánh giá cho sách này. Phản hồi không có body."}
    if (method, path) == ("post", f"{ADM}/loans/mark-overdue"):
        op["responses"]["200"]["content"] = {"application/json": {"schema": {
            "type": "object", "required": ["updated"], "properties": {
                "updated": {"type": "integer", "format": "int32", "description": "Số lượt mượn chuyển sang OVERDUE."}}}}}


def pdf_response(op, ranged):
    headers = {
        "Content-Disposition": text_header("inline; filename*=UTF-8''…"),
        "Cache-Control": text_header("private, no-store, max-age=0"),
        "Pragma": text_header("no-cache"),
        "Referrer-Policy": text_header("no-referrer"),
        "X-Content-Type-Options": text_header("nosniff"),
        "X-Robots-Tag": text_header("noindex, nofollow, noarchive"),
    }
    content = {"application/pdf": {"schema": {"type": "string", "format": "binary"}}}
    if ranged:
        headers["Accept-Ranges"] = text_header("bytes")
        headers["Content-Security-Policy"] = text_header("frame-ancestors giới hạn cho web nội bộ")
        for p in op["parameters"]:
            if p["name"] == "Range":
                p["description"] = "Tải từng phần, ví dụ `bytes=0-1023`. Chỉ xử lý khoảng đầu tiên."
                p["example"] = "bytes=0-1023"
    op["responses"]["200"] = {"description": "Toàn bộ nội dung PDF.", "headers": headers, "content": content}
    if ranged:
        op["responses"]["206"] = {
            "description": "Một phần nội dung theo header Range.", "content": content,
            "headers": {**headers, "Content-Range": text_header("bytes <start>-<end>/<total>")},
        }


def add_errors(method, path, op, codes):
    public = path.startswith(("/api/v1/public/", "/api/v1/reader/"))
    op["security"] = [] if public else [{"bearerAuth": []}]
    codes = list(codes)
    if public:
        # Endpoint công khai vẫn từ chối request gửi kèm Bearer token sai hoặc hết hạn.
        codes.append("UNAUTHORIZED")
    if not public:
        codes += ["UNAUTHORIZED", "ACCOUNT_DISABLED"]
        if path.startswith(ADM + "/"):
            codes.append("FORBIDDEN")
    # Upload multipart thiếu phần bắt buộc do Spring xử lý (SpringError), không ra VALIDATION_FAILED.
    if op.get("requestBody") and "multipart/form-data" not in op["requestBody"]["content"]:
        codes.append("VALIDATION_FAILED")
    # Tham số UUID/enum sai kiểu, hoặc query bắt buộc bị thiếu, do Spring xử lý mặc định.
    spring_error = any(
        p["in"] in ("path", "query") and p["name"] not in ("page", "size", "sort")
        and (p["schema"].get("format") == "uuid"
             or (p["in"] == "query" and p["name"] != "availability" and "enum" in p["schema"] and "canary" not in path)
             or (p["in"] == "query" and p.get("required")))
        for p in op.get("parameters", [])
    ) or (method, path) in {("post", "/api/v1/reader/files/{token}/events"),
                            ("post", f"{ADM}/books/{{bookId}}/files")}
    by_status = {}
    for code in dict.fromkeys(codes):
        by_status.setdefault(ERRORS[code][0], []).append(code)
    if spring_error:
        by_status.setdefault(400, [])
    for status in sorted(by_status):
        op["responses"][str(status)] = error_response(status, by_status[status], spring_error and status == 400)


def patch_schemas(schemas):
    for name, fields in NULLABLE.items():
        for field in fields.split():
            prop = schemas[name]["properties"][field]
            if "$ref" in prop:
                schemas[name]["properties"][field] = {"anyOf": [prop, {"type": "null"}]}
            else:
                prop["type"] = [prop["type"], "null"]
    for (name, field), values in ENUMS.items():
        prop = schemas[name]["properties"][field]
        nullable = isinstance(prop["type"], list)
        prop["enum"] = values + ([None] if nullable else [])
    schemas["CanaryTokenDetail"]["properties"]["riskFlags"]["items"]["enum"] = ["MANY_IPS", "ACCESSED_AFTER_RETURN"]
    for (name, field), patch in FIELD_PATCH.items():
        schemas[name]["properties"][field].update(patch)
    # springdoc lộ method kiểm tra @AssertTrue thành một field giả.
    verify = schemas["EmailVerificationConfirmRequest"]
    verify["properties"].pop("validCombination", None)
    verify["oneOf"] = [{"required": ["email", "code"]}, {"required": ["token"]}]
    verify["properties"]["code"]["pattern"] = "^[0-9]{6}$"
    for name, example in EXAMPLES.items():
        schemas[name]["example"] = example


def request_line(record):
    request = record["request"]
    line = f"{record['method'].upper()} {request['url']}"
    if request.get("range"):
        line += f" (Range: {request['range']})"
    return line


def attach_examples(spec, records):
    """Gắn request/response đã gọi thật vào từng response; ca chưa gọi được ghi rõ là minh họa."""
    grouped = {}
    for record in records:
        grouped.setdefault((record["method"], record["path"], str(record["status"])), []).append(record)
    unknown = sorted(k for k in grouped
                     if k[2] not in spec["paths"].get(k[1], {}).get(k[0], {}).get("responses", {}))
    if unknown:
        sys.exit(f"examples.json có ca không khớp spec, hãy thu lại: {unknown}")
    cases = []  # (method, path, status, code, record | None)
    for path, item in spec["paths"].items():
        for method, op in item.items():
            request_examples = {}
            content_types = op.get("requestBody", {}).get("content", {})
            for status, response in op["responses"].items():
                found = grouped.get((method, path, status), [])
                success = status.startswith("2")
                mark = "✅" if success else "❌"
                media = response.get("content", {}).get("application/json")
                examples = {}
                for record in found:
                    key = record["code"] or ("thanh_cong" if success else f"loi_{status}")
                    label = f"{record['code']} — " if record["code"] else ""
                    examples[key] = {
                        "summary": f"{mark} {label}{record['note']}",
                        "description": f"Đã gọi thật: `{request_line(record)}` · "
                                       f"{record['request']['auth']} → HTTP {status}",
                        "value": record["response"]}
                    cases.append((method, path, status, record["code"], record))
                    body, ctype = record["request"]["body"], record["request"]["contentType"]
                    if body is not None and ctype in content_types and ctype != "multipart/form-data":
                        name = "thanh_cong" if success else f"loi_{status}_{record['code'] or 'khac'}"
                        request_examples.setdefault(ctype, {})[name] = {
                            "summary": f"{mark} {status} — {record['note']}", "value": body}
                if media is not None:
                    for code, synthetic in media.get("examples", {}).items():
                        if code not in examples:
                            examples[code] = {"summary": f"⚠ {code} — ví dụ minh họa, chưa gọi thật",
                                              "value": synthetic["value"]}
                            cases.append((method, path, status, code, None))
                    if success and not found:
                        examples["minh_hoa"] = {"summary": "⚠ Ví dụ minh họa, chưa gọi thật",
                                                "value": ILLUSTRATIVE_SUCCESS[(method, path)]}
                    if not found and not any(c[:3] == (method, path, status) for c in cases):
                        cases.append((method, path, status, "", None))
                    media["examples"] = dict(sorted(examples.items(),
                                                    key=lambda e: e[1]["summary"].startswith("⚠")))
                    continue
                # Response không phải JSON (204, 404 rỗng, PDF): ghi minh chứng vào mô tả.
                if not found:
                    cases.append((method, path, status, "", None))
                for record in found:
                    cases.append((method, path, status, record["code"], record))
                    response["description"] += (f"\n\n{mark} Đã gọi thật: `{request_line(record)}` → "
                                                f"HTTP {status} ({record['note']}).")
                    reply = record["response"]
                    if isinstance(reply, dict) and reply.get("headers"):
                        response["description"] += " " + "; ".join(
                            f"{k}: {v}" for k, v in reply["headers"].items() if k.startswith("Content-"))
            for ctype, values in request_examples.items():
                content_types[ctype]["examples"] = dict(sorted(values.items(), key=lambda e: e[0] != "thanh_cong"))
    return cases


def write_report(spec, cases, captured_at):
    def cell(value):
        return str(value).replace("|", "\\|").replace("\n", " ")

    operations = [(m, p, op) for p, item in spec["paths"].items() for m, op in item.items()]
    real = sum(1 for c in cases if c[4])
    succeeded = {(c[0], c[1]) for c in cases if c[4] and c[2].startswith("2")}
    lines = [
        "# Minh chứng gọi API", "",
        f"Thu lúc {captured_at} từ backend chạy với database tạm. "
        "File này được sinh tự động bởi `.tools/enrich_openapi.py`, không sửa tay.", "",
        f"- Số API: **{len(operations)}**; có ca thành công đã gọi thật: **{len(succeeded)}**.",
        f"- Số ca (HTTP status + mã lỗi): **{len(cases)}**; đã gọi thật: **{real}**; "
        f"chưa tái hiện được: **{len(cases) - real}**.",
        "- Token và mật khẩu đã được che; danh sách rút còn 2 phần tử. Phản hồi đầy đủ nằm trong "
        "`examples.json` và Swagger UI.", "",
    ]
    for tag in spec["tags"]:
        lines += [f"## {tag['name']}", ""]
        for method, path, op in operations:
            if op["tags"][0] != tag["name"]:
                continue
            lines += [f"### {method.upper()} `{path}`", "", op["summary"], "",
                      "| HTTP | Mã lỗi | Tình huống | Request đã gọi | Xác thực | Phản hồi (rút gọn) |",
                      "|---|---|---|---|---|---|"]
            for _, _, status, code, record in sorted(
                    (c for c in cases if c[:2] == (method, path)), key=lambda c: (c[2], c[3])):
                if record is None:
                    row = [status, code or "—", "⚠ chưa tái hiện được", "—", "—", "—"]
                else:
                    reply = record["response"]
                    text = "(không có body)" if reply is None else json.dumps(reply, ensure_ascii=False)
                    if len(text) > 150:
                        text = text[:150] + "…"
                    row = [status, code or "—", record["note"], f"`{request_line(record)}`",
                           record["request"]["auth"], f"`{text}`"]
                lines.append("| " + " | ".join(cell(v) for v in row) + " |")
            lines.append("")
    (OUT / "api-evidence.md").write_text("\n".join(lines), encoding="utf-8", newline="\n")
    print(f"cases={len(cases)} captured={real} illustrative={len(cases) - real} successOps={len(succeeded)}")
    for method, path, status, code, record in cases:
        if record is None:
            print("  chưa tái hiện:", method.upper(), path, status, code)


def mark_response_fields_required(spec):
    """Jackson luôn ghi mọi field của DTO response (kể cả null), nên đánh dấu required."""
    schemas = spec["components"]["schemas"]
    seen = set()

    def walk(node):
        if isinstance(node, dict):
            target = node.get("$ref", "").rpartition("/")[2]
            if target and target in schemas and target not in seen:
                seen.add(target)
                walk(schemas[target])
            for value in node.values():
                walk(value)
        elif isinstance(node, list):
            for value in node:
                walk(value)

    for item in spec["paths"].values():
        for op in item.values():
            for status, response in op["responses"].items():
                if status.startswith("2"):
                    walk(response)
    for name in seen:
        schema = schemas[name]
        if name.startswith("Page") or name == "SortObject" or "properties" not in schema:
            continue
        schema["required"] = list(schema["properties"])


def main():
    spec = load(SOURCE)
    actual = {(m, p) for p, item in spec["paths"].items() for m in item if m in METHODS}
    undocumented, stale = sorted(actual - set(OPERATIONS)), sorted(set(OPERATIONS) - actual)
    if undocumented or stale:
        sys.exit(f"OPERATIONS lệch với backend.\n  Chưa khai báo: {undocumented}\n  Không còn tồn tại: {stale}")

    spec["openapi"] = "3.1.0"
    spec["info"] = {
        "title": "LMS API — Hệ thống thư viện điện tử",
        "version": "1.1.0",
        "description": (
            "REST API của hệ thống thư viện điện tử (nhóm 6, INT3505E).\n\n"
            "**Client:** `frontend/main-web` (bạn đọc, cổng 5173) và `frontend/admin-web` "
            "(quản trị, cổng 5175).\n\n"
            "**Xác thực:** JWT tự ký (HS256). Access token 15 phút, refresh token 7 ngày; gửi qua "
            "`Authorization: Bearer <accessToken>`.\n\n"
            "**Phân quyền:** `/api/v1/public/**` và `/api/v1/reader/**` công khai (reader dùng canary token trong "
            "URL); `/api/v1/admin/**` yêu cầu role ADMIN; các nhóm còn lại yêu cầu đăng nhập. Endpoint công khai "
            "vẫn trả `401` nếu request gửi kèm Bearer token không hợp lệ.\n\n"
            "**Ví dụ:** ✅/❌ là request và response đã gọi thật; ⚠ là ví dụ minh họa chưa tái hiện được.\n\n"
            "**Lỗi:** lỗi nghiệp vụ, validation body và xác thực trả `ApiError` với `code` ổn định. Tham số URL "
            "sai kiểu hoặc thiếu tham số bắt buộc trả cấu trúc mặc định của Spring (`SpringError`).\n\n"
            "**Phân trang:** `page` (0-based), `size`, `sort=field,asc|desc`; response kiểu Spring `Page`."
        ),
    }
    spec["servers"] = [{"url": "http://localhost:8080", "description": "Môi trường dev local (Spring Boot)"}]
    spec["tags"] = [{"name": name, "description": desc} for name, desc in TAGS]

    components = spec.setdefault("components", {})
    components["securitySchemes"] = {"bearerAuth": {
        "type": "http", "scheme": "bearer", "bearerFormat": "JWT",
        "description": "Access token JWT nhận từ /api/v1/public/auth/login hoặc /google.",
    }}
    schemas = components["schemas"]
    patch_schemas(schemas)
    schemas["ApiError"] = {
        "type": "object", "description": "Cấu trúc lỗi của lỗi nghiệp vụ, validation và xác thực.",
        "required": ["status", "code", "message", "timestamp"],
        "properties": {
            "status": {"type": "integer", "format": "int32"},
            "code": {"type": "string", "enum": sorted(ERRORS)},
            "message": {"type": "string"},
            "timestamp": {"type": "string", "format": "date-time"},
            "fieldErrors": {"type": "object", "additionalProperties": {"type": "string"},
                            "description": "Chỉ có khi validation body thất bại: tên field → thông điệp."},
        },
    }
    schemas["SpringError"] = {
        "type": "object", "description": "Cấu trúc lỗi mặc định của Spring Boot.",
        "required": ["timestamp", "status", "error", "path"],
        "properties": {
            "timestamp": {"type": "string", "format": "date-time"},
            "status": {"type": "integer", "format": "int32"},
            "error": {"type": "string"},
            "path": {"type": "string"},
        },
    }

    paths = {}
    for (method, path), (tag, summary, codes, description) in OPERATIONS.items():
        op = spec["paths"][path][method]
        op["tags"] = [TAGS[tag][0]]
        op["summary"] = summary
        if description:
            op["description"] = description
        op["parameters"] = patch_parameters(method, path, op)
        for status, response in op["responses"].items():
            response["description"] = {"200": "Thành công", "201": "Tạo mới thành công",
                                       "202": "Đã ghi nhận", "204": "Không có nội dung trả về"}[status]
            if "content" in response:
                response["content"] = {"application/json": next(iter(response["content"].values()))}
        patch_special(method, path, op)
        add_errors(method, path, op, codes)
        for status, note in KNOWN_DEFECTS.get((method, path), {}).items():
            op["responses"][status] = {"description": note, "content": {
                "application/json": {"schema": ref("SpringError")}}}
        op["responses"] = dict(sorted(op["responses"].items()))
        if not op["parameters"]:
            del op["parameters"]
        # Giữ thứ tự khai báo để tài liệu đọc theo nhóm.
        paths.setdefault(path, {})[method] = {
            k: op[k] for k in ("tags", "summary", "description", "operationId", "security",
                               "parameters", "requestBody", "responses") if k in op
        }
    spec["paths"] = paths
    mark_response_fields_required(spec)
    schemas.pop("Pageable", None)  # đã được tách thành page/size/sort
    spec = {k: spec[k] for k in ("openapi", "info", "servers", "tags", "paths", "components")}
    if EVIDENCE.exists():
        evidence = json.loads(EVIDENCE.read_text(encoding="utf-8"))
        write_report(spec, attach_examples(spec, evidence["records"]), evidence["capturedAt"])
    else:
        print("CẢNH BÁO: chưa có docs/api/examples.json, spec sẽ không có ví dụ đã gọi thật.")

    class NoAlias(yaml.SafeDumper):
        def ignore_aliases(self, data):
            return True

    OUT.mkdir(parents=True, exist_ok=True)
    json_text = json.dumps(spec, ensure_ascii=False, indent=2)
    (OUT / "openapi.json").write_text(json_text + "\n", encoding="utf-8", newline="\n")
    (OUT / "openapi.yaml").write_text(
        yaml.dump(spec, Dumper=NoAlias, allow_unicode=True, sort_keys=False, width=120),
        encoding="utf-8", newline="\n")

    STATIC_COPY.parent.mkdir(parents=True, exist_ok=True)
    # Bản cho Swagger UI gọi đúng máy chủ đang phục vụ nó, dù đổi cổng hay truy cập qua IP khác.
    served = {**spec, "servers": [{"url": "/", "description": "Backend đang phục vụ Swagger UI"}]}
    STATIC_COPY.write_text(json.dumps(served, ensure_ascii=False, indent=2) + "\n", encoding="utf-8", newline="\n")
    ops = sum(len(item) for item in paths.values())
    print(f"paths={len(paths)} operations={ops} schemas={len(schemas)} tags={len(TAGS)}")
    print("wrote", OUT / "openapi.json", OUT / "openapi.yaml")


if __name__ == "__main__":
    main()
