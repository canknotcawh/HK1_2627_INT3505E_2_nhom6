"""Mô tả cho mọi thành phần của spec: thao tác, tham số, request body, schema và từng field.

`enrich_openapi.py` áp các mô tả này sau khi dựng spec và dừng lại nếu còn chỗ nào thiếu mô tả,
để endpoint hay DTO mới không âm thầm lọt vào spec mà không có tài liệu.
"""

AUTH = "/api/v1/public/auth"
PUB = "/api/v1/public/books"
ME = "/api/v1/users/me"
ADM = "/api/v1/admin"

# --------------------------------------------------------------------------- operation
# Bổ sung cho thao tác mà OPERATIONS chưa có phần mô tả thêm.
OPERATION_DESCRIPTIONS = {
    ("post", f"{AUTH}/login"):
        "Trả access token (15 phút), refresh token (7 ngày) và thông tin người dùng. Tài khoản chưa xác thực "
        "email, đang bị khóa hoặc chỉ đăng nhập bằng Google bị từ chối với mã lỗi tương ứng.",
    ("post", f"{AUTH}/logout"):
        "Refresh token đã thu hồi không còn đổi được token mới ở `/refresh`.",
    ("get", PUB):
        "Tìm theo `q` trên tên sách, tác giả, phụ đề và mô tả (không phân biệt dấu; từ 3 ký tự có thêm khớp gần "
        "đúng), lọc thêm theo `category` và `availability`.",
    ("get", "/api/v1/public/categories"):
        "Chỉ gồm thể loại có ít nhất một cuốn sách; dùng cho bộ lọc ở trang tìm kiếm.",
    ("get", f"{PUB}/{{bookId}}"):
        "Thông tin sách, số bản còn, điểm đánh giá trung bình và cờ cho biết sách có tệp đọc thử/bản đầy đủ.",
    ("get", f"{PUB}/{{bookId}}/reviews/stats"):
        "Điểm trung bình, tổng số đánh giá và số đánh giá theo từng mức sao.",
    ("get", ME):
        "Id, họ tên, email và vai trò của tài khoản sở hữu access token.",
    ("patch", ME):
        "Chỉ đổi được họ tên; email và vai trò không đổi qua API này. Trả thông tin người dùng sau khi cập nhật.",
    ("put", f"{ME}/password"):
        "Cần đúng mật khẩu hiện tại. Đổi thành công thì các phiên đăng nhập khác bị thu hồi. Tài khoản chỉ đăng "
        "nhập bằng Google không có mật khẩu để đổi (`GOOGLE_ACCOUNT_ONLY`).",
    ("get", f"{ME}/loans"):
        "Lượt mượn của chính người dùng đang đăng nhập; bỏ trống `status` để lấy mọi trạng thái.",
    ("get", f"{ME}/books/{{bookId}}/reading-access"):
        "Cho biết có được đọc bản đầy đủ (cần lượt mượn đang mở và tệp `FULL`) hay đọc thử (cần tệp `PREVIEW`) "
        "không, kèm lượt mượn và hạn trả nếu có.",
    ("get", f"{ME}/books/{{bookId}}/review-eligibility"):
        "Chỉ viết được đánh giá cho sách đã mượn và đã trả, mỗi sách một đánh giá. `reason` giải thích khi chưa "
        "đủ điều kiện.",
    ("put", f"{ME}/reviews/{{reviewId}}"):
        "Sửa điểm và nhận xét của đánh giá do chính mình viết. Đánh giá đã bị ẩn hoặc đã xóa thì không sửa được "
        "(`REVIEW_INACTIVE`).",
    ("delete", f"{ME}/reviews/{{reviewId}}"):
        "Chỉ xóa được đánh giá do chính mình viết; đánh giá của người khác trả `REVIEW_FORBIDDEN`.",
    ("patch", f"{ADM}/books/{{bookId}}/copies"):
        "Đặt lại tổng số bản và số bản còn. Bộ số không hợp lệ (ví dụ số bản còn lớn hơn tổng số bản) trả "
        "`INVALID_COPY_COUNTS`.",
    ("get", f"{ADM}/books/{{bookId}}/files"):
        "Các tệp PDF đọc thử và bản đầy đủ của sách, kèm trạng thái `ACTIVE`/`ARCHIVED`.",
    ("delete", f"{ADM}/books/{{bookId}}/files/{{fileId}}"):
        "Không xóa hẳn: tệp chuyển sang `ARCHIVED` và không còn được phát cho người đọc.",
    ("get", f"{ADM}/categories"):
        "Mọi thể loại, kể cả thể loại chưa có sách, kèm số sách của từng thể loại.",
    ("post", f"{ADM}/categories"):
        "Tên không được trùng thể loại đã có (`CATEGORY_ALREADY_EXISTS`). Trả thể loại vừa tạo.",
    ("put", f"{ADM}/categories/{{id}}"):
        "Tên mới không được trùng thể loại khác. Trả thể loại sau khi đổi tên.",
    ("delete", f"{ADM}/categories/{{id}}"):
        "Chỉ xóa được thể loại không còn sách; còn sách thì trả `CATEGORY_IN_USE` (dùng `POST /category-merges` "
        "để chuyển sách sang thể loại khác).",
    ("get", f"{ADM}/loans"):
        "Mọi lượt mượn trong hệ thống; bỏ trống `status` để lấy mọi trạng thái.",
    ("get", f"{ADM}/loans/{{loanId}}"):
        "Sách, người mượn, ngày mượn, hạn trả, ngày trả, trạng thái và số lần đã gia hạn.",
    ("get", f"{ADM}/users"):
        "`q` tìm theo email hoặc họ tên; lọc thêm theo `status` và `role`.",
    ("get", f"{ADM}/users/{{userId}}"):
        "Email, họ tên, vai trò, trạng thái và thời điểm tạo/cập nhật tài khoản.",
    ("get", f"{ADM}/stats/overview"):
        "Số người dùng và admin, số sách đang lưu hành, tổng số bản và số bản còn, lượt mượn theo trạng thái, "
        "lượt mượn/trả theo ngày, các thể loại có nhiều sách nhất và các sách được mượn nhiều nhất.",
    ("get", f"{ADM}/canary-tokens"):
        "Lọc theo `bookId`, `userId`, `status`; `q` tìm theo tiền tố token, email, họ tên người đọc hoặc tên sách.",
    ("get", f"{ADM}/canary-tokens/{{tokenId}}"):
        "Tóm tắt token, tệp được phát, IP và vị trí lúc cấp, cùng cờ rủi ro: `MANY_IPS` (nhiều IP truy cập), "
        "`ACCESSED_AFTER_RETURN` (vẫn truy cập sau khi đã trả sách).",
    ("get", f"{ADM}/security-events"):
        "Sự kiện do trình duyệt báo về (mở DevTools, chụp màn hình, in...). Lọc theo `eventType`, `severity`, "
        "`userId`.",
    ("get", f"{ADM}/reviews"):
        "Đánh giá của mọi sách kèm trạng thái hiển thị, phục vụ kiểm duyệt.",
    ("delete", f"{ADM}/reviews/{{reviewId}}"):
        "Admin xóa một đánh giá bất kỳ. Muốn tạm ẩn rồi khôi phục sau thì dùng `PATCH`.",
    ("get", f"{ADM}/complaints/{{id}}"):
        "Người báo cáo, sách liên quan, nơi thấy nội dung, mô tả, trạng thái xử lý và phản hồi của admin.",
    ("get", f"{ADM}/canary-tokens/{{tokenId}}/preview-sessions"):
        "Các phiên đọc thử PDF gắn với canary token này, dùng khi điều tra từ một token sang phiên đọc thử.",
    ("get", f"{ADM}/preview-sessions/{{fingerprint}}"):
        "Vân tay là 12 ký tự hex in trên mã QR của trang đọc thử. Sai định dạng trả `PREVIEW_CODE_INVALID`, không "
        "có phiên trả `PREVIEW_SESSION_NOT_FOUND`.",
    ("get", f"{ADM}/books/{{bookId}}/pdf-versions/{{pdfVersion}}/pages/{{pageNumber}}"):
        "Ảnh PNG của trang `pageNumber` trong phiên bản PDF `pdfVersion` của sách, dùng làm ảnh tham chiếu khi "
        "so với ảnh rò.",
    ("get", f"{ADM}/preview-sessions/{{fingerprint}}/pages/{{pageNumber}}"):
        "Ảnh PNG của trang trong bản PDF mà phiên đọc thử đã dùng, dùng làm ảnh tham chiếu khi so với ảnh rò.",
    ("get", f"{ADM}/dev-v6/pages"):
        "Các trang (sách, phiên bản PDF, số trang) dùng được cho trang thử nghiệm dấu V6 trong admin-web.",
    ("get", f"{ADM}/dev-v6/previews"):
        "Các phiên thử nghiệm V6 đã cấp cho trang xác định bởi `bookId`, `pdfVersion`, `pageNumber`.",
    ("get", f"{ADM}/dev-v6/previews/{{session}}"):
        "Ảnh PNG của trang đã nhúng dấu V6 theo cấu hình của phiên thử nghiệm, để chụp lại rồi thử truy vết.",
}

