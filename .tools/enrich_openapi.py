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

import openapi_descriptions as docs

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
    "ADMIN_HIERARCHY_FORBIDDEN": (403, "you do not have permission to manage this admin account"),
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
    "LEAK_INVESTIGATION_NOT_FOUND": (404, "leak investigation not found"),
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
    # Đọc thử PDF và truy vết ảnh đọc thử (ErrorCode.java).
    "PREVIEW_UNAVAILABLE": (404, "Sách chưa có bản đọc thử PDF."),
    "PREVIEW_PDF_ERROR": (500, "Không thể đọc bản PDF xem trước."),
    "PREVIEW_ANALYSIS_BUSY": (503, "Hệ thống đang phân tích ảnh. Vui lòng thử lại."),
    "PREVIEW_ANALYSIS_ERROR": (500, "Không thể hoàn tất phân tích ảnh."),
    "PREVIEW_EXPIRED": (410, "Phiên đọc thử đã hết hạn."),
    "PREVIEW_PAGE_NOT_FOUND": (404, "Không có trang này trong bản đọc thử."),
    "PREVIEW_CODE_INVALID": (400, "Mã phiên phải gồm 12 ký tự hex (0–9, a–f)."),
    "PREVIEW_IMAGE_INVALID": (400, "Không đọc được dấu nhận diện từ ảnh PNG."),
    "PREVIEW_IMAGE_AMBIGUOUS": (400, "Ảnh chứa mã của nhiều phiên đọc thử."),
    "PREVIEW_IMAGE_TOO_LARGE": (413, "Ảnh PNG vượt giới hạn 10 MB hoặc 12 triệu pixel."),
    "PREVIEW_SESSION_NOT_FOUND": (404, "Không tìm thấy phiên đọc thử trong nhật ký."),
    "PREVIEW_QUOTA_EXHAUSTED": (403, "the free preview time for this book has been used up"),
    # Báo cáo rò rỉ (khiếu nại).
    "COMPLAINT_NOT_FOUND": (404, "complaint not found"),
    "COMPLAINT_TOO_MANY_PENDING": (429, "too many complaints from this email are waiting for review"),
    "COMPLAINT_IMAGE_INVALID": (400, "evidence must be a PNG, JPEG or WebP image up to 5 MB"),
    "COMPLAINT_ALREADY_RESOLVED": (409, "this complaint has already been resolved"),
    "EMAIL_VERIFICATION_DELIVERY_FAILED": (
        503, "verification email could not be delivered; request a new email and try again"),
    # Lỗi proxy sang ai-leak-predictor (LeakPredictionException); message 503 có thể là chi tiết do AI trả về.
    "AI_SERVICE_AUTH_FAILED": (
        502, "AI leak predictor rejected the internal API key; AI_LEAK_INTERNAL_API_KEY must match INTERNAL_API_KEY"),
    "AI_SERVICE_ERROR": (502, "AI leak predictor returned HTTP 500"),
    "AI_SERVICE_NOT_CONFIGURED": (503, "AI leak predictor is not configured (set AI_LEAK_INTERNAL_API_KEY)"),
    "AI_SERVICE_UNREACHABLE": (503, "AI leak predictor is unreachable or timed out"),
    "AI_ANALYSIS_UNAVAILABLE": (503, "AI analysis is temporarily unavailable"),
}
STATUS_TITLE = {
    400: "Yêu cầu không hợp lệ", 401: "Chưa xác thực", 403: "Bị từ chối", 404: "Không tìm thấy",
    409: "Xung đột trạng thái", 410: "Không còn hiệu lực", 413: "Tệp quá lớn",
    415: "Sai loại tệp", 422: "Vi phạm quy tắc nghiệp vụ", 429: "Vượt giới hạn tần suất",
    500: "Lỗi xử lý phía máy chủ",
    502: "Dịch vụ phía sau trả lỗi", 503: "Dịch vụ tạm thời không khả dụng",
    504: "Hết thời gian chờ dịch vụ phía sau",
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
    ("Quản trị — Điều tra rò rỉ",
     "Xếp hạng nghi vấn theo điểm Re(w) kèm nhận định AI (chuyển tiếp sang ai-leak-predictor), đọc chữ watermark "
     "trên ảnh rò bằng AI, và lịch sử các lần chạy."),
    ("Đọc thử PDF",
     "Bản đọc thử dựng thành ảnh phía server: mỗi phiên gắn canary token, chữ watermark, mã QR nhìn thấy và dấu "
     "V6 vô hình. Bắt đầu phiên cần đăng nhập; các trang tải bằng header `X-Preview-Token`."),
    ("Báo cáo rò rỉ (bạn đọc)",
     "Gửi báo cáo nội dung sách bị lộ kèm ảnh bằng chứng (không cần đăng nhập), tra trạng thái bằng mã + email, "
     "và xem các báo cáo của chính mình."),
    ("Quản trị — Báo cáo rò rỉ", "Danh sách, chi tiết, ảnh bằng chứng và xác nhận/bác bỏ báo cáo rò rỉ."),
    ("Quản trị — Truy vết ảnh đọc thử",
     "Nhật ký phiên đọc thử và truy vết ảnh rò: đọc QR/dấu nhận diện, đối chiếu dấu V6, tra theo vân tay phiên "
     "hoặc canary token, lấy trang gốc để so sánh."),
    ("Quản trị — Page-Matching",
     "Chuyển tiếp sang dịch vụ Page-Matching (Python): nhận diện tài liệu và trang từ ảnh, căn chỉnh ảnh về "
     "trang gốc, đọc mã QR, lấy ảnh trang chuẩn."),
    ("Quản trị — Thử nghiệm V6 (chỉ profile dev)",
     "Công cụ thử nghiệm dấu vô hình V6. Controller chỉ được nạp khi chạy profile `dev`; môi trường thật không "
     "có các endpoint này."),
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
    ("get", "/api/v1/public/categories"): (1, "Danh sách thể loại đang có sách", [], None),
    ("get", f"{PUB}/{{bookId}}"): (1, "Chi tiết một cuốn sách", ["BOOK_NOT_FOUND"], None),
    ("get", f"{PUB}/{{bookId}}/reviews"): (2, "Đánh giá công khai của một cuốn sách", ["BOOK_NOT_FOUND"],
        "Chỉ trả đánh giá `VISIBLE`."),
    ("get", f"{PUB}/{{bookId}}/reviews/stats"): (2, "Thống kê điểm đánh giá của sách", ["BOOK_NOT_FOUND"], None),

    ("get", ME): (3, "Thông tin người dùng đang đăng nhập", [], None),
    ("patch", ME): (3, "Cập nhật họ tên của tôi", [], None),
    ("put", f"{ME}/password"): (3, "Đổi mật khẩu (thu hồi các phiên khác)",
        ["PASSWORD_MISMATCH", "GOOGLE_ACCOUNT_ONLY"], None),

    ("get", f"{ME}/loans"): (4, "Lịch sử mượn của tôi (lọc theo trạng thái)", [], None),
    ("post", f"{ME}/loans"): (4, "Mượn một cuốn sách",
        ["BOOK_NOT_FOUND", "LOAN_ALREADY_OPEN", "BOOK_RETIRED", "NO_COPIES_AVAILABLE"], "Hạn trả: 14 ngày."),
    ("put", f"{ME}/loans/{{loanId}}/return-request"): (4, "Gửi yêu cầu trả sách",
        ["LOAN_NOT_FOUND", "LOAN_ALREADY_CLOSED"],
        "Chuyển sang `PENDING_RETURN`, chờ admin xác nhận. Gửi lại không đổi gì thêm (idempotent). Lượt mượn "
        "của người khác trả `404`."),
    ("post", f"{ME}/loans/{{loanId}}/renewals"): (4, "Gia hạn lượt mượn (tối đa 1 lần)",
        ["LOAN_NOT_FOUND", "LOAN_NOT_RENEWABLE", "RENEWAL_LIMIT_REACHED"],
        "Mỗi lần gia hạn là một bản ghi mới: trả `201` kèm lượt mượn với hạn trả mới (cộng thêm 14 ngày)."),

    ("get", f"{ME}/books/{{bookId}}/reading-access"): (5, "Kiểm tra quyền đọc/preview của sách",
        ["BOOK_NOT_FOUND"], None),
    ("post", f"{ME}/books/{{bookId}}/reading-links"): (5, "Cấp link đọc PDF có canary token",
        ["BOOK_NOT_FOUND", "BOOK_FILE_NOT_AVAILABLE", "LOAN_REQUIRED", "RATE_LIMITED"],
        "`READ` cần lượt mượn đang mở và tệp `FULL`; `PREVIEW` cần tệp `PREVIEW`. Thời hạn mặc định: READ 30 phút, PREVIEW 15 phút. Giới hạn mặc định 10 lần/phút cho mỗi cặp người dùng–sách. Trả `201`."),

    ("get", "/api/v1/reader/files/{token}"): (6, "Stream PDF theo canary token",
        ["CANARY_TOKEN_NOT_FOUND", "CANARY_ACCESS_FORBIDDEN", "CANARY_TOKEN_EXPIRED",
         "CANARY_TOKEN_REVOKED", "CANARY_FILE_UNAVAILABLE", "RATE_LIMITED"],
        "Token trong URL chính là credential. Quyền đọc được kiểm tra lại ở mỗi request. Giới hạn mặc định 120 request/phút/token. `Range` không hợp lệ bị bỏ qua và trả toàn bộ tệp."),
    ("post", "/api/v1/reader/files/{token}/events"): (6, "Ghi sự kiện đọc (mở/đóng/tải lại/đáng ngờ)",
        ["VALIDATION_FAILED"],
        "Gửi dạng form để dùng được `navigator.sendBeacon`. Token không tồn tại hoặc vượt giới hạn (mặc định 120/phút) vẫn trả `204` và không ghi gì."),

    ("post", f"{ME}/reviews"): (7, "Viết đánh giá sách đã mượn và đã trả",
        ["BOOK_NOT_FOUND", "REVIEW_ALREADY_EXISTS", "REVIEW_NOT_ELIGIBLE", "COMMENT_LENGTH_INVALID"],
        "Body gồm `bookId` của sách được đánh giá. Trả `201`."),
    ("get", f"{ME}/books/{{bookId}}/review-eligibility"): (7, "Kiểm tra điều kiện viết đánh giá",
        ["BOOK_NOT_FOUND"], None),
    ("get", f"{ME}/reviews"): (7, "Danh sách đánh giá của tôi", [],
        "Có `bookId` thì chỉ trả đánh giá của tôi cho sách đó (trang có 0 hoặc 1 phần tử)."),
    ("put", f"{ME}/reviews/{{reviewId}}"): (7, "Sửa đánh giá của tôi",
        ["REVIEW_NOT_FOUND", "REVIEW_FORBIDDEN", "REVIEW_INACTIVE", "COMMENT_LENGTH_INVALID"], None),
    ("delete", f"{ME}/reviews/{{reviewId}}"): (7, "Xóa đánh giá của tôi",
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
    ("patch", f"{ADM}/books/{{bookId}}"): (9, "Ngừng lưu hành hoặc kích hoạt lại sách", ["BOOK_NOT_FOUND"],
        "Body `{\"status\": \"RETIRED\"}` để ngừng lưu hành, `{\"status\": \"ACTIVE\"}` để kích hoạt lại."),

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
    ("post", f"{ADM}/category-merges"): (11, "Gộp thể loại vào thể loại khác",
        ["CATEGORY_NOT_FOUND", "CATEGORY_MERGE_SAME"],
        "Thể loại `sourceId` bị xóa; sách chuyển sang `targetId`. Trả thể loại đích."),

    ("get", f"{ADM}/loans"): (12, "Danh sách lượt mượn (lọc theo trạng thái)", [], None),
    ("get", f"{ADM}/loans/{{loanId}}"): (12, "Chi tiết lượt mượn", ["LOAN_NOT_FOUND"], None),
    ("patch", f"{ADM}/loans/{{loanId}}"): (12, "Xác nhận trả sách, báo mất hoặc thu hồi sách đã mất",
        ["LOAN_NOT_FOUND", "LOAN_ALREADY_CLOSED", "ALL_COPIES_ALREADY_AVAILABLE", "NO_BORROWED_COPY",
         "VALIDATION_FAILED"],
        "Body `{\"status\": ...}`. `RETURNED`: xác nhận đã nhận sách; nếu lượt mượn đang `LOST` thì là thu hồi "
        "sách đã tìm lại. `LOST`: báo mất sách. Trạng thái khác do hệ thống tự chuyển nên trả `400`."),
    ("delete", f"{ADM}/loans/{{loanId}}/return-request"): (12, "Từ chối yêu cầu trả sách",
        ["LOAN_NOT_FOUND", "LOAN_NOT_PENDING_RETURN"],
        "Lượt mượn quay về `ACTIVE`, hoặc `OVERDUE` nếu đã quá hạn. Trả lượt mượn sau khi cập nhật."),
    ("post", f"{ADM}/loans/overdue-scans"): (12, "Quét và đánh dấu các lượt mượn quá hạn", [],
        "Mỗi lần gọi là một lượt quét: lượt mượn `ACTIVE` đã quá hạn chuyển sang `OVERDUE`. Trả `{\"updated\": n}`."),
    ("get", f"{ADM}/users/{{userId}}/loans"): (12, "Lịch sử mượn của một người dùng", [],
        "`userId` không tồn tại trả trang rỗng."),

    ("get", f"{ADM}/users"): (13, "Tìm kiếm người dùng (lọc trạng thái, vai trò)", [], None),
    ("get", f"{ADM}/users/{{userId}}"): (13, "Chi tiết người dùng", USER_404, None),
    ("patch", f"{ADM}/users/{{userId}}"): (13, "Khóa/mở khóa tài khoản hoặc đổi vai trò",
        USER_404 + ["ADMIN_HIERARCHY_FORBIDDEN", "CANNOT_SUSPEND_SELF", "CANNOT_SUSPEND_LAST_ACTIVE_ADMIN",
                    "CANNOT_DEMOTE_SELF", "CANNOT_DEMOTE_LAST_ACTIVE_ADMIN", "VALIDATION_FAILED"],
        "Body có ít nhất một trong hai trường. `status`: `SUSPENDED` khóa tài khoản (đồng thời thu hồi mọi phiên), "
        "`ACTIVE` mở khóa. `role`: `ADMIN` cấp quyền, `USER` hạ quyền. Gửi cả hai thì trạng thái được áp trước."),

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
    ("get", f"{ADM}/canary-tokens/matches"): (15, "Tra cứu theo token, URL hoặc tiền tố",
        ["VALIDATION_FAILED"], "Tiền tố cần ít nhất 6 ký tự, trả tối đa 20 token."),
    ("patch", f"{ADM}/canary-tokens/{{tokenId}}"): (15, "Thu hồi một canary token",
        ["CANARY_TOKEN_NOT_FOUND", "VALIDATION_FAILED"],
        "Body `{\"status\": \"REVOKED\", \"reason\": ...}`; `status` chỉ nhận `REVOKED`, `reason` mặc định `ADMIN`."),
    ("post", f"{ADM}/canary-token-revocations"): (15, "Thu hồi mọi token của một người dùng", [],
        "Mỗi lần gọi là một lượt thu hồi hàng loạt. Có `bookId` thì chỉ thu hồi token của sách đó. Lý do ghi "
        "nhận là `SUSPENDED`. Trả số token đã thu hồi."),

    ("get", f"{ADM}/security-events"): (16, "Danh sách sự kiện bảo mật (lọc, phân trang)", [], None),

    ("get", f"{ADM}/reviews"): (17, "Danh sách toàn bộ đánh giá", [], None),
    ("patch", f"{ADM}/reviews/{{reviewId}}"): (17, "Ẩn hoặc khôi phục đánh giá",
        ["REVIEW_NOT_FOUND", "VALIDATION_FAILED"],
        "Body `{\"status\": \"HIDDEN_BY_ADMIN\"}` để ẩn, `{\"status\": \"VISIBLE\"}` để khôi phục. Trả `204`."),
    ("delete", f"{ADM}/reviews/{{reviewId}}"): (17, "Xóa đánh giá", ["REVIEW_NOT_FOUND"], None),

    ("post", f"{ADM}/leak-investigations"): (18, "Xếp hạng nghi vấn rò rỉ (Re(w) + nhận định AI)",
        ["CANARY_TOKEN_NOT_FOUND", "RATE_LIMITED", "AI_SERVICE_AUTH_FAILED", "AI_SERVICE_ERROR",
         "AI_SERVICE_NOT_CONFIGURED", "AI_SERVICE_UNREACHABLE", "AI_ANALYSIS_UNAVAILABLE"],
        "Body và phản hồi dùng snake_case, theo hợp đồng của ai-leak-predictor. Body tùy chọn và mọi trường "
        "trong body đều tùy chọn: mặc định 30 ngày gần nhất, top 10. Thứ hạng do code tính theo Re(w) (thang 0–100); "
        "Gemini chỉ thêm `risk_level`, `confidence`, `reasoning` và phân tích bằng chứng, không đổi thứ tự. "
        "`direct_match_token_id` là canary token đọc được trên ảnh rò: người đọc của token đứng đầu với "
        "`direct_match: true`; chưa có `book_id` thì lấy sách của token, `book_id` khác sách của token trả `400`. "
        "`page_number` và `captured_at` là tín hiệu ảnh rò (tùy chọn). Giới hạn mặc định 5 lần/phút/admin. Mỗi lần "
        "thành công được lưu vào lịch sử: trả `201`, `Location` trỏ tới bản đã lưu (lưu thất bại thì vẫn trả kết quả "
        "với `200`, không có `Location`)."),
    ("get", f"{ADM}/leak-investigations"): (18, "Lịch sử điều tra rò rỉ (phân trang)",
        ["VALIDATION_FAILED"], "Mới nhất trước, 20 dòng mỗi trang. Danh sách không kèm `result`."),
    ("get", f"{ADM}/leak-investigations/{{id}}"): (18, "Chi tiết một lần điều tra rò rỉ",
        ["LEAK_INVESTIGATION_NOT_FOUND"], "`result` là nguyên phản hồi đã lưu khi tạo lần điều tra."),
    ("post", f"{ADM}/watermark-readings"): (18, "Đọc chữ watermark trên ảnh rò bằng AI và tìm token khớp",
        ["VALIDATION_FAILED", "RATE_LIMITED", "AI_SERVICE_AUTH_FAILED", "AI_SERVICE_ERROR",
         "AI_SERVICE_NOT_CONFIGURED", "AI_SERVICE_UNREACHABLE", "AI_ANALYSIS_UNAVAILABLE"],
        "Body là nguyên ảnh (PNG, JPEG hoặc WebP, tối đa 10 MB). Gemini đọc email, mã CNR và thời điểm trên "
        "lớp chữ watermark; backend tra canary token theo email hoặc mã (khớp `FULL` chính xác, khớp `PARTIAL` "
        "khi chứa chuỗi con từ 3 ký tự không phân biệt hoa thường) và trả tối đa 10 ứng viên. Dùng chung hạn mức với "
        "`POST /leak-investigations`. AI chỉ đọc chữ; việc xác định người do cơ sở dữ liệu quyết định."),

    ("post", f"{ME}/books/{{bookId}}/external-previews"): (5, "Cấp canary cho bản đọc thử Google Books",
        ["BOOK_NOT_FOUND", "PREVIEW_QUOTA_EXHAUSTED", "RATE_LIMITED"],
        "Bản đọc thử Google Books không có tệp PDF để phát: token chỉ dùng để ghi hành vi đọc. Phản hồi kèm "
        "mã phiên (`fingerprint`) và ma trận QR (`qrRows`) để trình duyệt vẽ lên lớp phủ, nhờ đó ảnh chụp vẫn "
        "truy vết được. Gọi `GET /reader/files/{token}` bằng token này trả `403`. Trả `201`."),

    ("get", f"{PUB}/{{bookId}}/preview/source"): (19, "Sách có bản đọc thử PDF hay không", ["BOOK_NOT_FOUND"],
        "Trả `{\"hasPdf\": true|false}`. Không có PDF thì giao diện dùng bản đọc thử Google Books."),
    ("post", f"{PUB}/{{bookId}}/preview/sessions"): (19, "Bắt đầu phiên đọc thử PDF",
        ["UNAUTHORIZED", "ACCOUNT_DISABLED", "BOOK_NOT_FOUND", "PREVIEW_UNAVAILABLE", "PREVIEW_QUOTA_EXHAUSTED",
         "PREVIEW_PDF_ERROR", "RATE_LIMITED"],
        "Bắt buộc gửi Bearer token dù đường dẫn nằm dưới `/public`: mọi phiên phải gắn với một người dùng. "
        "Backend chụp lại phiên bản PDF gốc, ghi cấu hình nhúng V6, cấp canary token mục đích PREVIEW (15 phút) "
        "và trả `token` để tải từng trang."),
    ("get", f"{PUB}/{{bookId}}/preview/pages/{{pageNumber}}"): (19, "Tải một trang đọc thử (ảnh PNG đã đánh dấu)",
        ["FORBIDDEN", "BOOK_NOT_FOUND", "PREVIEW_EXPIRED", "PREVIEW_PAGE_NOT_FOUND", "PREVIEW_PDF_ERROR"],
        "Gửi `X-Preview-Token` lấy từ `/preview/sessions`. Trang được dựng phía server kèm chữ watermark, mã "
        "QR và dấu V6; trình duyệt không nhận tệp PDF gốc."),
    ("post", f"{PUB}/{{bookId}}/preview/events"): (19, "Ghi sự kiện trong phiên đọc thử",
        ["VALIDATION_FAILED", "FORBIDDEN", "PREVIEW_EXPIRED"],
        "Body (text/plain) là token phiên đọc thử. `event` chỉ nhận `CLOSE`, `RELOAD`, `SUSPICIOUS` (giá trị khác "
        "trả `403`). Khi `event=SUSPICIOUS`, `reason` mặc định `right-click` và chỉ nhận một trong các lý do hợp lệ; "
        "phiên hết hạn trả `410`."),

    ("post", "/api/v1/public/complaints"): (20, "Gửi báo cáo nội dung bị rò rỉ kèm ảnh bằng chứng",
        ["VALIDATION_FAILED", "COMPLAINT_IMAGE_INVALID", "BOOK_FILE_TOO_LARGE", "COMPLAINT_TOO_MANY_PENDING",
         "RATE_LIMITED"],
        "Không cần đăng nhập, nên người đang bị khóa tài khoản vẫn gửi được. Ảnh bằng chứng bắt buộc (PNG, JPEG "
        "hoặc WebP, tối đa 5 MB; request vượt giới hạn multipart 50 MB trả `413`). Mỗi email có tối đa 5 báo cáo "
        "đang chờ xử lý. Trả `201` kèm mã tra cứu dạng `KN-XXXXXXXX`."),
    ("get", "/api/v1/public/complaints/{code}"): (20, "Tra trạng thái báo cáo bằng mã và email",
        ["COMPLAINT_NOT_FOUND"], "Mã (`KN-XXXXXXXX`) và `email` phải khớp cùng một báo cáo."),
    ("get", f"{ME}/complaints"): (20, "Các báo cáo rò rỉ của tôi", [],
        "Gồm báo cáo gửi khi đã đăng nhập và báo cáo gửi bằng cùng email."),
    ("get", f"{ME}/complaints/unread-count"): (20, "Số báo cáo có kết quả mới chưa xem", [],
        "Trả `{\"count\": n}`."),
    ("patch", f"{ME}/complaints"): (20, "Đánh dấu đã xem kết quả các báo cáo", ["VALIDATION_FAILED"],
        "Cập nhật hàng loạt: body `{\"unread\": false}`. Không hỗ trợ đánh dấu lại là chưa xem. Trả `204`."),

    ("get", f"{ADM}/complaints"): (21, "Danh sách báo cáo rò rỉ (phân trang)", ["VALIDATION_FAILED"],
        "Báo cáo đang chờ (`PENDING`) đứng trước, sau đó mới nhất trước. Lọc theo `status`."),
    ("get", f"{ADM}/complaints/{{id}}"): (21, "Chi tiết một báo cáo rò rỉ", ["COMPLAINT_NOT_FOUND"], None),
    ("get", f"{ADM}/complaints/{{id}}/image"): (21, "Tải ảnh bằng chứng của báo cáo", ["COMPLAINT_NOT_FOUND"],
        "Trả nguyên ảnh với Content-Type đã lưu (PNG, JPEG hoặc WebP) để đưa vào trang truy vết."),
    ("patch", f"{ADM}/complaints/{{id}}"): (21, "Xác nhận hoặc bác bỏ báo cáo rò rỉ",
        ["COMPLAINT_NOT_FOUND", "COMPLAINT_ALREADY_RESOLVED"],
        "`status` là `CONFIRMED` hoặc `DISMISSED`, kèm `adminResponse` gửi cho người báo cáo. Chỉ báo cáo đang "
        "`PENDING` mới xử lý được, mỗi báo cáo một lần."),

    ("get", f"{ADM}/preview-sessions"): (22, "Nhật ký phiên đọc thử (phân trang)", ["VALIDATION_FAILED"],
        "Lọc theo từ khóa `q`, khoảng thời gian `from`–`to` và `hasCanary` (phiên có gắn canary token)."),
    ("get", f"{ADM}/canary-tokens/{{tokenId}}/preview-sessions"): (22, "Các phiên đọc thử gắn với một canary token",
        [], None),
    ("get", f"{ADM}/preview-sessions/{{fingerprint}}"): (22, "Tra phiên đọc thử theo vân tay 12 ký tự hex",
        ["PREVIEW_CODE_INVALID", "PREVIEW_SESSION_NOT_FOUND"], None),
    ("post", f"{ADM}/preview-session-matches"): (22, "Tra phiên đọc thử từ ảnh PNG còn nguyên dấu nhận diện",
        ["PREVIEW_IMAGE_INVALID", "PREVIEW_IMAGE_AMBIGUOUS", "PREVIEW_IMAGE_TOO_LARGE", "PREVIEW_SESSION_NOT_FOUND"],
        "Body là nguyên ảnh PNG."),
    ("post", f"{ADM}/image-analyses"): (22, "Phân tích ảnh rò: đọc QR và đối chiếu dấu vô hình",
        ["VALIDATION_FAILED", "PREVIEW_CODE_INVALID", "PREVIEW_IMAGE_INVALID", "PREVIEW_IMAGE_TOO_LARGE",
         "PREVIEW_SESSION_NOT_FOUND", "PREVIEW_PAGE_NOT_FOUND", "PREVIEW_ANALYSIS_BUSY", "PREVIEW_ANALYSIS_ERROR"],
        "Body là nguyên ảnh PNG hoặc JPEG. `status` tổng hợp: `MATCH` (QR và dấu vô hình cùng chỉ một phiên), "
        "`QR_ONLY`, `DWT_ONLY`, `CONFLICT`, `NOT_DETECTED`. Có thể gợi ý phiên và trang tham chiếu. Kết quả "
        "chỉ được ghi vào kho bằng chứng nội bộ, không có API đọc lại, nên trả `200`."),
    ("post", f"{ADM}/v6-leak-checks"): (22, "Kiểm tra ảnh rò bằng dấu V6 (nhận diện trang + Z-score)",
        ["PREVIEW_IMAGE_INVALID", "PREVIEW_IMAGE_TOO_LARGE"],
        "Body là nguyên ảnh PNG hoặc JPEG. Backend nhờ Page-Matching nhận diện và căn chỉnh trang, rồi tính tương "
        "quan dấu V6 với từng phiên của trang đó so với mẫu đối chứng. Phản hồi là JSON tự do do bộ giải mã V6 "
        "trả về. Lỗi dịch vụ phía sau trả cấu trúc lỗi mặc định của Spring (`409`, `502`, `503`, `504`)."),
    ("get", f"{ADM}/books/{{bookId}}/pdf-versions/{{pdfVersion}}/pages/{{pageNumber}}"): (22, "Ảnh trang gốc để so với ảnh rò (theo sách, phiên bản PDF, trang)",
        [], None),
    ("get", f"{ADM}/preview-sessions/{{fingerprint}}/pages/{{pageNumber}}"): (22, "Ảnh trang gốc của một phiên đọc thử",
        ["PREVIEW_CODE_INVALID", "PREVIEW_SESSION_NOT_FOUND", "PREVIEW_PAGE_NOT_FOUND", "PREVIEW_PDF_ERROR"], None),

    ("post", f"{ADM}/page-matching/identifications"): (23, "Nhận diện tài liệu và số trang từ ảnh", [],
        "Body là nguyên ảnh PNG hoặc JPEG, tối đa 10 MB. `status` = `matched` thì có `documentId`, `pageNumber` "
        "và `canonicalImageUrl`. Lỗi dịch vụ Page-Matching trả cấu trúc lỗi mặc định của Spring."),
    ("post", f"{ADM}/page-matching/alignments"): (23, "Nhận diện trang và căn chỉnh ảnh về trang gốc", [],
        "Như `/identifications`, thêm `alignment` (ảnh đã căn chỉnh, mặt nạ vùng hợp lệ, ma trận biến đổi) khi khớp."),
    ("post", f"{ADM}/page-matching/qr-decodings"): (23, "Đọc mã QR nhìn thấy trên ảnh",
        ["PREVIEW_IMAGE_INVALID", "PREVIEW_IMAGE_TOO_LARGE"],
        "Body là nguyên ảnh PNG hoặc JPEG, tối đa 10 MB. Trả vân tay phiên đọc thử nếu đọc được và đường dẫn "
        "tới nhật ký phiên."),
    ("post", f"{ADM}/page-matching/documents/{{documentId}}/pages/{{pageNumber}}/preprocessings"): (23,
        "Tiền xử lý ảnh đã căn chỉnh theo một phương pháp", [],
        "Body là ảnh PNG đã căn chỉnh, tối đa 25 MB; `method` (query) chọn phương pháp. `documentId` là chuỗi 64 ký tự hex; sai định dạng trả `404`."),
    ("get", f"{ADM}/page-matching/documents/{{documentId}}/pages/{{pageNumber}}"): (23, "Ảnh trang chuẩn của tài liệu", [],
        "`documentId` là chuỗi 64 ký tự hex; sai định dạng hoặc số trang nhỏ hơn 1 trả `404`."),

    ("get", f"{ADM}/dev-v6/pages"): (24, "Danh sách trang có thể thử nghiệm V6", [], None),
    ("get", f"{ADM}/dev-v6/previews"): (24, "Các phiên thử nghiệm đã cấp cho một trang", [], None),
    ("post", f"{ADM}/dev-v6/previews"): (24, "Cấp một phiên thử nghiệm V6 cho một trang", [], "Trả `201`."),
    ("get", f"{ADM}/dev-v6/previews/{{session}}"): (24, "Ảnh trang đã nhúng dấu V6 của một phiên thử nghiệm", [], None),
    ("post", f"{ADM}/dev-v6/traces"): (24, "Truy vết ảnh chụp của một trang thử nghiệm bằng dấu V6",
        ["PREVIEW_IMAGE_INVALID", "PREVIEW_IMAGE_TOO_LARGE"],
        "Body là nguyên ảnh PNG hoặc JPEG. Phản hồi là JSON tự do do bộ giải mã V6 trả về."),
}

# Endpoint có trong backend nhưng chưa viết tài liệu: bỏ khỏi spec, liệt kê khi chạy để không bị quên.
# Hiện mọi endpoint đã có tài liệu; giữ cơ chế để endpoint mới không âm thầm lọt khỏi spec.
PENDING = set()

# Hành vi sai đã quan sát được: tài liệu ghi đúng thực tế cho tới khi backend được sửa.
# Hiện không còn: PUT sách đổi sang ISBN-13 của sách khác đã trả `409 ISBN13_ALREADY_EXISTS`.
KNOWN_DEFECTS = {}

# Các mã lỗi trả cấu trúc SpringError (ResponseStatusException / multipart thiếu phần bắt buộc).
SPRING_ERRORS = {
    ("post", "/api/v1/public/complaints"): {400: "Multipart thiếu phần bắt buộc trả cấu trúc `SpringError`."},
    ("post", f"{ADM}/v6-leak-checks"): {
        409: "Trang chưa có phiên thử nghiệm V6 (`DEV_V6_PREVIEW_REQUIRED`).",
        502: "Dịch vụ Page-Matching trả lỗi.",
        503: "Dịch vụ Page-Matching hoặc bộ giải mã V6 tạm thời không khả dụng.",
        504: "Hết thời gian chờ Page-Matching hoặc bộ giải mã V6.",
    },
    ("get", f"{ADM}/books/{{bookId}}/pdf-versions/{{pdfVersion}}/pages/{{pageNumber}}"): {
        400: "Tham số trang hoặc `pdfVersion` không hợp lệ (`DEV_V6_INVALID_PAGE`).",
        404: "Không tìm thấy trang chuẩn hoặc ảnh tham chiếu V6.",
    },
    ("post", f"{ADM}/page-matching/identifications"): {
        413: "Ảnh vượt giới hạn 10 MB.",
        415: "Sai kiểu MIME ảnh (chỉ nhận PNG hoặc JPEG).",
        422: "Ảnh hoặc tham số không xử lý được.",
        502: "Dịch vụ Page-Matching trả lỗi.",
        503: "Dịch vụ Page-Matching đang tắt hoặc không khả dụng.",
        504: "Hết thời gian chờ dịch vụ Page-Matching.",
    },
    ("post", f"{ADM}/page-matching/alignments"): {
        413: "Ảnh vượt giới hạn 10 MB.",
        415: "Sai kiểu MIME ảnh (chỉ nhận PNG hoặc JPEG).",
        422: "Ảnh hoặc tham số không xử lý được.",
        502: "Dịch vụ Page-Matching trả lỗi.",
        503: "Dịch vụ Page-Matching đang tắt hoặc không khả dụng.",
        504: "Hết thời gian chờ dịch vụ Page-Matching.",
    },
    ("post", f"{ADM}/page-matching/qr-decodings"): {
        413: "Ảnh vượt giới hạn 10 MB.",
    },
    ("post", f"{ADM}/page-matching/documents/{{documentId}}/pages/{{pageNumber}}/preprocessings"): {
        404: "`documentId` sai định dạng, `pageNumber < 1`, hoặc không tìm thấy trang/phương pháp.",
        413: "Ảnh vượt giới hạn 25 MB.",
        415: "Chỉ nhận ảnh PNG.",
        422: "Ảnh không hợp lệ hoặc sai kích thước/kênh màu.",
        502: "Dịch vụ Page-Matching trả lỗi.",
        503: "Dịch vụ Page-Matching đang bận, chưa có mô hình hoặc không khả dụng.",
        504: "Hết thời gian chờ dịch vụ Page-Matching.",
    },
    ("get", f"{ADM}/page-matching/documents/{{documentId}}/pages/{{pageNumber}}"): {
        404: "`documentId` sai định dạng, `pageNumber < 1`, hoặc không có trang trong chỉ mục.",
        502: "Dịch vụ Page-Matching trả lỗi.",
        503: "Dịch vụ Page-Matching đang tắt hoặc không khả dụng.",
        504: "Hết thời gian chờ dịch vụ Page-Matching.",
    },
    ("get", f"{ADM}/dev-v6/previews"): {
        400: "Tham số trang hoặc `pdfVersion` không hợp lệ (`DEV_V6_INVALID_PAGE`).",
        404: "Không tìm thấy trang chuẩn trong kho V6.",
    },
    ("post", f"{ADM}/dev-v6/previews"): {
        400: "Trang hoặc `pdfVersion` không hợp lệ (`DEV_V6_INVALID_PAGE`).",
        404: "Không tìm thấy trang chuẩn trong kho V6.",
        409: "Trang đã đạt giới hạn phiên thử nghiệm V6 (`DEV_V6_PREVIEW_LIMIT`).",
        503: "Bộ tạo dấu V6 đang bận hoặc lỗi xử lý.",
        504: "Hết thời gian chờ tạo phiên thử nghiệm V6.",
    },
    ("get", f"{ADM}/dev-v6/previews/{{session}}"): {
        400: "Tham số trang hoặc `pdfVersion` không hợp lệ (`DEV_V6_INVALID_PAGE`).",
        404: "Không tìm thấy trang chuẩn hoặc phiên thử nghiệm V6.",
        503: "Bộ tạo dấu V6 đang bận hoặc lỗi xử lý.",
        504: "Hết thời gian chờ dựng ảnh thử nghiệm V6.",
    },
    ("post", f"{ADM}/dev-v6/traces"): {
        400: "Tham số trang hoặc `pdfVersion` không hợp lệ (`DEV_V6_INVALID_PAGE`).",
        404: "Không tìm thấy trang chuẩn trong kho V6.",
        409: "Trang chưa có phiên thử nghiệm V6 (`DEV_V6_PREVIEW_REQUIRED`).",
        503: "Bộ giải mã V6 đang bận hoặc lỗi xử lý.",
        504: "Hết thời gian chờ truy vết dấu V6.",
    },
}

# Ca thành công không tự động gọi được (cần Google ID token thật).
_LEAK_SUSPECT = {
    "rank": 1, "direct_match": True, "conflict_flag": None,
    "user_id": "3fa85f64-5717-4562-b3fc-2c963f66afa6",
    "email": "reader@example.com", "full_name": "Nguyễn Văn A", "user_status": "ACTIVE",
    "deterministic_score": 41.7, "raw_score": 30.0, "max_session_score": 22.0, "suspicious_session_count": 2,
    "score_risk_level": "HIGH", "risk_level": "CRITICAL", "confidence": 0.8, "ai_above_score": True,
    "breakdown": {"screenshot": 15.0, "devtools": 8.0, "copy": 4.0}, "context_points": {"multi-ip": 3.0},
    "raw_counts": {"screenshot": 5, "devtools": 2, "copy": 2}, "capped_counts": {"screenshot": 3, "devtools": 2, "copy": 2},
    "detected_combinations": ["Mở DevTools ngay trước khi chụp màn hình"],
    "reasoning": "Chụp màn hình nhiều lần trong cùng phiên, đọc từ 3 IP khác nhau.",
    "evidence": [
        {"kind": "canary-match", "group": None, "label": "Mã canary trên ảnh rò khớp phiên đọc của người này",
         "points": 12.0, "count": 1, "strength": "very_strong"},
        {"kind": "behavior", "group": "screenshot", "label": "Chụp màn hình",
         "points": 15.0, "count": 3, "strength": "strong"},
        {"kind": "multi-ip", "group": None, "label": "Đọc từ 3 IP khác nhau",
         "points": 3.0, "count": 3, "strength": "medium"},
    ],
    "supporting_evidence": ["Khớp trực tiếp mã canary trên ảnh rò", "Chụp màn hình lặp lại 5 lần"],
    "missing_evidence": [],
    "conflicts": [],
    "suggested_checks": ["Đối chiếu nhật ký truy cập canary và ảnh bằng chứng khiếu nại"],
}
_LEAK_RESULT = {
    "window": {"from": "2026-11-01T00:00:00Z", "to": "2026-12-01T00:00:00Z",
               "book_id": "8c1f2a4e-1d2b-4c3d-9e8f-0a1b2c3d4e5f"},
    "total_candidates_evaluated": 4, "model": "gemini-3.8-flash",
    "summary": "Người đọc khớp trực tiếp có nhiều lần chụp màn hình; các người còn lại điểm thấp.",
    "consistency": "consistent",
    "image_signals": {"page_number": 12, "captured_at": "2026-11-30T08:00:00Z"},
    "unavailable_evidence": [],
    "ranked_suspects": [_LEAK_SUSPECT],
}
_LEAK_INVESTIGATION = {
    "id": "5b0c8e1a-7f3d-4a2b-9c1d-2e3f4a5b6c7d", "createdAt": "2026-12-01T03:15:00Z",
    "adminId": "1d2e3f4a-5b6c-7d8e-9f0a-1b2c3d4e5f6a", "adminEmail": "admin@example.com",
    "bookId": "8c1f2a4e-1d2b-4c3d-9e8f-0a1b2c3d4e5f", "bookTitle": "Clean Code",
    "directMatchTokenId": "7a8b9c0d-1e2f-4a3b-8c4d-5e6f7a8b9c0d",
    "windowFrom": "2026-11-01T00:00:00Z", "windowTo": "2026-12-01T00:00:00Z", "model": "gemini-3.8-flash",
    "candidateCount": 4, "suspectCount": 1, "topSuspectUserId": "3fa85f64-5717-4562-b3fc-2c963f66afa6",
    "topSuspectEmail": "reader@example.com", "topSuspectScore": 41.7,
    "summary": "Người đọc khớp trực tiếp có nhiều lần chụp màn hình; các người còn lại điểm thấp.",
}
ILLUSTRATIVE_SUCCESS = {
    ("post", f"{AUTH}/google"): {
        "accessToken": "<access-token>", "refreshToken": "<refresh-token>",
        "user": {"id": "3fa85f64-5717-4562-b3fc-2c963f66afa6", "fullName": "Nguyễn Văn A",
                 "email": "reader@example.com", "role": "USER"}},
    # Cần ai-leak-predictor và khóa Gemini nên chưa có trong lần thu minh chứng tự động.
    ("post", f"{ADM}/leak-investigations"): _LEAK_RESULT,
    ("get", f"{ADM}/leak-investigations"): {
        "content": [_LEAK_INVESTIGATION], "page": {"size": 20, "number": 0, "totalElements": 1, "totalPages": 1}},
    ("get", f"{ADM}/leak-investigations/{{id}}"): {**_LEAK_INVESTIGATION, "result": _LEAK_RESULT},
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
    "CanaryTokenDetail": "revokeReason createdIpAddress createdIpHash createdUaHash createdLocation file",
    "ClientLocationResponse": "ipVersion countryCode country region city latitude longitude timezone isp source",
    "ReadingAccessResponse": "loanId dueAt",
    "ReviewResponse": "comment",
    "ReviewEligibilityResponse": "reason",
    "SecurityEventResponse": "userId pageUrl bookId bookTitle details ipAddress userAgent",
    "ComplaintResponse": "reporterUserId bookId bookTitle sourceUrl description adminResponse resolvedByEmail resolvedAt",
    "ComplaintStatusResponse": "adminResponse resolvedAt",
    "MyComplaintResponse": "bookTitle adminResponse resolvedAt",
    "BookPreviewSessionResponse": "dwtLayout canaryCode",
    "BookPreviewLogResponse": "readerName confidencePercent canaryTokenId canaryCode",
    "BookPreviewAnalysisResponse": "session alignment coverage diagnostics",
    "Region": "fingerprint pageNumber correctedCodewords cell original",
    "AdminUserResponse": "promotedBy",
}
REVOKE_REASONS = ["RETURNED", "LOST", "SUSPENDED", "ADMIN", "PASSWORD_CHANGED"]
READ_EVENTS = ["OPEN", "CLOSE", "RELOAD", "SUSPICIOUS", "PAGE_VIEW"]
PREVIEW_EVENTS = ["CLOSE", "RELOAD", "SUSPICIOUS"]
PREVIEW_SUSPICIOUS_REASONS = [
    "right-click", "save-shortcut", "print-shortcut", "screenshot-key",
    "copy-shortcut", "select-all-shortcut", "copy",
]
LOAN_STATUS = ["ACTIVE", "RETURNED", "OVERDUE", "LOST", "PENDING_RETURN"]
COMPLAINT_STATUS = ["PENDING", "CONFIRMED", "DISMISSED"]
COMPLAINT_REASONS = ["FOUND_ONLINE", "SOCIAL_SHARE", "SOLD_COPY", "WATERMARK_SEEN", "OTHER"]
ENUMS = {
    ("BookResponse", "status"): ["ACTIVE", "RETIRED"],
    ("LoanResponse", "status"): LOAN_STATUS,
    ("ReviewResponse", "status"): ["VISIBLE", "HIDDEN_BY_ADMIN", "DELETED"],
    ("BookFileResponse", "status"): ["ACTIVE", "ARCHIVED"],
    ("FileRef", "kind"): ["PREVIEW", "FULL"],
    ("CanaryTokenDetail", "revokeReason"): REVOKE_REASONS,
    ("CanaryReadingEventResponse", "event"): READ_EVENTS,
    ("CanaryLookupResult", "matchType"): ["ID", "TOKEN", "URL", "PREFIX"],
    ("ComplaintResponse", "status"): COMPLAINT_STATUS,
    ("ComplaintStatusResponse", "status"): COMPLAINT_STATUS,
    ("MyComplaintResponse", "status"): COMPLAINT_STATUS,
    ("ComplaintResponse", "reason"): COMPLAINT_REASONS,
    ("MyComplaintResponse", "reason"): COMPLAINT_REASONS,
    ("Candidate", "codeMatch"): ["FULL", "PARTIAL", "NONE"],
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
    "LeakAnalysisRequest": {"from": "2026-11-01T00:00:00Z", "to": "2026-12-01T00:00:00Z",
                            "direct_match_token_id": "7a8b9c0d-1e2f-4a3b-8c4d-5e6f7a8b9c0d", "top_k": 10},
}
# DTO ghi với @JsonInclude(NON_NULL): field null bị bỏ hẳn, nên chỉ những field luôn có mới là required.
RESPONSE_REQUIRED = {
    # Khi không khớp trang, các field khác là null; alignment bị bỏ hẳn khi null (NON_NULL).
    "PageMatchResult": ["status", "documentId", "documentName", "pageNumber", "method", "canonicalImageUrl"],
    # rawDwtSamples là NON_NULL: bị bỏ khỏi JSON khi không có.
    "BookPreviewAnalysisResponse": ["analysisId", "status", "qrTokens", "dwtTokens", "qrRegions", "dwtRegions",
                                    "dwtChecked", "dwtStatus", "session", "distributions", "alignment", "coverage",
                                    "diagnostics"],
    "LeakInvestigationResponse": ["id", "createdAt", "windowFrom", "windowTo", "model", "candidateCount",
                                  "suspectCount", "summary"],
}
FIELD_DESCRIPTIONS = {
    ("LeakAnalysisRequest", "from"): "Đầu cửa sổ dữ liệu; mặc định `to` trừ 30 ngày.",
    ("LeakAnalysisRequest", "to"): "Cuối cửa sổ dữ liệu; mặc định thời điểm gọi.",
    ("LeakAnalysisRequest", "book_id"): "Chỉ xét người đọc sách này; bỏ trống là mọi sách.",
    ("LeakAnalysisRequest", "top_k"): "Số người xếp theo điểm, mặc định 10 (không tính người khớp trực tiếp).",
    ("LeakAnalysisRequest", "direct_match_token_id"):
        "Canary token đọc được trên ảnh rò. Token không tồn tại trả `404 CANARY_TOKEN_NOT_FOUND`.",
    ("LeakInvestigationResponse", "bookId"): "Bỏ trống khi lần chạy xét mọi sách hoặc sách đã bị xóa.",
    ("LeakInvestigationResponse", "topSuspectEmail"): "Email người đứng đầu tại thời điểm chạy.",
    ("LeakInvestigationResponse", "topSuspectScore"): "Re(w) của người đứng đầu, thang 0–100.",
    ("LeakInvestigationResponse", "result"): "Chỉ có ở API chi tiết.",
}
_RISK = {"type": "string", "enum": ["LOW", "MEDIUM", "HIGH", "CRITICAL"]}
_POINTS = {"type": "object", "additionalProperties": {"type": "number"}}
_COUNTS = {"type": "object", "additionalProperties": {"type": "integer"}}
# Phản hồi của ai-leak-predictor: backend trả nguyên văn nên springdoc chỉ thấy kiểu `string`.
LEAK_SCHEMAS = {
    "LeakAnalysisResponse": {
        "type": "object", "description": "Kết quả xếp hạng nghi vấn, nguyên văn từ ai-leak-predictor (snake_case).",
        "required": ["window", "total_candidates_evaluated", "model", "summary", "consistency", "image_signals",
                     "unavailable_evidence", "ranked_suspects"],
        "properties": {
            "window": {"type": "object", "required": ["from", "to", "book_id"], "properties": {
                "from": {"type": "string", "format": "date-time"},
                "to": {"type": "string", "format": "date-time"},
                "book_id": {"type": ["string", "null"], "format": "uuid"}}},
            "total_candidates_evaluated": {"type": "integer", "description": "Số người đọc trong phạm vi."},
            "model": {"type": "string", "description": "Model Gemini đã trả lời; không cần gọi AI (không ai trong phạm vi hoặc mọi người 0 điểm) thì là model cấu hình mặc định."},
            "summary": {"type": "string"},
            "consistency": {
                "type": "string",
                "enum": ["none", "consistent", "review", "conflict"],
                "description": "Độ nhất quán giữa mã canary trên ảnh rò và người có điểm cao nhất: `none` không có mã, `consistent` khớp người điểm cao nhất, `review` / `conflict` có người khác điểm cao hơn.",
            },
            "image_signals": {
                "type": "object",
                "description": "Tín hiệu ảnh rò do admin cung cấp.",
                "required": ["page_number", "captured_at"],
                "properties": {
                    "page_number": {"type": ["integer", "null"], "description": "Số trang trên ảnh rò; `null` nếu không nhập."},
                    "captured_at": {"type": ["string", "null"], "format": "date-time", "description": "Thời điểm chụp ảnh rò (UTC); `null` nếu không nhập."},
                },
            },
            "unavailable_evidence": {
                "type": "array",
                "items": {"$ref": "#/components/schemas/UnavailableEvidence"},
                "description": "Các nguồn bằng chứng hệ thống chưa thu thập được dữ liệu để tính.",
            },
            "ranked_suspects": {"type": "array", "items": {"$ref": "#/components/schemas/LeakSuspect"},
                                "description": "Người khớp trực tiếp trước, sau đó theo Re(w) giảm dần."},
        },
    },
    "UnavailableEvidence": {
        "type": "object",
        "description": "Nguồn bằng chứng mà hệ thống chưa có dữ liệu để tính.",
        "required": ["kind", "label", "reason"],
        "properties": {
            "kind": {"type": "string", "description": "Mã loại bằng chứng chưa khả dụng."},
            "label": {"type": "string", "description": "Tên nguồn bằng chứng."},
            "reason": {"type": "string", "description": "Lý do chưa có dữ liệu."},
        },
    },
    "EvidenceItem": {
        "type": "object",
        "description": "Một mảnh bằng chứng có nhãn đóng góp vào `raw_score` của người đọc.",
        "required": ["kind", "group", "label", "points", "count", "strength"],
        "properties": {
            "kind": {"type": "string", "description": "Loại bằng chứng (ví dụ `canary-match`, `behavior`, `multi-ip`)."},
            "group": {"type": ["string", "null"], "description": "Nhóm hành vi nếu thuộc nhóm tính điểm; `null` nếu không."},
            "label": {"type": "string", "description": "Mô tả ngắn bằng tiếng Việt."},
            "points": {"type": "number", "description": "Số điểm đóng góp vào `raw_score`."},
            "count": {"type": "integer", "description": "Số lần ghi nhận."},
            "strength": {"type": "string", "enum": ["very_strong", "strong", "medium", "weak"],
                         "description": "Độ mạnh bằng chứng."},
        },
    },
    "LeakSuspect": {
        "type": "object",
        "required": ["rank", "direct_match", "conflict_flag", "user_id", "email", "full_name", "user_status",
                     "deterministic_score", "raw_score", "max_session_score", "suspicious_session_count",
                     "score_risk_level", "risk_level", "confidence", "ai_above_score", "breakdown", "context_points",
                     "raw_counts", "capped_counts", "detected_combinations", "reasoning", "evidence",
                     "supporting_evidence", "missing_evidence", "conflicts", "suggested_checks"],
        "properties": {
            "rank": {"type": "integer", "minimum": 1},
            "direct_match": {"type": "boolean", "description": "Xác định từ mã trên ảnh rò, đứng đầu bất kể điểm."},
            "conflict_flag": {"type": ["string", "null"],
                              "enum": ["outscored_by_others", "outscores_canary", None],
                              "description": "Cờ mâu thuẫn với mã canary: `outscored_by_others` người khớp canary bị vượt điểm, `outscores_canary` người vượt điểm người khớp canary; `null` nếu không có."},
            "user_id": {"type": "string", "format": "uuid"},
            "email": {"type": "string"},
            "full_name": {"type": "string"},
            "user_status": {"type": "string"},
            "deterministic_score": {"type": "number", "description": "Re(w) quy về thang 0–100."},
            "raw_score": {"type": "number", "description": "Re(w) chưa quy đổi: tổng `breakdown` và `context_points`."},
            "max_session_score": {"type": "number"},
            "suspicious_session_count": {"type": "integer"},
            "score_risk_level": {**_RISK, "description": "Mức rủi ro theo điểm, do code tính."},
            "risk_level": {"type": ["string", "null"], "enum": _RISK["enum"] + [None],
                           "description": "Nhận định của AI; `null` khi AI không trả lời cho người này."},
            "confidence": {"type": ["number", "null"], "minimum": 0, "maximum": 1,
                           "description": "AI tự đánh giá, chưa hiệu chuẩn; không phải xác suất."},
            "ai_above_score": {"type": "boolean", "description": "AI đánh giá rủi ro cao hơn mức theo điểm."},
            "breakdown": {**_POINTS, "description": "Điểm từng nhóm hành vi sau trần."},
            "context_points": {**_POINTS, "description": "Điểm ngữ cảnh, ví dụ `multi-ip`."},
            "raw_counts": {**_COUNTS, "description": "Số lần thực tế của từng nhóm."},
            "capped_counts": {**_COUNTS, "description": "Số lần được tính sau trần."},
            "detected_combinations": {"type": "array", "items": {"type": "string"}},
            "reasoning": {"type": "string"},
            "evidence": {"type": "array", "items": {"$ref": "#/components/schemas/EvidenceItem"},
                         "description": "Danh sách từng mảnh bằng chứng cấu thành `raw_score`."},
            "supporting_evidence": {"type": "array", "items": {"type": "string"},
                                    "description": "Bằng chứng ủng hộ nghi vấn (AI tổng hợp)."},
            "missing_evidence": {"type": "array", "items": {"type": "string"},
                                 "description": "Bằng chứng lẽ ra nên có nhưng chưa thấy (AI tổng hợp)."},
            "conflicts": {"type": "array", "items": {"type": "string"},
                          "description": "Mâu thuẫn giữa các nguồn bằng chứng (AI tổng hợp)."},
            "suggested_checks": {"type": "array", "items": {"type": "string"},
                                 "description": "Gợi ý bước kiểm tra tiếp theo cho điều tra viên."},
        },
    },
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


def error_response(status, codes, spring_note=None):
    schemas = [ref("ApiError")] if codes else []
    if spring_note:
        schemas.append(ref("SpringError"))
    parts = [STATUS_TITLE[status] + "."]
    if codes:
        parts.append("Mã: " + ", ".join(f"`{c}`" for c in codes) + ".")
    if spring_note:
        parts.append(spring_note if isinstance(spring_note, str) else "Trả cấu trúc `SpringError`.")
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
            p["description"] = "Token đầy đủ, URL đọc, UUID token, mã in `CNR-xxxxxx`, hoặc tiền tố token (≥ 6 ký tự)."
        elif name == "page" and path == f"{ADM}/leak-investigations":
            p["description"] = "Số trang, bắt đầu từ 0; số âm trả `400`."
            p["schema"]["minimum"] = 0
        elif name == "page" and path in (f"{ADM}/complaints", f"{ADM}/preview-sessions"):
            p["schema"]["minimum"] = 0
        elif name == "status" and path == f"{ADM}/complaints":
            p["schema"] = {"type": "string", "enum": COMPLAINT_STATUS}
        elif name == "q" and path == f"{ADM}/preview-sessions":
            p["schema"]["maxLength"] = 100
        elif name == "bookId" and path == f"{ADM}/leak-investigations":
            p["description"] = "Chỉ lấy các lần chạy của sách này."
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
                "detail": {"type": "string",
                           "description": "Ghi chú; với `PAGE_VIEW` bắt buộc dạng `p:1,2,3` (tối đa 20 trang, sai định dạng bị bỏ qua im lặng); phần quá dài bị cắt."},
            }}}}}
    if path == "/api/v1/reader/files/{token}" and method == "get":
        pdf_response(op, ranged=True)
    if path.endswith("/files/{fileId}/content"):
        pdf_response(op, ranged=False)
    if (method, path) == ("post", f"{ADM}/leak-investigations"):
        op["requestBody"]["required"] = False
        body = {"application/json": {"schema": ref("LeakAnalysisResponse")}}
        op["responses"]["201"] = {"description": "Đã phân tích và lưu vào lịch sử điều tra", "content": body,
                                  "headers": {"Location": text_header(
                                      "`/api/v1/admin/leak-investigations/{id}` của bản đã lưu.")}}
        op["responses"]["200"] = {"description": "Đã phân tích nhưng không lưu được lịch sử (không có `Location`)",
                                  "content": body}
    patch_image_endpoints(method, path, op)
    if (method, path) in {("post", f"{ADM}/v6-leak-checks"), ("post", f"{ADM}/dev-v6/traces")}:
        op["responses"]["200"]["content"] = {"application/json": {"schema": FREE_JSON}}
    if (method, path) in {("post", f"{ADM}/page-matching/identifications"),
                          ("post", f"{ADM}/page-matching/alignments")}:
        op["responses"]["200"]["content"] = {"application/json": {"schema": ref("PageMatchResult")}}
    if (method, path) == ("post", f"{ADM}/page-matching/qr-decodings"):
        # PreviewQrDecoder.Result trùng tên với PageMatchingService.Result nên springdoc gộp nhầm schema.
        op["responses"]["200"]["content"] = {"application/json": {"schema": QR_RESULT}}
    if (method, path) == ("get", f"{PUB}/{{bookId}}/preview/source"):
        op["responses"]["200"]["content"] = {"application/json": {"schema": {
            "type": "object", "required": ["hasPdf"], "properties": {"hasPdf": {"type": "boolean"}}}}}
    if (method, path) == ("get", f"{ME}/complaints/unread-count"):
        op["responses"]["200"]["content"] = {"application/json": {"schema": {
            "type": "object", "required": ["count"], "properties": {"count": {"type": "integer", "format": "int32"}}}}}
    if (method, path) in {("post", f"{PUB}/{{bookId}}/preview/sessions"), ("post", f"{ADM}/dev-v6/previews")}:
        op["responses"] = {"201": {**op["responses"].pop("200"), "description": "Tạo mới thành công"}}
    if (method, path) == ("post", f"{PUB}/{{bookId}}/preview/events"):
        op["responses"] = {"204": {"description": "Không có nội dung trả về"}}
        op["requestBody"]["description"] = "Token phiên đọc thử (giá trị `token` của `/preview/sessions`)."
        for p in op["parameters"]:
            if p["name"] == "event":
                p["schema"] = {"type": "string", "enum": PREVIEW_EVENTS}
                p["description"] = "Loại sự kiện: `CLOSE`, `RELOAD` hoặc `SUSPICIOUS`."
            elif p["name"] == "reason":
                p["schema"] = {"type": "string", "enum": PREVIEW_SUSPICIOUS_REASONS}
                p["description"] = "Lý do của sự kiện đáng ngờ (mặc định `right-click`)."
    if (method, path) == ("post", "/api/v1/public/complaints"):
        op["parameters"] = []
        op["requestBody"] = {"required": True, "content": {"multipart/form-data": {"schema": {
            "type": "object", "required": ["email", "fullName", "reason", "image"], "properties": {
                "email": {"type": "string", "format": "email", "maxLength": 255},
                "fullName": {"type": "string", "minLength": 1, "maxLength": 255},
                "reason": {"type": "string", "enum": COMPLAINT_REASONS},
                "bookId": {"type": "string", "format": "uuid", "description": "Sách bị lộ, nếu biết."},
                "sourceUrl": {"type": "string", "maxLength": 500, "description": "Nơi thấy nội dung bị lộ."},
                "description": {"type": "string", "maxLength": 2000},
                "image": {"type": "string", "format": "binary",
                          "description": "Ảnh bằng chứng PNG, JPEG hoặc WebP, tối đa 5 MB."},
            }}}}}
        op["responses"] = {"201": {"description": "Tạo mới thành công", "content": {"application/json": {"schema": {
            "type": "object", "required": ["code"], "properties": {
                "code": {"type": "string", "description": "Mã tra cứu, dạng `KN-XXXXXXXX`."}}}}}}}
    if (method, path) == ("get", f"{PUB}/{{bookId}}/preview/pages/{{pageNumber}}"):
        for p in op["parameters"]:
            if p["name"] == "X-Preview-Token":
                p["description"] = "Token phiên đọc thử lấy từ `/preview/sessions`."
    if (method, path) == ("post", f"{ADM}/loans/overdue-scans"):
        op["responses"]["200"]["content"] = {"application/json": {"schema": {
            "type": "object", "required": ["updated"], "properties": {
                "updated": {"type": "integer", "format": "int32", "description": "Số lượt mượn chuyển sang OVERDUE."}}}}}


