# Hướng Dẫn Kiểm Tra Leak Với Watermark V6

Hướng dẫn chạy LMS local, mở sách mẫu trên giao diện bạn đọc và truy vết ảnh
chụp bằng trang **Kiểm tra leak** của quản trị viên.

---

## 0. Chuẩn bị

- Java 25, Node.js/npm, Docker Compose và Python 3.11 trên máy chạy backend.
- Một tài khoản bạn đọc và một tài khoản quản trị. Với database mới, cấu hình
  Google OAuth và điền email của bạn vào `APP_BOOTSTRAP_ADMIN_EMAILS`. Đăng nhập
  Google qua `main-web` một lần để được cấp quyền admin. Xem mục 0 và 3 trong
  [RUN_GUIDE.md](RUN_GUIDE.md).
- PDF mẫu [Giáo trình Kiểm thử Phần mềm](backend/src/lms/samples/giao-trinh-kiem-thu-phan-mem.pdf)
  của Phạm Ngọc Hùng, Trương Anh Hoàng và Đặng Văn Hưng (tháng 5/2014).

---

## 1. Backend

### Môi trường Python

Chạy từ `backend/src/lms`. Spring Boot gọi Python trên máy để tạo preview và
chạy decoder V6. Docker tự cài môi trường riêng cho Page Matching.

**Windows (PowerShell)**

```powershell
py -3.11 -m venv .cache/v6-venv
& ./.cache/v6-venv/Scripts/python.exe -m pip install -r page-matching/v6/requirements.txt
& ./.cache/v6-venv/Scripts/python.exe page-matching/spread_v6_dev.py --help
```

**Linux / macOS**

```bash
python3.11 -m venv .cache/v6-venv
./.cache/v6-venv/bin/python -m pip install -r page-matching/v6/requirements.txt
./.cache/v6-venv/bin/python page-matching/spread_v6_dev.py --help
```

### Cấu hình `.env`

Sao chép [mẫu backend](backend/src/lms/.env.example) thành
`backend/src/lms/.env` nếu chưa có. Thêm hoặc cập nhật các dòng dưới đây.

```dotenv
APP_BOOK_PREVIEW_DIRECTORY=./.cache/leak-previews
APP_DEV_V6_PYTHON=./.cache/v6-venv/Scripts/python.exe
APP_DEV_V6_SCRIPT=page-matching/spread_v6_dev.py
APP_PAGE_MATCHING_URL=http://127.0.0.1:8092
PAGE_MATCHING_TOKEN=<token-local-tu-tao>
```

Trên Linux/macOS, dùng `APP_DEV_V6_PYTHON=./.cache/v6-venv/bin/python`.
Thay giá trị mẫu của `PAGE_MATCHING_TOKEN` bằng token local tự tạo. Compose
và Spring đọc cùng file, nên worker và backend dùng chung token. Với database
Compose mới, dùng tên database mặc định `lms`. Profile `dev` có khóa JWT
mặc định, hoặc bạn có thể đặt `JWT_SECRET` riêng dài ít nhất 32 byte.

### Các command để chạy Backend

Trong `backend/src/lms`, chạy `docker compose up -d postgres mailpit`, rồi
khởi động Spring để Flyway tạo bảng.

**Windows (PowerShell)**

```powershell
$env:SPRING_PROFILES_ACTIVE = 'dev'
.\mvnw.cmd spring-boot:run
```

**Linux / macOS**

```bash
SPRING_PROFILES_ACTIVE=dev ./mvnw spring-boot:run
```

Trong terminal khác cùng thư mục, chạy worker và lập chỉ mục PDF mẫu.
Cú pháp mount dưới đây dùng được trong Bash và PowerShell.

```bash
docker compose --profile page-matching up -d --build page-matching
docker compose --profile page-matching run --rm -v "${PWD}/samples:/input:ro" page-matching python index_pdf.py /input/giao-trinh-kiem-thu-phan-mem.pdf --name "Giáo trình Kiểm thử Phần mềm"
```