# --------------------------------------------------------------------------- parameter
# Tra theo (path, tên) trước, rồi theo (vị trí, tên), cuối cùng theo tên.
PARAMS_BY_PATH = {
    (PUB, "q"): "Từ khóa tìm theo tên sách, tác giả, phụ đề và mô tả; không phân biệt dấu.",
    (f"{ADM}/books", "q"): "Tìm theo tên sách hoặc ISBN-13 (chứa chuỗi, không phân biệt hoa thường).",
    (f"{ADM}/users", "q"): "Tìm theo email hoặc họ tên (chứa chuỗi, không phân biệt hoa thường).",
    (f"{ADM}/canary-tokens", "q"):
        "Tìm theo tiền tố token, email, họ tên người đọc hoặc tên sách (chứa chuỗi, không phân biệt hoa thường).",
    (f"{ADM}/canary-tokens/groups", "q"):
        "Tìm theo tiền tố token, email, họ tên người đọc hoặc tên sách (chứa chuỗi, không phân biệt hoa thường).",
    (f"{ADM}/preview-sessions", "q"):
        "Tìm theo vân tay, tên sách, họ tên/email người đọc hoặc tiền tố canary token (chứa chuỗi, không phân "
        "biệt hoa thường, tối đa 100 ký tự).",
    (f"{ADM}/users", "status"): "Lọc theo trạng thái tài khoản; bỏ trống là mọi trạng thái.",
    (f"{ADM}/users", "role"): "Lọc theo vai trò; bỏ trống là mọi vai trò.",
    (f"{ADM}/complaints", "status"):
        "Lọc theo trạng thái xử lý: `PENDING`, `CONFIRMED` hoặc `DISMISSED`; bỏ trống là mọi trạng thái. Giá trị "
        "khác trả danh sách rỗng.",
    (f"{ADM}/complaints", "page"): "Số trang, bắt đầu từ 0, mỗi trang 20 báo cáo; số âm trả `400`.",
    (f"{ADM}/preview-sessions", "page"): "Số trang, bắt đầu từ 0, mỗi trang 20 phiên; số âm trả `400`.",
    (f"{ADM}/preview-sessions", "from"):
        "Chỉ lấy phiên tạo từ thời điểm này (ISO-8601). Mốc sớm hơn thời hạn lưu nhật ký được nâng lên mốc lưu.",
    (f"{ADM}/preview-sessions", "to"): "Chỉ lấy phiên tạo đến thời điểm này (ISO-8601).",
    (f"{ADM}/preview-sessions", "hasCanary"):
        "`true`: chỉ phiên có gắn canary token; `false`: chỉ phiên không gắn; bỏ trống là cả hai.",
    (f"{ME}/reviews", "bookId"): "Chỉ lấy đánh giá của tôi cho sách này.",
    (f"{ADM}/canary-tokens", "bookId"): "Chỉ lấy token của sách này.",
    (f"{ADM}/canary-tokens", "userId"): "Chỉ lấy token cấp cho người dùng này.",
    (f"{ADM}/canary-tokens/groups", "bookId"): "Chỉ lấy nhóm của sách này.",
    (f"{ADM}/security-events", "userId"): "Chỉ lấy sự kiện của người dùng này.",
    (f"{ADM}/security-events", "eventType"): "Lọc theo loại sự kiện; bỏ trống là mọi loại.",
    (f"{ADM}/security-events", "severity"): "Lọc theo mức độ nghiêm trọng; bỏ trống là mọi mức.",
    (f"{ADM}/image-analyses", "referenceFingerprint"):
        "Vân tay phiên đọc thử dùng làm tham chiếu. Phải gửi cùng `referencePage`; chỉ gửi một trong hai trả `400`.",
    (f"{ADM}/image-analyses", "referencePage"):
        "Số trang tham chiếu trong phiên `referenceFingerprint`. Phải gửi cùng `referenceFingerprint`.",
    (f"{ADM}/categories/{{id}}", "id"): "ID (UUID) của thể loại.",
    (f"{ADM}/leak-investigations/{{id}}", "id"): "ID (UUID) của lần điều tra.",
    (f"{ADM}/complaints/{{id}}", "id"): "ID (UUID) của báo cáo rò rỉ.",
    (f"{ADM}/complaints/{{id}}/image", "id"): "ID (UUID) của báo cáo rò rỉ.",
}
LOAN_STATUS_FILTER = "Lọc theo trạng thái lượt mượn; bỏ trống là mọi trạng thái."
PARAMS_BY_NAME = {
    ("path", "bookId"): "ID (UUID) của sách.",
    ("query", "bookId"): "ID (UUID) của sách chứa trang thử nghiệm.",
    ("path", "userId"): "ID (UUID) của người dùng.",
    ("path", "loanId"): "ID (UUID) của lượt mượn.",
    ("path", "reviewId"): "ID (UUID) của đánh giá.",
    ("path", "fileId"): "ID (UUID) của tệp PDF.",
    ("path", "tokenId"): "ID (UUID) của canary token.",
    ("path", "pageNumber"): "Số trang, bắt đầu từ 1.",
    ("query", "pageNumber"): "Số trang, bắt đầu từ 1.",
    ("path", "pdfVersion"): "Phiên bản tệp PDF của sách (64 ký tự hex), trùng `documentId` bên Page-Matching.",
    ("query", "pdfVersion"): "Phiên bản tệp PDF của sách (64 ký tự hex), trùng `documentId` bên Page-Matching.",
    ("path", "fingerprint"): "Vân tay phiên đọc thử, 12 ký tự hex.",
    ("path", "documentId"): "ID tài liệu trong Page-Matching, chuỗi 64 ký tự hex.",
    ("path", "code"): "Mã tra cứu báo cáo, dạng `KN-XXXXXXXX`.",
    ("query", "email"): "Email đã dùng khi gửi báo cáo.",
    ("path", "session"): "Mã phiên thử nghiệm V6 (`sessionId` khi cấp phiên).",
    ("query", "method"):
        "Phương pháp tiền xử lý: `notch`, `color`, `gamma`, `contrast`, `wiener`, `median`, `deblock` hoặc `esdnet`.",
    ("query", "status"): LOAN_STATUS_FILTER,
}
PREPROCESS_METHODS = ["notch", "color", "gamma", "contrast", "wiener", "median", "deblock", "esdnet"]

