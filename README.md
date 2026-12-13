# HK1_2627_INT3505E_2_nhom6 — Hệ thống thư viện điện tử (LMS)

Thư viện điện tử cho phép bạn đọc tra cứu, mượn, trả, gia hạn và đọc sách PDF ngay trên trình
duyệt; quản trị viên quản lý sách, danh mục, người dùng và mượn trả. Trọng tâm của dự án là **quy
trình phát hiện và chống rò rỉ tài liệu**: mỗi lần đọc gắn một canary token định danh, tài liệu
mang watermark truy vết được, trình đọc ghi nhận hành vi trích xuất nội dung, và quản trị viên truy
ra nguồn của một ảnh rò rỉ rồi xếp hạng người đáng nghi.

## Thành phần

| Thành phần | Thư mục | Công nghệ | Cổng |
|---|---|---|---|
| Backend | `backend/src/lms` | Spring Boot 4.1, Java 25, Flyway (V1–V28), PostgreSQL 16 | 8080 |
| Giao diện bạn đọc | `frontend/main-web` | React 19, Vite, Tailwind v4 | 5173 |
| Giao diện quản trị | `frontend/admin-web` | React 19, Vite, Tailwind | 5175 |
| Dịch vụ xếp hạng nghi vấn | `backend/src/ai-leak-predictor` | Python, FastAPI, Gemini | 127.0.0.1:6767 |
| Dịch vụ nhận diện trang | `backend/src/lms/page-matching` | Python (chạy trong Docker) | 127.0.0.1:8092 |
| Hạ tầng dev (`docker compose`) | `backend/src/lms/docker-compose.yml` | PostgreSQL, Mailpit | 5433 / 8025 |

Xác thực: JWT tự ký ở backend (access 15 phút, refresh 7 ngày, xoay vòng refresh). Bạn đọc đăng
ký bằng email kèm mã OTP 6 số, hoặc đăng nhập Google. Trang quản trị chỉ chấp nhận tài khoản có vai
trò ADMIN. Xem thêm
[ADR-0006](backend/development-principles/specs/master-docs/adr/0006-current-phase-authentication-boundary.md).

## Chạy nhanh

Cách nhanh nhất là script chạy toàn bộ hệ thống (cần Docker Desktop, JDK 25, Node.js và Python):

```powershell
.\run-all.ps1
```

| Lệnh | Tác dụng |
|---|---|
| `.\run-all.ps1` | Khởi động Postgres + Mailpit, backend, ai-leak-predictor, page-matching (nếu đã build image), hai giao diện web |
| `.\run-all.ps1 -Seed` | Như trên, thêm dữ liệu demo cho quy trình rò rỉ (`dev/seed-leak-demo.sql`, `dev/seed-more-demo.sql`) |
| `.\run-all.ps1 -Status` | Chỉ kiểm tra dịch vụ nào đang chạy |
| `.\run-all.ps1 -Restart` | Dừng rồi khởi động lại |
| `.\run-all.ps1 -Stop` | Dừng tất cả (dữ liệu vẫn giữ trong volume Docker) |
| `.\run-all.ps1 -SkipInstall -NoBrowser` | Bỏ qua `npm install`, không tự mở trình duyệt |

Bị chặn chạy script thì dùng `powershell -ExecutionPolicy Bypass -File .\run-all.ps1`.

Dịch vụ page-matching có image nặng nên script không tự build. Build một lần:

```powershell
cd backend/src/lms; docker compose --profile page-matching build page-matching
```

Chạy từng phần bằng tay, tài khoản thử và cách xử lý lỗi: xem [RUN_GUIDE.md](RUN_GUIDE.md).
Mã OTP xác thực email xem tại Mailpit: http://localhost:8025.

## Quy trình phát hiện và chống rò rỉ

| Lớp | Hệ thống làm gì |
|---|---|
| 1. Ngăn chặn | Chỉ người đang có khoản mượn mở mới nhận được link đọc. Token `cnr_` 128 bit, chỉ lưu SHA-256, hạn 30 phút (đọc thử 15 phút), tối đa 12 giờ. Mỗi lần phát PDF đều kiểm tra lại khoản mượn và tài khoản |
| 2. Răn đe | Chữ watermark (email, mã CNR, thời điểm) phủ trên mọi trang. Bản đọc thử được dựng thành ảnh phía server, thêm mã QR và dấu V6 vô hình |
| 3. Phát hiện hành vi | Trình đọc ghi nhận PrintScreen, Win+Shift+S, mở DevTools, in, sao chép, lưu trang, chuột phải, gỡ watermark, rời cửa sổ |
| 4. Truy vết nguồn | Từ ảnh rò: đọc QR, sau đó đối chiếu dấu V6 (qua page-matching), tra mã CNR, hoặc dùng AI đọc chữ watermark. Kết quả là phiên đọc, người đọc, sách và trang |
| 5. Xếp hạng nghi vấn | `ai-leak-predictor` tính điểm Re(w) 0–100 từ hành vi đã ghi nhận; Gemini chỉ thêm nhận định, không đổi thứ hạng |
| 6. Phản ứng và riêng tư | Thu hồi token, khóa tài khoản, lưu lịch sử điều tra. Bạn đọc gửi báo cáo rò rỉ công khai; dữ liệu gửi AI được ẩn danh |

Tài liệu chi tiết:

- [LEAK_GUIDE.md](LEAK_GUIDE.md): hướng dẫn kiểm tra rò rỉ và xếp hạng nghi vấn.
- [docs/design/CANARY_PDF_DESIGN.md](docs/design/CANARY_PDF_DESIGN.md): thiết kế canary token.
- [docs/design/preview-spread-spectrum-v6-research.md](docs/design/preview-spread-spectrum-v6-research.md): nghiên cứu dấu V6.
- [backend/src/ai-leak-predictor/README.md](backend/src/ai-leak-predictor/README.md): công thức điểm và cấu hình dịch vụ xếp hạng.
- [docs/report/](docs/report/): báo cáo dự án.

## Tài liệu API

- Swagger UI khi backend đang chạy: http://localhost:8080/swagger-ui.html. Spec thô của springdoc
  ở http://localhost:8080/v3/api-docs.
- Spec OpenAPI 3.1 đầy đủ (103 thao tác, có ví dụ thành công và lỗi):
  [docs/api/openapi.yaml](docs/api/openapi.yaml), [docs/api/openapi.json](docs/api/openapi.json).
- Minh chứng các lần gọi API thật: [docs/api/api-evidence.md](docs/api/api-evidence.md).

Quy ước đường dẫn (RESTful):

- URL chỉ chứa danh từ. Đổi trạng thái một tài nguyên dùng `PATCH` với trạng thái mới trong body, ví dụ
  `PATCH /api/v1/admin/loans/{loanId}` `{"status": "RETURNED"}` hay `PATCH /api/v1/admin/users/{userId}`
  `{"status": "SUSPENDED"}`.
- Thao tác nghiệp vụ không gắn với một trường được mô hình hóa thành tài nguyên con, ví dụ
  `POST /api/v1/users/me/loans/{loanId}/renewals`, `POST /api/v1/admin/category-merges`,
  `POST /api/v1/admin/leak-investigations`. Hủy một yêu cầu dùng `DELETE`, ví dụ
  `DELETE /api/v1/admin/loans/{loanId}/return-request`.
- Tạo mới trả `201`; xóa hoặc cập nhật không cần trả dữ liệu trả `204`.
- Nhóm `/api/v1/public/auth/*` giữ dạng động từ (`login`, `logout`, `refresh`) theo quy ước chung của các API xác thực.

Spec được sinh từ backend đang chạy, không sửa tay. Sau khi thêm hoặc đổi endpoint, khai báo nó
trong `OPERATIONS` của `.tools/enrich_openapi.py` rồi chạy lại:

```powershell
python .tools/enrich_openapi.py
```

Script dừng với lỗi nếu backend có endpoint chưa khai báo, hoặc khai báo một endpoint không còn
tồn tại. Script ghi cùng lúc `docs/api/openapi.{json,yaml}` và bản sao cho Swagger UI trong
`backend/src/lms/src/main/resources/static/openapi/`.

## Cấu hình quan trọng

| Biến | Nơi đặt | Ý nghĩa |
|---|---|---|
| `JWT_SECRET` | backend | Khóa ký JWT, tối thiểu 32 byte; ngoài profile `dev` phải đặt khóa riêng |
| `CANARY_IP_PEPPER` | backend | Pepper để băm IP; bắt buộc ngoài profile `dev` |
| `CANARY_GEOIP_APPROXIMATE_INTERNAL` | backend | IP nội bộ/loopback lấy vị trí gần đúng theo IP của máy chủ; mặc định bật, đặt `false` để chỉ ghi "mạng nội bộ" |
| `APP_BOOTSTRAP_ADMIN_EMAILS` | backend | Email được cấp quyền ADMIN khi đăng ký |
| `GOOGLE_CLIENT_ID` | backend (+ `VITE_GOOGLE_CLIENT_ID` ở main-web) | Chỉ cần khi dùng đăng nhập Google |
| `AI_LEAK_INTERNAL_API_KEY` / `INTERNAL_API_KEY` | backend / ai-leak-predictor | Khóa nội bộ dùng chung; hai giá trị phải trùng nhau |
| `GEMINI_API_KEY` | ai-leak-predictor | Khóa gọi Gemini cho nhận định AI và đọc chữ watermark |
| `PAGE_MATCHING_TOKEN` | backend + page-matching | Khóa gọi dịch vụ nhận diện trang |

Mẫu đầy đủ: `backend/src/lms/.env.example` và `backend/src/ai-leak-predictor/.env.example`.

## Kiểm thử

```powershell
cd backend/src/lms; ./mvnw test
```

```powershell
cd backend/src/ai-leak-predictor; python -m pytest -v
```

## Cấu trúc thư mục

```text
backend/src/lms/                 Spring Boot backend, migration Flyway, docker-compose, page-matching
backend/src/ai-leak-predictor/   Dịch vụ xếp hạng nghi vấn (FastAPI + Gemini)
frontend/main-web/               Giao diện bạn đọc
frontend/admin-web/              Giao diện quản trị (có trang Truy vết rò rỉ)
database/                        Dữ liệu sách mẫu
dev/                             Dữ liệu demo cho quy trình rò rỉ
docs/api/                        Spec OpenAPI và minh chứng gọi API
docs/design/                     Thiết kế canary token và dấu V6
docs/report/                     Báo cáo dự án
.tools/                          Script sinh tài liệu API
```