Lần đầu có thể mất thời gian để build worker và lập chỉ mục. Lệnh index in ra
mã tài liệu SHA-256 của PDF và có thể chạy lại với cùng tệp.

---

## 2. Frontend

Sao chép `.env.example` thành `.env` trong từng app nếu chưa có. Nếu muốn
đăng nhập bằng Google, dùng cùng Client ID trong backend (`GOOGLE_CLIENT_ID`)
và `main-web` (`VITE_GOOGLE_CLIENT_ID`). Chạy `npm ci` rồi `npm run dev`
trong từng thư mục, ở hai terminal riêng.

| App | Thư mục | Địa chỉ |
| --- | --- | --- |
| Bạn đọc | `frontend/main-web` | `http://localhost:5173` |
| Quản trị | `frontend/admin-web` | `http://localhost:5175/admin` |

---

## 3. Gắn sách mẫu và thử luồng đầy đủ

1. Trong **Quản lý sách**, tạo sách đang hoạt động có tiêu đề
   **Giáo trình Kiểm thử Phần mềm**. Mở trang chi tiết sách trên `main-web`
   và lấy UUID từ URL. Nếu đã có đầu sách thì dùng UUID của đầu sách đó.
2. Từ `backend/src/lms`, đặt bản sao PDF vào thư mục preview với tên
   `<bookId>.pdf`. Dùng đúng UUID ở bước trước.

   **Windows (PowerShell)**

   ```powershell
   $bookId = '<UUID-cua-sach>'
   New-Item -ItemType Directory -Force .cache/leak-previews | Out-Null
   Copy-Item samples/giao-trinh-kiem-thu-phan-mem.pdf ".cache/leak-previews/$bookId.pdf"
   ```

   **Linux / macOS**

   ```bash
   book_id='<UUID-cua-sach>'
   mkdir -p .cache/leak-previews
   cp samples/giao-trinh-kiem-thu-phan-mem.pdf ".cache/leak-previews/$book_id.pdf"
   ```

3. Tải lại trang sách trên `main-web`, mở **Đọc thử** và chờ trang PDF hiển thị.
   Chọn một trang có nhiều chữ, ví dụ trang PDF 22, rồi chụp vùng trang PDF.
4. Đăng nhập admin, mở **Kiểm tra leak** tại `http://localhost:5175/admin/logs`
   và tải ảnh lên. Với ảnh còn QR và QR đọc được, kết quả hiển thị phiên đã tạo.
5. Tạo bản sao ảnh, che vùng QR và giữ nguyên phần lớn nội dung của trang.
   Tải ảnh thứ hai lên để kiểm tra bước nhận diện trang và đối chiếu fingerprint
   V6. Nếu tín hiệu vượt ngưỡng, đối chiếu sách, số trang và mã phiên với lần
   thử đầu. Ảnh bị cắt nhiều hoặc mờ có thể cho kết quả không đủ bằng chứng.

---

## 4. Xử lý lỗi thường gặp

| Hiện tượng | Kiểm tra |
| --- | --- |
| Nút **Đọc thử** không mở PDF mẫu | Kiểm tra `APP_BOOK_PREVIEW_DIRECTORY`, UUID trong tên tệp và thư mục làm việc của backend. Khởi động lại backend nếu vừa sửa `.env`. |
| Preview báo lỗi Python | Chạy lại lệnh `spread_v6_dev.py --help` bằng đúng Python khai báo trong `.env`. |
| Không nhận diện được trang | Kiểm tra worker, token và chỉ mục của đúng PDF. Xem log bằng `docker compose --profile page-matching logs page-matching`. |
| Tìm thấy trang nhưng không có ứng viên V6 | Mở đúng trang trong preview của hệ thống local để tạo ảnh có watermark trước khi chụp. |

Giữ file `.env`, token và ảnh chụp phiên local trong môi trường thử nghiệm.