# --------------------------------------------------------------------------- request body
BODY_BY_SCHEMA = {
    "RegisterRequest": "Email, mật khẩu và họ tên của tài khoản mới.",
    "PasswordLoginRequest": "Email và mật khẩu.",
    "GoogleLoginRequest": "ID token do Google Sign-In cấp ở trình duyệt.",
    "RefreshRequest": "Refresh token hiện tại.",
    "LogoutRequest": "Refresh token cần thu hồi.",
    "PasswordResetRequest": "Email của tài khoản cần đặt lại mật khẩu.",
    "PasswordResetConfirmRequest": "Token trong email đặt lại mật khẩu và mật khẩu mới.",
    "EmailVerificationConfirmRequest": "Email kèm mã OTP 6 chữ số, hoặc token trong link xác thực.",
    "EmailVerificationResendRequest": "Email cần gửi lại thư xác thực.",
    "UpdateProfileRequest": "Họ tên mới.",
    "ChangePasswordRequest": "Mật khẩu hiện tại và mật khẩu mới.",
    "BorrowRequest": "Sách muốn mượn.",
    "ReadingAccessRequest": "Mục đích đọc: bản đầy đủ (`READ`) hay đọc thử (`PREVIEW`).",
    "CreateReviewRequest": "Sách được đánh giá, điểm và nhận xét.",
    "ReviewRequest": "Điểm và nhận xét mới.",
    "SecurityEventRequest": "Sự kiện bảo mật trình duyệt phát hiện.",
    "BookRequest": "Thông tin sách.",
    "BookStatusRequest": "Trạng thái lưu hành mới.",
    "CopyCountsRequest": "Tổng số bản và số bản còn mới.",
    "CategoryRequest": "Tên thể loại.",
    "CategoryMergeRequest": "Thể loại nguồn (bị gộp và xóa) và thể loại đích.",
    "LoanStatusRequest": "Trạng thái đích của lượt mượn: `RETURNED` hoặc `LOST`.",
    "AdminUserPatchRequest": "Trạng thái và/hoặc vai trò mới; cần ít nhất một trường.",
    "CanaryRevokeRequest": "Trạng thái `REVOKED` và lý do thu hồi.",
    "CanaryRevokeForUserRequest": "Người dùng cần thu hồi token, và sách nếu chỉ thu hồi theo một sách.",
    "ReviewModerationRequest": "Trạng thái hiển thị mới của đánh giá.",
    "LeakAnalysisRequest": "Phạm vi điều tra; mọi trường đều tùy chọn.",
    "MarkSeenRequest": "Chỉ nhận `{\"unread\": false}`.",
    "ComplaintResolveRequest": "Kết luận xử lý và phản hồi gửi người báo cáo.",
    "Selection": "Trang cần cấp phiên thử nghiệm V6.",
}
BODY_BY_OPERATION = {
    ("post", "/api/v1/reader/files/{token}/events"): "Sự kiện đọc, gửi dạng form (dùng được `navigator.sendBeacon`).",
    ("post", f"{ADM}/books/{{bookId}}/files"): "Loại tệp và tệp PDF, gửi dạng multipart.",
    ("post", "/api/v1/public/complaints"): "Thông tin báo cáo và ảnh bằng chứng, gửi dạng multipart.",
}

