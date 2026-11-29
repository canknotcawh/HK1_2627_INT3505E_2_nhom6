package com.soa.gr6.lms.config.openapi;

/**
 * Nguồn duy nhất khai báo giá trị mẫu (example) cho Swagger UI và {@code @ApiResponse}.
 *
 * <p>DTO/controller chỉ tham chiếu hằng số ở đây. {@code docs/api/openapi.json} và
 * {@code docs/api/openapi.yaml} chỉ giữ cấu trúc (path, schema, mã lỗi) và không khai báo
 * example, nên khi đổi giá trị mẫu chỉ cần sửa file này.
 */
public final class ApiExamples {

    // --- Định danh / thông tin người dùng ---
    public static final String BOOK_ID = "5c1e0a92-2b7f-4c3d-8f11-2a3b4c5d6e70";
    public static final String USER_ID = "a1b2c3d4-e5f6-4a7b-8c9d-0e1f2a3b4c5d";
    public static final String CATEGORY_ID = "d9e0f1a2-b3c4-4d5e-8f6a-7b8c9d0e1f2a";
    public static final String EMAIL = "reader@example.com";
    public static final String FULL_NAME = "Nguyễn Văn A";
    public static final String PASSWORD = "P@ssw0rd123";
    public static final String NEW_PASSWORD = "N3wP@ssw0rd!";
    public static final String REFRESH_TOKEN =
            "eyJhbGciOiJIUzI1NiIsInR5cCI6IkpXVCJ9.eyJzdWIiOiJhMWIyYzNkNC1lNWY2LTRhN2ItOGM5ZC0wZTFmMmEzYjRjNWQi"
                    + "LCJ0eXAiOiJyZWZyZXNoIiwiaWF0IjoxNzk2MDAwMDAwfQ.c2lnbmF0dXJlLWRlbW8tY2hhbmdlLW1l";
    public static final String EMAIL_VERIFICATION_TOKEN = "eyJhbGciOiJIUzI1NiJ9.demo-email-verification-token";
    public static final String VERIFICATION_CODE = "\"123456\"";

    // --- Sách ---
    public static final String ISBN13 = "\"9780132350884\"";
    public static final String BOOK_TITLE = "Lập trình hướng đối tượng với Java";
    public static final String BOOK_SUBTITLE = "Từ cơ bản đến thực hành";
    public static final String BOOK_DESCRIPTION =
            "Giáo trình OOP: đóng gói, kế thừa, đa hình và thiết kế hướng đối tượng.";
    public static final String BOOK_LANGUAGE = "vi";
    public static final String BOOK_PUBLISHED_YEAR = "2021";
    public static final String BOOK_PAGE_COUNT = "464";
    public static final String BOOK_COVER_URL = "https://cdn.example.com/covers/lthdt-java.jpg";
    public static final String BOOK_GG_ID = "abc123xyz789";
    public static final String BOOK_CATEGORY = "Lập trình";
    public static final String SECURITY_PAGE_URL = "http://localhost:5173/books/" + BOOK_ID;
    public static final String EMAIL_CONFIRM_BODY =
            "{\"email\":\"" + EMAIL + "\",\"code\":\"123456\"}";

    // --- Số bản sao / đánh giá ---
    public static final String TOTAL_COPIES = "5";
    public static final String AVAILABLE_COPIES = "3";
    public static final String REVIEW_RATING = "5";
    public static final String REVIEW_COMMENT = "Nội dung rõ ràng, ví dụ thực tế.";

    // --- Mô tả lỗi dùng chung cho các controller ---
    public static final String DESC_400 = """
            400 — Dữ liệu gửi lên không hợp lệ (VALIDATION_FAILED).
            Thiếu field bắt buộc, sai định dạng, vi phạm ràng buộc (@Min/@Max/@Size/@Pattern),
            hoặc body JSON sai cú pháp/sai kiểu. Khi lỗi theo từng field, response có thêm
            `fieldErrors` để client hiển thị đúng ô nhập.""";
    public static final String DESC_401 = """
            401 — Chưa xác thực hoặc access token không hợp lệ (UNAUTHORIZED).
            Thiếu header `Authorization: Bearer <accessToken>`, token hết hạn (15 phút),
            sai chữ ký/issuer, gửi refresh token thay vì access token, hoặc tài khoản
            không còn tồn tại. Response kèm header `WWW-Authenticate: Bearer`.""";
    public static final String DESC_409 = """
            409 — Xung đột trạng thái/tài nguyên nên không thực hiện được.
            Mã lỗi tuỳ endpoint: `LOAN_ALREADY_OPEN`, `NO_COPIES_AVAILABLE`, `BOOK_RETIRED`,
            `EMAIL_ALREADY_REGISTERED`, `ISBN_ALREADY_EXISTS`, `REVIEW_ALREADY_EXISTS`,
            `GOOGLE_ACCOUNT_ONLY`... Client nên đọc `code` để hiển thị thông báo phù hợp.""";
    public static final String DESC_500 = """
            500 — Lỗi phía server (exception không được xử lý: mất kết nối DB, lỗi storage...).
            Client nên hiển thị thông báo chung và cho phép thử lại.""";

    public static final String ERROR_400 = """
            {
              "status": 400,
              "code": "VALIDATION_FAILED",
              "message": "invalid request data",
              "timestamp": "2026-11-29T08:15:30Z",
              "fieldErrors": {
                "title": "must not be blank"
              }
            }""";
    public static final String ERROR_401 = """
            {
              "status": 401,
              "code": "UNAUTHORIZED",
              "message": "not authenticated or invalid token",
              "timestamp": "2026-11-29T08:15:30Z"
            }""";
    public static final String ERROR_409 = """
            {
              "status": 409,
              "code": "LOAN_ALREADY_OPEN",
              "message": "user already has an open loan for this book",
              "timestamp": "2026-11-29T08:15:30Z"
            }""";
    public static final String ERROR_500 = """
            {
              "timestamp": "2026-11-29T08:15:30Z",
              "status": 500,
              "error": "Internal Server Error",
              "path": "/api/v1/users/me/loans"
            }""";

    private ApiExamples() {
    }
}