_PREPROCESS = ("post", f"{ADM}/page-matching/documents/{{documentId}}/pages/{{pageNumber}}/preprocessings")
IMAGE_UPLOADS = {
    ("post", f"{ADM}/preview-session-matches"): (["image/png"], None),
    ("post", f"{ADM}/image-analyses"): (["image/png", "image/jpeg"], None),
    ("post", f"{ADM}/v6-leak-checks"): (["image/png", "image/jpeg"], None),
    ("post", f"{ADM}/page-matching/identifications"): (["image/png", "image/jpeg"], "Tối đa 10 MB."),
    ("post", f"{ADM}/page-matching/alignments"): (["image/png", "image/jpeg"], "Tối đa 10 MB."),
    ("post", f"{ADM}/page-matching/qr-decodings"): (["image/png", "image/jpeg"], "Tối đa 10 MB."),
    (_PREPROCESS): (["image/png"], "Tối đa 25 MB."),
    ("post", f"{ADM}/dev-v6/traces"): (["image/png", "image/jpeg"], None),
    ("post", f"{ADM}/watermark-readings"): (["image/png", "image/jpeg", "image/webp"], "Tối đa 10 MB."),
}
IMAGE_RESPONSES = {
    ("get", f"{ADM}/books/{{bookId}}/pdf-versions/{{pdfVersion}}/pages/{{pageNumber}}"): ["image/png"],
    ("get", f"{ADM}/preview-sessions/{{fingerprint}}/pages/{{pageNumber}}"): ["image/png"],
    ("get", f"{ADM}/page-matching/documents/{{documentId}}/pages/{{pageNumber}}"): ["image/png"],
    (_PREPROCESS): ["image/png"],
    ("get", f"{ADM}/dev-v6/previews/{{session}}"): ["image/png"],
    ("get", f"{PUB}/{{bookId}}/preview/pages/{{pageNumber}}"): ["image/png"],
    ("get", f"{ADM}/complaints/{{id}}/image"): ["image/png", "image/jpeg", "image/webp"],
}
FREE_JSON = {"type": "object", "additionalProperties": True,
             "description": "JSON tự do do bộ giải mã V6 trả về; cấu trúc có thể đổi theo phiên bản bộ giải mã."}