# --------------------------------------------------------------------------- schema
SCHEMA_DESCRIPTIONS = {
    "ReviewRequest": "Nội dung đánh giá khi sửa.",
    "ReviewResponse": "Một đánh giá sách.",
    "ChangePasswordRequest": "Yêu cầu đổi mật khẩu.",
    "MessageResponse": "Phản hồi chỉ gồm một thông điệp.",
    "LoanResponse": "Một lượt mượn sách.",
    "CategoryRequest": "Tên thể loại khi thêm hoặc đổi tên.",
    "CategoryResponse": "Một thể loại kèm số sách.",
    "BookRequest": "Thông tin sách khi thêm hoặc cập nhật.",
    "BookResponse": "Thông tin một cuốn sách.",
    "CreateReviewRequest": "Đánh giá mới cho một cuốn sách.",
    "BorrowRequest": "Yêu cầu mượn sách.",
    "ReadingAccessRequest": "Yêu cầu cấp link đọc PDF.",
    "CanaryLinkResponse": "Link đọc PDF có gắn canary token.",
    "ExternalPreviewResponse": "Canary token cho bản đọc thử Google Books, kèm dữ liệu để vẽ lớp phủ truy vết.",
    "SecurityEventRequest": "Sự kiện bảo mật do trình duyệt báo về.",
    "SecurityEventResponse": "Một sự kiện bảo mật đã ghi nhận.",
    "BookPreviewSessionResponse": "Phiên đọc thử PDF vừa được tạo.",
    "DwtLayout": "Bố cục dấu vô hình DWT trên trang đọc thử.",
    "RegisterRequest": "Thông tin đăng ký tài khoản.",
    "RefreshRequest": "Yêu cầu đổi refresh token lấy cặp token mới.",
    "AccessTokenResponse": "Cặp token mới sau khi refresh.",
    "PasswordResetRequest": "Yêu cầu gửi email đặt lại mật khẩu.",
    "PasswordResetConfirmRequest": "Yêu cầu đặt mật khẩu mới bằng token trong email.",
    "LogoutRequest": "Yêu cầu đăng xuất.",
    "PasswordLoginRequest": "Thông tin đăng nhập bằng email và mật khẩu.",
    "AuthResponse": "Kết quả đăng nhập: cặp token và thông tin người dùng.",
    "UserResponse": "Thông tin cơ bản của người dùng.",
    "GoogleLoginRequest": "Thông tin đăng nhập bằng Google.",
    "EmailVerificationResendRequest": "Yêu cầu gửi lại email xác thực.",
    "EmailVerificationConfirmRequest": "Yêu cầu xác thực email: `email` + `code`, hoặc chỉ `token`.",
    "Candidate": "Một canary token khớp với chữ đọc được trên ảnh rò.",
    "Read": "Chữ AI đọc được trên lớp watermark của ảnh rò.",
    "WatermarkTraceResponse": "Kết quả đọc watermark bằng AI và các token khớp.",
    "BookPreviewLogResponse": "Một phiên đọc thử trong nhật ký.",
    "Box": "Hình chữ nhật trên ảnh, đơn vị pixel.",
    "Cell": "Ô trong lưới mã QR của trang đọc thử.",
    "GridCell": "Ô trong lưới khối DWT, kèm tọa độ pixel.",
    "Region": "Vùng ảnh chứa một mã QR đọc được.",
    "PageMatchResult": "Kết quả nhận diện trang của Page-Matching.",
    "PageAlignment": "Kết quả căn chỉnh ảnh về trang chuẩn.",
    "Alignment": "Độ lệch giữa ảnh rò và trang gốc của phiên đọc thử.",
    "Bounds": "Vùng hình chữ nhật trên trang chuẩn, đơn vị pixel.",
    "DwtGrid": "Lưới khối dùng để đọc dấu vô hình DWT.",
    "LeakAnalysisRequest": "Phạm vi một lần điều tra rò rỉ (snake_case theo hợp đồng ai-leak-predictor).",
    "BookPreviewAnalysisResponse": "Kết quả phân tích ảnh rò: mã QR và dấu vô hình đọc được, phiên đọc thử suy ra.",
    "Coverage": "Phần trang gốc mà ảnh rò bao phủ.",
    "Distribution": "Một trang đã phát trong phiên đọc thử, được dùng để đối chiếu.",
    "EvidenceDiagnostics": "Thông tin chẩn đoán về ảnh rò đã nhận.",
    "RawDwtSample": "Mẫu bit DWT thô để chẩn đoán.",
    "Selection": "Một trang PDF: sách, phiên bản tệp và số trang.",
    "Preview": "Một phiên thử nghiệm dấu V6 đã cấp.",
    "CategoryMergeRequest": "Yêu cầu gộp một thể loại vào thể loại khác.",
    "CanaryRevokeForUserRequest": "Yêu cầu thu hồi hàng loạt token của một người dùng.",
    "CanaryRevokeCountResponse": "Số token đã thu hồi.",
    "BookFileResponse": "Một tệp PDF của sách.",
    "UpdateProfileRequest": "Thông tin hồ sơ cần cập nhật.",
    "MarkSeenRequest": "Cập nhật hàng loạt trạng thái đã xem của báo cáo.",
    "AdminUserPatchRequest": "Thay đổi trạng thái hoặc vai trò của tài khoản.",
    "AdminUserResponse": "Thông tin tài khoản cho quản trị.",
    "ReviewModerationRequest": "Thay đổi trạng thái hiển thị của đánh giá.",
    "LoanStatusRequest": "Chuyển trạng thái lượt mượn.",
    "ComplaintResolveRequest": "Kết luận xử lý một báo cáo rò rỉ.",
    "ComplaintResponse": "Một báo cáo rò rỉ, góc nhìn quản trị.",
    "CanaryRevokeRequest": "Yêu cầu thu hồi một canary token.",
    "BookRef": "Tham chiếu ngắn tới một cuốn sách.",
    "CanaryTokenDetail": "Chi tiết một canary token.",
    "CanaryTokenSummary": "Tóm tắt một canary token.",
    "ClientLocationResponse": "Vị trí ước lượng từ địa chỉ IP.",
    "FileRef": "Tham chiếu ngắn tới tệp PDF được phát.",
    "UserRef": "Tham chiếu ngắn tới một người dùng.",
    "BookStatusRequest": "Thay đổi trạng thái lưu hành của sách.",
    "CopyCountsRequest": "Số bản mới của sách.",
    "MyComplaintResponse": "Một báo cáo rò rỉ do chính người dùng gửi.",
    "ReviewEligibilityResponse": "Kết quả kiểm tra điều kiện viết đánh giá.",
    "ReadingAccessResponse": "Quyền đọc của người dùng với một cuốn sách.",
    "ComplaintStatusResponse": "Trạng thái báo cáo khi tra cứu công khai.",
    "ReviewStatsResponse": "Thống kê điểm đánh giá của một cuốn sách.",
    "AdminStatsResponse": "Số liệu tổng quan cho bảng điều khiển quản trị.",
    "DailyLoans": "Số lượt mượn và trả trong một ngày.",
    "NamedCount": "Một mục kèm số đếm.",
    "LeakInvestigationResponse": "Một lần điều tra rò rỉ đã lưu.",
    "LeakSuspect": "Một người đọc trong bảng xếp hạng nghi vấn rò rỉ.",
    "PageOption": "Một trang dùng được cho thử nghiệm V6.",
    "CanaryReadingEventResponse": "Một sự kiện đọc của canary token.",
    "CanaryAccessResponse": "Một lần truy cập tệp bằng canary token.",
    "CanaryLookupResult": "Kết quả tra cứu canary token.",
    "CanaryGroupSummary": "Các token của một cặp người đọc–sách.",
    "PageableObject": "Thông tin phân trang của request.",
    "SortObject": "Thông tin sắp xếp đã áp dụng.",
    "PageMetadata": "Thông tin phân trang.",
}

# Field xuất hiện ở nhiều schema với cùng nghĩa.
GENERIC_PROPERTIES = {
    "id": "Định danh (UUID).",
    "bookId": "ID (UUID) của sách.",
    "bookTitle": "Tên sách.",
    "userId": "ID (UUID) của người dùng.",
    "userEmail": "Email người dùng.",
    "userFullName": "Họ tên người dùng.",
    "email": "Địa chỉ email.",
    "fullName": "Họ và tên.",
    "role": "Vai trò: `USER` (bạn đọc) hoặc `ADMIN` (quản trị).",
    "rating": "Điểm đánh giá, từ 1 đến 5.",
    "comment": "Nhận xét.",
    "createdAt": "Thời điểm tạo (UTC).",
    "updatedAt": "Thời điểm cập nhật gần nhất (UTC).",
    "issuedAt": "Thời điểm cấp (UTC).",
    "expiresAt": "Thời điểm hết hạn (UTC).",
    "message": "Thông điệp kết quả.",
    "accessToken": "Access token JWT, hạn 15 phút; gửi qua header `Authorization: Bearer`.",
    "refreshToken": "Refresh token, hạn 7 ngày; dùng ở `/refresh` để lấy cặp token mới.",
    "name": "Tên.",
    "count": "Số lượng.",
    "pageNumber": "Số trang, bắt đầu từ 1.",
    "pageCount": "Số trang.",
    "x": "Tọa độ ngang của góc trên trái (pixel).",
    "y": "Tọa độ dọc của góc trên trái (pixel).",
    "width": "Chiều rộng (pixel).",
    "height": "Chiều cao (pixel).",
    "row": "Chỉ số hàng trong lưới.",
    "column": "Chỉ số cột trong lưới.",
    "fingerprint": "Vân tay phiên đọc thử, 12 ký tự hex.",
    "title": "Tên sách.",
    "kind": "Loại tệp: `PREVIEW` (đọc thử) hoặc `FULL` (bản đầy đủ).",
    "originalName": "Tên tệp gốc khi upload.",
    "sizeBytes": "Kích thước tệp (byte).",
    "sha256": "Mã băm SHA-256 của nội dung tệp.",
    "contentType": "Kiểu MIME của tệp.",
    "ipAddress": "Địa chỉ IP.",
    "url": "Đường dẫn đọc tệp, chứa canary token.",
    "tokenSuffix": "Vài ký tự cuối của canary token, để đối chiếu khi hỗ trợ người đọc.",
    "watermarkText": "Chữ watermark in lên trang, gồm thông tin nhận diện người đọc.",
    "fileName": "Tên tệp gợi ý khi lưu.",
    "canaryCode": "Mã canary in trên trang.",
    "pdfVersion": "Phiên bản tệp PDF (64 ký tự hex).",
    "book": "Sách liên quan.",
    "user": "Người đọc liên quan.",
    "lastSeenAt": "Lần truy cập gần nhất (UTC); `null` nếu chưa truy cập.",
    "accessCount": "Số lần truy cập tệp.",
    "distinctIpCount": "Số địa chỉ IP khác nhau đã truy cập.",
    "reason": "Lý do báo cáo: `FOUND_ONLINE` thấy trên mạng, `SOCIAL_SHARE` chia sẻ trên mạng xã hội, "
              "`SOLD_COPY` bán bản sao, `WATERMARK_SEEN` thấy watermark, `OTHER` khác.",
    "adminResponse": "Phản hồi của admin gửi người báo cáo; `null` khi chưa xử lý.",
    "resolvedAt": "Thời điểm admin xử lý (UTC); `null` khi chưa xử lý.",
    "code": "Mã tra cứu báo cáo, dạng `KN-XXXXXXXX`.",
}

COMPLAINT_STATUS = "`PENDING` chờ xử lý, `CONFIRMED` xác nhận có rò rỉ, `DISMISSED` bác bỏ."
USER_STATUS = "`ACTIVE` đang hoạt động, `SUSPENDED` bị khóa."
QR_BOX = {k: f"{v} Vị trí mã QR trên ảnh." for k, v in
          {"x": "Tọa độ ngang (pixel).", "y": "Tọa độ dọc (pixel).", "width": "Chiều rộng (pixel).",
           "height": "Chiều cao (pixel)."}.items()}

PROPERTIES = {
    "ReviewResponse": {
        "id": "ID (UUID) của đánh giá.", "userName": "Họ tên người viết đánh giá.",
        "comment": "Nhận xét; `null` nếu chỉ chấm điểm.",
        "status": "`VISIBLE` đang hiển thị, `HIDDEN_BY_ADMIN` bị admin ẩn, `DELETED` đã xóa.",
    },
    "ReviewRequest": {"rating": "Điểm đánh giá, từ 1 đến 5."},
    "CreateReviewRequest": {
        "bookId": "Sách được đánh giá.",
        "comment": "Tùy chọn. Nếu có nội dung: 10–1000 ký tự sau khi cắt khoảng trắng.",
    },
    "ChangePasswordRequest": {"currentPassword": "Mật khẩu hiện tại."},
    "LoanResponse": {
        "id": "ID (UUID) của lượt mượn.", "userEmail": "Email người mượn.", "userFullName": "Họ tên người mượn.",
        "borrowedAt": "Thời điểm mượn (UTC).", "dueAt": "Hạn trả (UTC).",
        "returnedAt": "Thời điểm trả (UTC); `null` khi chưa trả.",
        "status": "`ACTIVE` đang mượn, `PENDING_RETURN` chờ admin xác nhận trả, `OVERDUE` quá hạn, `RETURNED` "
                  "đã trả, `LOST` báo mất.",
        "renewedCount": "Số lần đã gia hạn (tối đa 1).",
    },
    "CategoryRequest": {"name": "Tên thể loại, không trùng thể loại đã có."},
    "CategoryResponse": {"id": "ID (UUID) của thể loại.", "name": "Tên thể loại.",
                         "bookCount": "Số sách thuộc thể loại."},
    "BookRequest": {
        "title": "Tên sách.", "subtitle": "Phụ đề.", "description": "Mô tả nội dung.",
        "language": "Mã ngôn ngữ, ví dụ `vi`, `en`.", "pageCount": "Số trang của sách.",
        "coverImageUrl": "URL ảnh bìa.", "totalCopies": "Tổng số bản; chỉ dùng khi thêm sách.",
        "categories": "Tên các thể loại; thể loại chưa có sẽ được tạo. Bỏ trống khi sửa thì giữ nguyên.",
    },
    "BookResponse": {
        "id": "ID (UUID) của sách.", "isbn13": "ISBN-13; `null` nếu không có.", "subtitle": "Phụ đề.",
        "description": "Mô tả nội dung.", "language": "Mã ngôn ngữ.", "publishedYear": "Năm xuất bản.",
        "pageCount": "Số trang của sách.", "coverImageUrl": "URL ảnh bìa.", "totalCopies": "Tổng số bản.",
        "availableCopies": "Số bản còn cho mượn.", "ratingAvg": "Điểm đánh giá trung bình.",
        "ratingCount": "Số đánh giá.", "status": "`ACTIVE` đang lưu hành, `RETIRED` ngừng lưu hành.",
        "authors": "Tác giả.", "categories": "Tên các thể loại.", "ggId": "ID sách trên Google Books.",
        "hasPreviewFile": "Có tệp PDF đọc thử đang dùng.", "hasFullFile": "Có tệp PDF bản đầy đủ đang dùng.",
    },
    "BorrowRequest": {"bookId": "Sách muốn mượn."},
    "ReadingAccessRequest": {"purpose": "`READ` đọc bản đầy đủ (cần lượt mượn đang mở), `PREVIEW` đọc thử."},
    "CanaryLinkResponse": {},
    "ExternalPreviewResponse": {
        "url": "Đường dẫn có canary token, chỉ dùng để ghi hành vi đọc (không phát tệp).",
        "qrRows": "Ma trận mã QR, mỗi chuỗi là một hàng ô (để trình duyệt vẽ lên lớp phủ).",
    },
    "SecurityEventRequest": {
        "eventType": "Loại sự kiện trình duyệt phát hiện.", "severity": "Mức độ nghiêm trọng.",
        "pageUrl": "Trang đang mở khi xảy ra sự kiện.", "bookId": "Sách đang đọc, nếu có.",
        "bookTitle": "Tên sách đang đọc, nếu có.", "details": "Chi tiết thêm.",
    },
    "SecurityEventResponse": {
        "id": "ID (UUID) của sự kiện.", "userId": "Người dùng gây ra sự kiện; `null` nếu chưa đăng nhập.",
        "eventType": "Loại sự kiện.", "severity": "Mức độ nghiêm trọng.", "pageUrl": "Trang đang mở.",
        "bookId": "Sách đang đọc.", "bookTitle": "Tên sách đang đọc.", "details": "Chi tiết thêm.",
        "ipAddress": "IP của request, do server ghi.", "userAgent": "User-Agent của trình duyệt, do server ghi.",
        "createdAt": "Thời điểm ghi nhận (UTC).",
    },
    "BookPreviewSessionResponse": {
        "token": "Token phiên, gửi trong header `X-Preview-Token` khi tải từng trang.",
        "pageCount": "Số trang được đọc thử.",
        "dwtLayout": "Bố cục dấu vô hình trên trang; `null` khi không áp dụng.",
        "canaryCode": "Mã canary gắn với phiên; `null` khi sách chưa có tệp PDF đọc thử riêng.",
    },
    "DwtLayout": {"blockSize": "Kích thước khối nhúng dấu (pixel).",
                  "footerHeight": "Chiều cao dải chân trang chứa mã QR (pixel)."},
    "RegisterRequest": {"email": "Email đăng nhập, dùng để nhận mã xác thực.", "fullName": "Họ và tên."},
    "AuthResponse": {"user": "Người dùng vừa đăng nhập."},
    "UserResponse": {"id": "ID (UUID) của người dùng."},
    "GoogleLoginRequest": {"idToken": "ID token do Google Sign-In cấp."},
    "PasswordResetConfirmRequest": {"token": "Token trong email đặt lại mật khẩu (hạn 30 phút, dùng một lần)."},
    "PasswordLoginRequest": {"password": "Mật khẩu."},
    "EmailVerificationConfirmRequest": {
        "email": "Email cần xác thực; đi cùng `code`.", "code": "Mã OTP 6 chữ số trong email.",
        "token": "Token trong link xác thực; dùng thay cho `email` + `code`.",
    },
    "Candidate": {
        "tokenId": "ID (UUID) của canary token.", "code": "Mã CNR của token.", "email": "Email người được cấp token.",
        "fullName": "Họ tên người được cấp token.", "issuedAt": "Thời điểm cấp token (UTC).",
        "emailMatch": "Email đọc được trùng email người được cấp.",
        "codeMatch": "`FULL` mã trùng hoàn toàn, `PARTIAL` trùng chuỗi con (từ 3 ký tự, không phân biệt hoa thường), `NONE` không trùng.",
    },
    "Read": {"emails": "Các email đọc được.", "cnrCodes": "Các mã CNR đọc được.",
             "datetimes": "Các thời điểm đọc được."},
    "WatermarkTraceResponse": {"read": "Chữ AI đọc được trên ảnh.",
                               "candidates": "Tối đa 10 token khớp, khớp tốt hơn đứng trước."},
    "BookPreviewLogResponse": {
        "userId": "Người đọc thử.", "readerName": "Họ tên người đọc thử; `null` nếu không có.", "createdAt": "Thời điểm mở phiên (UTC).",
        "expiresAt": "Thời điểm phiên hết hạn (UTC).", "pageNumbers": "Các trang đã tải trong phiên.",
        "confidencePercent": "Độ tin cậy (%) khi phiên được suy ra từ ảnh; `null` khi tra trực tiếp.",
        "canaryTokenId": "Canary token của phiên; `null` nếu phiên không gắn token.",
        "canaryCode": "Mã canary của phiên; `null` nếu không có.",
    },
    "Region": {
        **QR_BOX, "fingerprint": "Vân tay đọc được từ mã QR.", "pageNumber": "Số trang mã hóa trong QR.",
        "correctedCodewords": "Số codeword phải sửa lỗi khi đọc; càng ít càng tin cậy.",
        "cell": "Ô lưới nơi tìm thấy mã.", "original": "Vị trí tương ứng trên trang gốc.",
        "upright": "Mã QR nằm đúng chiều.",
    },
    "GridCell": {"x": "Tọa độ ngang của ô trên ảnh (pixel).", "y": "Tọa độ dọc của ô trên ảnh (pixel)."},
    "PageMatchResult": {
        "status": "Kết quả nhận diện; `matched` là tìm được trang.",
        "documentId": "ID tài liệu (64 ký tự hex); `null` khi không khớp.",
        "documentName": "Tên tài liệu; `null` khi không khớp.",
        "pageNumber": "Trang khớp; `null` khi không khớp.",
        "method": "Phương pháp nhận diện đã dùng.",
        "canonicalImageUrl": "Đường dẫn ảnh trang chuẩn trong API này; `null` khi không khớp.",
        "alignment": "Kết quả căn chỉnh; chỉ có ở `/alignments` khi khớp.",
    },
    "PageAlignment": {
        "alignedImagePng": "Ảnh đã căn về khung trang chuẩn (PNG, base64).",
        "validMaskPng": "Mặt nạ vùng ảnh có dữ liệu hợp lệ sau căn chỉnh (PNG, base64).",
        "sourceToCanonical": "Ma trận biến đổi từ ảnh gửi lên sang trang chuẩn.",
        "visibleBounds": "Vùng trang chuẩn nhìn thấy trong ảnh.",
        "validFraction": "Tỷ lệ diện tích trang có dữ liệu hợp lệ (0–1).",
        "dwtGrid": "Lưới khối dùng để đọc dấu vô hình.", "rotationDegrees": "Góc xoay ước lượng (độ).",
        "scaleX": "Tỷ lệ co giãn theo trục ngang.", "scaleY": "Tỷ lệ co giãn theo trục dọc.",
        "medianError": "Sai số trung vị của các điểm khớp (pixel); `null` nếu không tính được.",
        "inlierRatio": "Tỷ lệ điểm khớp hợp lệ (0–1); `null` nếu không tính được.",
    },
    "Alignment": {"pageNumber": "Trang của phiên đọc thử khớp với ảnh.",
                  "x": "Độ lệch ngang so với trang gốc (pixel).", "y": "Độ lệch dọc so với trang gốc (pixel)."},
    "DwtGrid": {
        "space": "Hệ tọa độ của lưới.", "width": "Chiều rộng lưới (pixel).", "height": "Chiều cao lưới (pixel).",
        "blockSize": "Kích thước một khối (pixel).", "sourceToGrid": "Ma trận biến đổi từ ảnh gửi lên sang lưới.",
        "validCells": "Các ô có đủ dữ liệu để đọc dấu.",
    },
    "LeakAnalysisRequest": {
        "page_number": "Trang của ảnh rò, nếu admin biết (1–100000).",
        "captured_at": "Thời điểm chụp ảnh rò, nếu admin biết.",
    },
    "BookPreviewAnalysisResponse": {
        "analysisId": "ID lần phân tích.",
        "status": "Kết luận: `MATCH` QR và dấu vô hình cùng chỉ một phiên, `QR_ONLY` chỉ QR, `DWT_ONLY` chỉ dấu "
                  "vô hình, `CONFLICT` hai nguồn chỉ khác phiên, `NOT_DETECTED` không đọc được.",
        "qrTokens": "Vân tay đọc được từ mã QR.", "dwtTokens": "Vân tay giải được từ dấu vô hình.",
        "qrRegions": "Các vùng mã QR đọc được.", "dwtRegions": "Các vùng giải được dấu vô hình.",
        "dwtChecked": "Số phiên đã đối chiếu dấu vô hình.",
        "dwtStatus": "`CHECKED` đã đối chiếu dấu vô hình, `NOT_CONFIGURED` chưa cấu hình bộ giải.",
        "session": "Phiên đọc thử suy ra từ ảnh; `null` nếu không xác định được.",
        "distributions": "Các trang đã phát trong phiên suy ra.",
        "alignment": "Độ lệch so với trang gốc; `null` nếu không căn được.",
        "coverage": "Phần trang gốc mà ảnh bao phủ; `null` nếu không xác định được.",
        "rawDwtSamples": "Mẫu bit dấu vô hình thô; bỏ khỏi JSON khi không có.",
        "diagnostics": "Thông tin chẩn đoán về ảnh; `null` nếu không có.",
    },
    "Coverage": {"pageNumber": "Trang được bao phủ.", "suspect": "Vùng tương ứng trên ảnh rò.",
                 "original": "Vùng tương ứng trên trang gốc."},
    "Distribution": {
        "id": "ID bản phát.", "canonicalImageId": "ID ảnh trang chuẩn.", "pageNumber": "Trang đã phát.",
        "canonicalVersion": "Phiên bản ảnh trang chuẩn.", "algorithmVersion": "Phiên bản thuật toán nhúng dấu.",
        "configVersion": "Phiên bản cấu hình nhúng dấu.", "width": "Chiều rộng trang chuẩn (pixel).",
        "height": "Chiều cao trang chuẩn (pixel).",
    },
    "EvidenceDiagnostics": {"width": "Chiều rộng ảnh rò (pixel).", "height": "Chiều cao ảnh rò (pixel)."},
    "RawDwtSample": {"sampleId": "Mã mẫu.", "status": "Kết quả giải mẫu.", "plane": "Mặt phẳng màu đã đọc.",
                     "bits": "Chuỗi bit đọc được."},
    "Selection": {"bookId": "ID (UUID) của sách.", "pageNumber": "Số trang, bắt đầu từ 1."},
    "Preview": {"sessionId": "Mã phiên thử nghiệm.", "selection": "Trang được thử nghiệm.",
                "embeddingConfig": "Cấu hình nhúng dấu V6.", "amplitude": "Biên độ nhúng dấu.",
                "issuedAt": "Thời điểm cấp phiên (ISO-8601)."},
    "CategoryMergeRequest": {"sourceId": "Thể loại bị gộp; sẽ bị xóa.",
                             "targetId": "Thể loại nhận sách; khác `sourceId`."},
    "CanaryRevokeForUserRequest": {"userId": "Người dùng cần thu hồi token.",
                                   "bookId": "Chỉ thu hồi token của sách này; bỏ trống là mọi sách."},
    "CanaryRevokeCountResponse": {"revoked": "Số token đã thu hồi."},
    "BookFileResponse": {"id": "ID (UUID) của tệp.", "pageCount": "Số trang PDF; `null` nếu chưa đọc được.",
                         "status": "`ACTIVE` đang dùng, `ARCHIVED` đã lưu trữ.",
                         "createdAt": "Thời điểm upload (UTC).",
                         "archivedAt": "Thời điểm lưu trữ (UTC); `null` khi đang dùng."},
    "UpdateProfileRequest": {"fullName": "Họ tên mới."},
    "MarkSeenRequest": {"unread": "Chỉ nhận `false` (đánh dấu đã xem)."},
    "AdminUserPatchRequest": {"status": f"{USER_STATUS} Khóa tài khoản thì mọi phiên bị thu hồi.",
                              "role": "Vai trò mới: `USER` hoặc `ADMIN`."},
    "AdminUserResponse": {"id": "ID (UUID) của người dùng.", "status": USER_STATUS,
                          "promotedBy": "ID (UUID) của admin đã cấp quyền; `null` nếu là user thường hoặc admin gốc.",
                          "rootAdmin": "`true` nếu là admin gốc được cấp qua bootstrap config.",
                          "canManage": "`true` nếu admin đang đăng nhập đủ quyền phân cấp để thao tác trên tài khoản này."},
    "ReviewModerationRequest": {"status": "`HIDDEN_BY_ADMIN` để ẩn, `VISIBLE` để khôi phục."},
    "LoanStatusRequest": {"status": "`RETURNED` xác nhận đã nhận sách (hoặc thu hồi sách đã mất), `LOST` báo mất. "
                                    "Giá trị khác trả `400`."},
    "ComplaintResolveRequest": {"status": "Kết luận: `CONFIRMED` xác nhận rò rỉ, `DISMISSED` bác bỏ.",
                                "adminResponse": "Phản hồi gửi người báo cáo, tối đa 2000 ký tự."},
    "ComplaintResponse": {
        "id": "ID (UUID) của báo cáo.", "reporterUserId": "Tài khoản người báo cáo; `null` nếu gửi khi chưa đăng nhập.",
        "reporterEmail": "Email người báo cáo.", "reporterName": "Họ tên người báo cáo.",
        "bookId": "Sách bị lộ; `null` nếu không rõ.", "bookTitle": "Tên sách bị lộ; `null` nếu không rõ.",
        "sourceUrl": "Nơi thấy nội dung bị lộ.", "description": "Mô tả của người báo cáo.",
        "status": COMPLAINT_STATUS, "resolvedByEmail": "Email admin đã xử lý; `null` khi chưa xử lý.",
        "createdAt": "Thời điểm gửi báo cáo (UTC).",
    },
    "CanaryRevokeRequest": {"status": "Chỉ nhận `REVOKED`.",
                            "reason": "Lý do thu hồi; mặc định `ADMIN`."},
    "BookRef": {"id": "ID (UUID) của sách."},
    "CanaryTokenDetail": {
        "summary": "Tóm tắt token.",
        "revokeReason": "Lý do thu hồi: `RETURNED` đã trả sách, `LOST` báo mất, `SUSPENDED` tài khoản bị khóa, "
                        "`ADMIN` admin thu hồi, `PASSWORD_CHANGED` đổi mật khẩu; `null` khi chưa thu hồi.",
        "createdIpAddress": "IP lúc cấp token.", "createdIpHash": "Mã băm IP lúc cấp token.",
        "createdUaHash": "Mã băm User-Agent lúc cấp token.", "createdLocation": "Vị trí ước lượng lúc cấp token.",
        "file": "Tệp PDF được phát bằng token.",
        "riskFlags": "Cờ rủi ro: `MANY_IPS` nhiều IP truy cập, `ACCESSED_AFTER_RETURN` truy cập sau khi đã trả sách.",
    },
    "CanaryTokenSummary": {
        "id": "ID (UUID) của token.", "tokenPrefix": "Vài ký tự đầu của token.",
        "loanId": "Lượt mượn gắn với token; `null` với token đọc thử.",
        "purpose": "`READ` đọc bản đầy đủ, `PREVIEW` đọc thử.",
        "revokedAt": "Thời điểm thu hồi (UTC); `null` khi chưa thu hồi.",
        "status": "`ACTIVE` còn hiệu lực, `EXPIRED` hết hạn, `REVOKED` đã thu hồi.",
    },
    "ClientLocationResponse": {
        "ipVersion": "Phiên bản giao thức IP.", "countryCode": "Mã quốc gia ISO.", "country": "Quốc gia.",
        "region": "Vùng/tỉnh.", "city": "Thành phố.", "latitude": "Vĩ độ.", "longitude": "Kinh độ.",
        "timezone": "Múi giờ.", "isp": "Nhà cung cấp mạng.", "source": "Nguồn tra cứu vị trí.",
    },
    "FileRef": {"id": "ID (UUID) của tệp."},
    "UserRef": {"id": "ID (UUID) của người dùng."},
    "BookStatusRequest": {"status": "`RETIRED` ngừng lưu hành, `ACTIVE` kích hoạt lại."},
    "CopyCountsRequest": {"totalCopies": "Tổng số bản mới.", "availableCopies": "Số bản còn mới."},
    "MyComplaintResponse": {"bookTitle": "Tên sách bị lộ; `null` nếu không rõ.", "status": COMPLAINT_STATUS,
                            "createdAt": "Thời điểm gửi báo cáo (UTC).",
                            "unread": "Có kết quả xử lý mà người dùng chưa xem."},
    "ReviewEligibilityResponse": {"eligible": "Được viết đánh giá.", "alreadyReviewed": "Đã đánh giá sách này.",
                                  "reason": "Lý do chưa đủ điều kiện; `null` khi đủ điều kiện."},
    "ReadingAccessResponse": {
        "canRead": "Được đọc bản đầy đủ.", "canPreview": "Được đọc thử.",
        "loanId": "Lượt mượn đang mở; `null` nếu không có.", "dueAt": "Hạn trả của lượt mượn; `null` nếu không có.",
        "hasFullFile": "Sách có tệp PDF bản đầy đủ.", "hasPreviewFile": "Sách có tệp PDF đọc thử.",
    },
    "ComplaintStatusResponse": {"status": COMPLAINT_STATUS, "createdAt": "Thời điểm gửi báo cáo (UTC)."},
    "ReviewStatsResponse": {"averageRating": "Điểm trung bình.", "totalReviews": "Tổng số đánh giá.",
                            "ratingDistribution": "Số đánh giá theo từng mức sao (khóa là số sao)."},
    "AdminStatsResponse": {
        "totalUsers": "Tổng số người dùng.", "totalAdmins": "Số tài khoản admin.",
        "activeBooks": "Số sách đang lưu hành.", "totalCopies": "Tổng số bản sách.",
        "availableCopies": "Số bản còn cho mượn.", "loansByStatus": "Số lượt mượn theo trạng thái.",
        "loansPerDay": "Lượt mượn và trả theo ngày.", "topCategories": "Thể loại có nhiều sách nhất.",
        "topBooks": "Sách được mượn nhiều nhất.",
    },
    "DailyLoans": {"date": "Ngày.", "borrowed": "Số lượt mượn.", "returned": "Số lượt trả."},
    "NamedCount": {"name": "Tên thể loại hoặc tên sách.", "count": "Số sách của thể loại, hoặc số lượt mượn của sách."},
    "LeakInvestigationResponse": {
        "id": "ID (UUID) của lần điều tra.", "createdAt": "Thời điểm chạy (UTC).",
        "adminId": "Admin đã chạy.", "adminEmail": "Email admin đã chạy.", "bookTitle": "Tên sách tại thời điểm chạy.",
        "directMatchTokenId": "Canary token khớp trực tiếp đã gửi, nếu có.",
        "windowFrom": "Đầu cửa sổ dữ liệu (UTC).", "windowTo": "Cuối cửa sổ dữ liệu (UTC).",
        "model": "Model AI đã dùng.", "candidateCount": "Số người đọc trong phạm vi.",
        "suspectCount": "Số người được xếp hạng.", "topSuspectUserId": "Người đứng đầu tại thời điểm chạy.",
        "summary": "Tóm tắt của AI.",
    },
    "PageOption": {"bookId": "ID (UUID) của sách.", "title": "Tên sách."},
    "CanaryReadingEventResponse": {
        "id": "Số thứ tự sự kiện.", "occurredAt": "Thời điểm xảy ra (UTC).",
        "event": "`OPEN` mở, `CLOSE` đóng, `RELOAD` tải lại, `SUSPICIOUS` đáng ngờ, `PAGE_VIEW` xem trang.",
        "detail": "Ghi chú kèm sự kiện (ví dụ `p:3,4,5` với `PAGE_VIEW`).", "ipAddress": "IP gửi sự kiện.",
    },
    "CanaryAccessResponse": {
        "id": "Số thứ tự lần truy cập.", "accessedAt": "Thời điểm truy cập (UTC).",
        "ipHash": "Mã băm IP.", "uaHash": "Mã băm User-Agent.", "ipAddress": "IP truy cập.",
        "location": "Vị trí ước lượng từ IP.",
        "outcome": "Kết quả: `OK` phát tệp, `EXPIRED` token hết hạn, `REVOKED` token đã thu hồi, `FORBIDDEN` không "
                   "còn quyền đọc, `NOT_FOUND` không có tệp.",
        "bytesSent": "Số byte đã gửi.", "rangeHeader": "Header `Range` của request.",
        "requestId": "Mã request để đối chiếu log.",
    },
    "CanaryLookupResult": {
        "matched": "Tìm thấy token.", "matchType": "Cách khớp: `ID` UUID token, `TOKEN` token đầy đủ, `URL` đường dẫn đọc, `PREFIX` tiền tố.",
        "tokens": "Các token khớp (tối đa 20).", "signals": "Ghi chú nhanh về token để điều tra.",
    },
    "CanaryGroupSummary": {"tokenCount": "Số token đã cấp.", "activeTokenCount": "Số token còn hiệu lực.",
                           "lastIssuedAt": "Lần cấp token gần nhất (UTC)."},
    "PageableObject": {"pageNumber": "Số trang, bắt đầu từ 0.", "pageSize": "Kích thước trang."},
    "SortObject": {"empty": "Không có tiêu chí sắp xếp."},
    "LeakAnalysisResponse": {"window": "Cửa sổ dữ liệu đã xét.", "from": "Đầu cửa sổ (UTC).",
                             "to": "Cuối cửa sổ (UTC).", "book_id": "Sách được xét; `null` là mọi sách.",
                             "summary": "Tóm tắt của AI."},
    "UnavailableEvidence": {},
    "EvidenceItem": {},
    "LeakSuspect": {
        "rank": "Thứ hạng, bắt đầu từ 1.", "user_id": "ID (UUID) của người đọc.", "email": "Email người đọc.",
        "full_name": "Họ tên người đọc.", "user_status": "Trạng thái tài khoản người đọc.",
        "max_session_score": "Điểm cao nhất của một phiên đọc.",
        "suspicious_session_count": "Số phiên đọc có hành vi đáng ngờ.",
        "detected_combinations": "Các tổ hợp hành vi đáng ngờ phát hiện được.",
        "reasoning": "Giải thích của AI.",
    },
    "ApiError": {"status": "Mã trạng thái HTTP.", "code": "Mã lỗi ổn định, dùng để xử lý ở client.",
                 "message": "Mô tả lỗi cho người phát triển.", "timestamp": "Thời điểm xảy ra lỗi (UTC)."},
    "SpringError": {"timestamp": "Thời điểm xảy ra lỗi (UTC).", "status": "Mã trạng thái HTTP.",
                    "error": "Tên trạng thái HTTP.", "path": "Đường dẫn của request."},
}