QR_RESULT = {
    "type": "object", "required": ["status", "validBlocks", "authenticatedBlocks", "regions"],
    "properties": {
        "status": {"type": "string", "description": "Kết quả đọc QR."},
        "fingerprint": {"type": ["string", "null"], "description": "Vân tay 12 ký tự hex của phiên đọc thử."},
        "confidencePercent": {"type": ["number", "null"], "format": "double"},
        "validBlocks": {"type": "integer", "format": "int32"},
        "authenticatedBlocks": {"type": "integer", "format": "int32"},
        "logUrl": {"type": ["string", "null"], "description": "Đường dẫn tới nhật ký phiên trong admin-web."},
        "regions": {"type": "array", "items": {"$ref": "#/components/schemas/Region"}},
    },
}


def patch_image_endpoints(method, path, op):
    upload = IMAGE_UPLOADS.get((method, path))
    if upload:
        types, note = upload
        # Content-Type là kiểu của body ảnh, không phải tham số riêng.
        op["parameters"] = [p for p in op.get("parameters", []) if p["name"] != "Content-Type"]
        description = "Nguyên nội dung ảnh (không bọc multipart)." + (f" {note}" if note else "")
        op["requestBody"] = {"required": True, "description": description, "content": {
            t: {"schema": {"type": "string", "format": "binary"}} for t in types}}
    images = IMAGE_RESPONSES.get((method, path))
    if images:
        op["responses"]["200"] = {"description": "Ảnh (Cache-Control: no-store).",
                                  "content": {t: {"schema": {"type": "string", "format": "binary"}} for t in images}}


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
    requires_auth_public = (method, path) == ("post", f"{PUB}/{{bookId}}/preview/sessions")
    public = path.startswith(("/api/v1/public/", "/api/v1/reader/")) and not requires_auth_public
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
    body_types = op.get("requestBody", {}).get("content", {})
    if body_types and not any(t == "multipart/form-data" or t.startswith("image/") for t in body_types):
        codes.append("VALIDATION_FAILED")
    # Tham số UUID/enum sai kiểu, hoặc tham số bắt buộc bị thiếu: GlobalExceptionHandler trả VALIDATION_FAILED.
    param_error = any(
        p["in"] in ("path", "query") and p["name"] not in ("page", "size", "sort")
        and (p["schema"].get("format") == "uuid"
             or (p["in"] == "query" and p["name"] != "availability"
                 and not (path == f"{ADM}/complaints" and p["name"] == "status")
                 and not (path.endswith("/preview/events") and p["name"] == "event")
                 and "enum" in p["schema"] and "canary" not in path)
             or (p["in"] == "query" and p.get("required")))
        for p in op.get("parameters", [])
    ) or (method, path) in {("post", "/api/v1/reader/files/{token}/events"),
                            ("post", f"{ADM}/books/{{bookId}}/files")}
    if param_error:
        codes.append("VALIDATION_FAILED")
    spring_map = SPRING_ERRORS.get((method, path), {})
    by_status = {}
    for code in dict.fromkeys(codes):
        by_status.setdefault(ERRORS[code][0], []).append(code)
    for st in spring_map:
        by_status.setdefault(st, [])
    for status in sorted(by_status):
        op["responses"][str(status)] = error_response(status, by_status[status], spring_map.get(status))


def split_colliding_schemas(schemas):
    """Record trùng tên ở các class khác nhau bị springdoc gộp vào một schema: tách lại cho đúng từng nơi dùng.

    `Alignment`, `Cell`, `Result` của PageMatchingService trùng tên với record của BookPreviewAnalysisResponse
    và PreviewQrDecoder; springdoc giữ `Alignment` của Page-Matching và `Cell` của phân tích ảnh.
    """
    page_alignment = schemas.pop("Alignment")
    for field in ("medianError", "inlierRatio"):
        page_alignment["properties"][field]["type"] = ["number", "null"]
    page_alignment["properties"]["dwtGrid"] = ref("DwtGrid")
    schemas["PageAlignment"] = page_alignment
    schemas["DwtGrid"]["properties"]["validCells"]["items"] = ref("GridCell")
    int32 = {"type": "integer", "format": "int32"}
    schemas["GridCell"] = {"type": "object", "required": ["row", "column", "x", "y"],
                           "properties": {k: dict(int32) for k in ("row", "column", "x", "y")}}
    schemas["Alignment"] = {"type": "object", "required": ["pageNumber", "x", "y"],
                            "properties": {k: dict(int32) for k in ("pageNumber", "x", "y")}}
    nullable_text = {"type": ["string", "null"]}
    schemas["PageMatchResult"] = {"type": "object", "properties": {
        "status": {"type": "string"},
        "documentId": dict(nullable_text),
        "documentName": dict(nullable_text),
        "pageNumber": {"type": ["integer", "null"], "format": "int32"},
        "method": dict(nullable_text),
        "canonicalImageUrl": dict(nullable_text),
        "alignment": ref("PageAlignment"),
    }}
    schemas.pop("Result", None)