# Phân trang kiểu Spring (Page*, PagedModel*).
PAGE_PROPERTIES = {
    "content": "Các phần tử của trang hiện tại.",
    "totalElements": "Tổng số phần tử khớp điều kiện.",
    "totalPages": "Tổng số trang.",
    "size": "Kích thước trang.",
    "number": "Số trang hiện tại, bắt đầu từ 0.",
    "first": "Là trang đầu.",
    "last": "Là trang cuối.",
    "numberOfElements": "Số phần tử có trong trang này.",
    "sort": "Thông tin sắp xếp đã áp dụng.",
    "pageable": "Thông tin phân trang của request.",
    "empty": "Trang không có phần tử nào.",
    "offset": "Vị trí của phần tử đầu trang trong toàn bộ kết quả.",
    "paged": "Request có phân trang.",
    "unpaged": "Request không phân trang.",
    "sorted": "Có sắp xếp.",
    "unsorted": "Không sắp xếp.",
    "page": "Thông tin phân trang.",
}
PAGE_HELPERS = {"PageableObject", "SortObject", "PageMetadata"}

# Field của schema khai báo ngay trong path (không nằm trong components).
INLINE_PROPERTIES = {
    "hasPdf": "Sách có tệp PDF đọc thử.",
    "count": "Số báo cáo có kết quả mới chưa xem.",
    "email": "Email liên hệ; kết quả xử lý được gửi về địa chỉ này.",
    "fullName": "Họ tên người báo cáo.",
    "reason": GENERIC_PROPERTIES["reason"],
    "description": "Mô tả thêm về nội dung bị lộ.",
    "confidencePercent": "Độ tin cậy (%) của vân tay đọc được; `null` khi không đọc được.",
    "validBlocks": "Số khối QR đọc được.",
    "authenticatedBlocks": "Số khối QR xác thực được chữ ký.",
    "regions": "Các vùng mã QR đọc được.",
}