def patch_schemas(schemas):
    split_colliding_schemas(schemas)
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
    for (name, field), text in FIELD_DESCRIPTIONS.items():
        schemas[name]["properties"][field]["description"] = text
    schemas.update(LEAK_SCHEMAS)
    schemas["LeakInvestigationResponse"]["properties"]["result"] = {
        **ref("LeakAnalysisResponse"), "description": FIELD_DESCRIPTIONS[("LeakInvestigationResponse", "result")]}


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
                mark = "Đã gọi thật" if success else "Đã gọi thật (lỗi)"
                media = response.get("content", {}).get("application/json")
                examples = {}
                for record in found:
                    key = record["code"] or ("thanh_cong" if success else f"loi_{status}")
                    label = f"{record['code']} — " if record["code"] else ""
                    examples[key] = {
                        "summary": f"{label}{record['note']}",
                        "description": f"Đã gọi thật: `{request_line(record)}` · "
                                       f"{record['request']['auth']}, trả HTTP {status}",
                        "value": record["response"]}
                    cases.append((method, path, status, record["code"], record))
                    body, ctype = record["request"]["body"], record["request"]["contentType"]
                    if body is not None and ctype in content_types and ctype != "multipart/form-data":
                        name = "thanh_cong" if success else f"loi_{status}_{record['code'] or 'khac'}"
                        request_examples.setdefault(ctype, {})[name] = {
                            "summary": f"{status} — {record['note']}", "value": body}
                if media is not None:
                    for code, synthetic in media.get("examples", {}).items():
                        if code not in examples:
                            examples[code] = {"summary": f"Minh họa, chưa gọi thật — {code}",
                                              "value": synthetic["value"]}
                            cases.append((method, path, status, code, None))
                    if success and not found and (method, path) in ILLUSTRATIVE_SUCCESS:
                        examples["minh_hoa"] = {"summary": "Minh họa, chưa gọi thật",
                                                "value": ILLUSTRATIVE_SUCCESS[(method, path)]}
                    if not found and not any(c[:3] == (method, path, status) for c in cases):
                        cases.append((method, path, status, "", None))
                    media["examples"] = dict(sorted(examples.items(),
                                                    key=lambda e: e[1]["summary"].startswith("Minh họa")))
                    continue
                # Response không phải JSON (204, 404 rỗng, PDF): ghi minh chứng vào mô tả.
                if not found:
                    cases.append((method, path, status, "", None))
                for record in found:
                    cases.append((method, path, status, record["code"], record))
                    response["description"] += (f"\n\n{mark}: `{request_line(record)}` trả "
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
                    row = [status, code or "—", "chưa tái hiện được", "—", "—", "—"]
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


def describe(spec):
    """Gắn mô tả cho mọi thao tác, tham số, request body, schema và field; dừng nếu còn chỗ thiếu."""
    missing = []
    schemas = spec["components"]["schemas"]

    def describe_properties(node, lookup, where):
        for field, prop in node.get("properties", {}).items():
            if "description" not in prop:
                text = lookup(field)
                if text:
                    prop["description"] = text
                else:
                    missing.append(f"field {where}.{field}")
            describe_properties(prop, lookup, f"{where}.{field}")
            if isinstance(prop.get("items"), dict):
                describe_properties(prop["items"], lookup, f"{where}.{field}[]")

    def inline_schemas(node):
        if isinstance(node, dict):
            if "properties" in node:
                yield node
                return
            for value in node.values():
                yield from inline_schemas(value)
        elif isinstance(node, list):
            for value in node:
                yield from inline_schemas(value)

    for path, item in spec["paths"].items():
        for method, op in item.items():
            where = f"{method.upper()} {path}"
            if "description" not in op:
                if (method, path) in docs.OPERATION_DESCRIPTIONS:
                    op["description"] = docs.OPERATION_DESCRIPTIONS[(method, path)]
                else:
                    missing.append(f"operation {where}")
            for p in op.get("parameters", []):
                name = p["name"]
                if name == "method" and path.endswith("/preprocessings"):
                    p["schema"]["enum"] = docs.PREPROCESS_METHODS
                if "description" not in p:
                    text = docs.PARAMS_BY_PATH.get((path, name)) or docs.PARAMS_BY_NAME.get((p["in"], name))
                    if text:
                        p["description"] = text
                    else:
                        missing.append(f"parameter {name} of {where}")
            body = op.get("requestBody")
            if body and "description" not in body:
                target = next(iter(body["content"].values()))["schema"].get("$ref", "").rpartition("/")[2]
                text = docs.BODY_BY_SCHEMA.get(target) or docs.BODY_BY_OPERATION.get((method, path))
                if text:
                    body["description"] = text
                else:
                    missing.append(f"requestBody of {where}")
            for schema in inline_schemas({k: op[k] for k in ("requestBody", "responses") if k in op}):
                describe_properties(schema, docs.INLINE_PROPERTIES.get, where)

    for name, schema in schemas.items():
        props = schema.get("properties", {})
        paging = name in docs.PAGE_HELPERS or (name.startswith("Page") and "content" in props)
        if "description" not in schema:
            if name in docs.SCHEMA_DESCRIPTIONS:
                schema["description"] = docs.SCHEMA_DESCRIPTIONS[name]
            elif paging:
                item = props["content"]["items"].get("$ref", "").rpartition("/")[2]
                schema["description"] = f"Một trang kết quả `{item}` theo định dạng phân trang của Spring."
            else:
                missing.append(f"schema {name}")
        own = docs.PROPERTIES.get(name, {})

        def lookup(field, own=own, paging=paging):
            return (own.get(field) or (docs.PAGE_PROPERTIES.get(field) if paging else None)
                    or docs.GENERIC_PROPERTIES.get(field))

        describe_properties(schema, lookup, name)

    if missing:
        sys.exit("Thiếu description:\n  " + "\n  ".join(missing))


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
        props = schema.get("properties", {})
        paging = name in docs.PAGE_HELPERS or (name.startswith("Page") and "content" in props)
        if paging or not props or name in LEAK_SCHEMAS:
            continue
        schema["required"] = RESPONSE_REQUIRED.get(name, list(schema["properties"]))


def drop_unused_schemas(spec):
    """Bỏ schema chỉ endpoint PENDING dùng tới, để spec không có schema mồ côi."""
    schemas = spec["components"]["schemas"]
    used = {"ApiError", "SpringError"}

    def walk(node):
        if isinstance(node, dict):
            target = node.get("$ref", "").rpartition("/")[2]
            if target and target not in used:
                used.add(target)
                walk(schemas[target])
            for value in node.values():
                walk(value)
        elif isinstance(node, list):
            for value in node:
                walk(value)

    walk(spec["paths"])
    for name in ("ApiError", "SpringError"):
        walk(schemas[name])
    for name in sorted(set(schemas) - used):
        del schemas[name]


def main():
    spec = load(SOURCE)
    actual = {(m, p) for p, item in spec["paths"].items() for m in item if m in METHODS}
    undocumented = sorted(actual - set(OPERATIONS) - PENDING)
    stale = sorted((set(OPERATIONS) | PENDING) - actual)
    if undocumented or stale:
        sys.exit(f"OPERATIONS lệch với backend.\n  Chưa khai báo: {undocumented}\n  Không còn tồn tại: {stale}")

    spec["openapi"] = "3.1.0"
    spec["info"] = {
        "title": "LMS API — Hệ thống thư viện điện tử",
        "version": "1.2.0",
        "description": (
            "REST API của hệ thống thư viện điện tử (nhóm 6, INT3505E).\n\n"
            "**Client:** `frontend/main-web` (bạn đọc, cổng 5173) và `frontend/admin-web` "
            "(quản trị, cổng 5175).\n\n"
            "**Xác thực:** JWT tự ký (HS256). Access token 15 phút, refresh token 7 ngày; gửi qua "
            "`Authorization: Bearer <accessToken>`.\n\n"
            "**Phân quyền:** `/api/v1/public/**` và `/api/v1/reader/**` công khai (reader dùng canary token trong "
            "URL); `/api/v1/admin/**` yêu cầu role ADMIN; các nhóm còn lại yêu cầu đăng nhập. Endpoint công khai "
            "vẫn trả `401` nếu request gửi kèm Bearer token không hợp lệ.\n\n"
            "**Ví dụ:** ví dụ không có tiền tố \"Minh họa\" là request và response đã gọi thật vào backend; "
            "ví dụ có tiền tố \"Minh họa\" là dữ liệu viết tay vì chưa tái hiện được.\n\n"
            "**Lỗi:** lỗi nghiệp vụ, validation body, tham số URL sai kiểu hoặc thiếu và lỗi xác thực đều trả "
            "`ApiError` với `code` ổn định. Lỗi Spring chặn trước khi vào controller (sai `Content-Type`, multipart "
            "thiếu phần bắt buộc) trả cấu trúc mặc định của Spring (`SpringError`).\n\n"
            "**Phân trang:** `page` (0-based), `size`, `sort=field,asc|desc`; response kiểu Spring `Page`.\n\n"
            "**Ảnh:** endpoint nhận ảnh gửi nguyên nội dung ảnh trong body (không bọc multipart), trừ báo cáo rò rỉ "
            "công khai dùng multipart. Endpoint chuyển tiếp sang Page-Matching hoặc bộ giải mã V6 trả lỗi dịch vụ "
            "phía sau bằng cấu trúc mặc định của Spring."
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
                            "description": "Chỉ có khi validation body thất bại: tên field và thông điệp lỗi của field đó."},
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
    drop_unused_schemas(spec)
    describe(spec)
    print(f"CẢNH BÁO: {len(PENDING)} endpoint chưa có tài liệu, không đưa vào spec:")
    for method, path in sorted(PENDING, key=lambda op: (op[1], op[0])):
        print("  ", method.upper(), path)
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
