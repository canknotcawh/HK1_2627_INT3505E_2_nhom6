# Hướng Dẫn Kiểm Tra Leak Với Watermark V6

Hướng dẫn chạy LMS local, mở sách mẫu trên giao diện bạn đọc và truy vết ảnh
chụp bằng trang **Truy vết rò rỉ** của quản trị viên.

---

## 0. Chuẩn bị

- Java 25, Node.js/npm, Docker Compose và Python 3.12 trên máy chạy backend.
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
py -3.12 -m venv .cache/v6-venv
& ./.cache/v6-venv/Scripts/python.exe -m pip install -r page-matching/v6/requirements.txt
& ./.cache/v6-venv/Scripts/python.exe page-matching/spread_v6_dev.py --help
```

**Linux / macOS**

```bash
python3.12 -m venv .cache/v6-venv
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
4. Đăng nhập admin, mở **Truy vết rò rỉ** tại `http://localhost:5175/admin/logs`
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

---

## 5. Điều tra rò rỉ: liên kết leak với canary và xếp hạng nghi vấn

### 5.1 Luồng điều tra

1. **Có ảnh rò:** vào **Truy vết rò rỉ** (`/admin/logs`), tải ảnh lên. Hệ thống đọc QR, nếu không được thì chấm
   fingerprint V6. Ảnh chỉ còn mã `CNR-xxxxxx` (bản PDF đầy đủ, Google Books) thì tra ở ô **Tra mã CNR trên ảnh**.
2. **Xếp hạng nghi vấn:** mỗi kết quả truy vết có ô **Xếp hạng nghi vấn** cho đúng cuốn sách đó (mặc định 30 ngày,
   top 10; giới hạn 5 lần/phút/admin). Nhập thêm **Trang trong ảnh** và **Thời điểm chụp ảnh** nếu biết để hệ thống
   kiểm tra ai đã xem đúng trang và đọc gần lúc chụp; để trống thì hai bằng chứng này không được tính. Với mã CNR, bấm **Xếp hạng nghi vấn** ở token tìm được.
3. **Hành động từ bảng:** mỗi dòng có **Xem trên Canary** (mở danh sách người đọc × sách đã lọc sẵn), **Hồ sơ**, và
   **Thu hồi token** (mọi token đang hoạt động của người đó cho sách này).
4. **Xem lại:** mục **Lịch sử xếp hạng nghi vấn** ở cùng trang liệt kê mọi lần đã chạy; mở lại kết quả không tốn
   lượt gọi AI (xem 5.4).

| Ảnh cho biết | Bảng xếp hạng |
| --- | --- |
| Phiên gắn canary token (QR, V6 đã xác nhận, mã CNR) | Người đọc của token được nhãn **Khớp canary**, cộng bằng chứng +40 và liệt kê đầu bảng; mọi người vẫn có điểm Re(w) trung thực. Người khác điểm cao hơn thì hai bên bị gắn cờ (xem 5.3) |
| Phiên đọc thử không gắn canary token | Không ai được đánh dấu; xếp người đọc của sách theo Re(w) |
| Chỉ biết sách (V6 chưa đủ ngưỡng, ảnh bị cắt) | Xếp mọi người đọc sách theo Re(w) |

Token đọc được trên ảnh không rời LMS: backend tra ra người đọc rồi chỉ gửi id người đó sang `ai-leak-predictor`.

### 5.2 Công thức

Mỗi người là một hồ sơ bằng chứng; điểm là tổng các bằng chứng. Mã canary khớp là một bằng chứng (+40, mặc định, đổi qua `CANARY_MATCH_POINTS`), không phải kết luận. Khi ảnh không có mã thì bằng chứng này vắng cả ở tử số lẫn mẫu số.

`Re(w) = Σ min(số lần, trần) × hệ số` cộng điểm ngữ cảnh, quy về thang 0–100:
`điểm = Re(w) / Re_max × 100`, với `Re_max` là tổng `hệ số × trần` của mọi nhóm cộng mọi điểm ngữ cảnh đang áp dụng (mặc định
69 + 3 = 72, thành 112 khi ảnh có mã canary). Trần tính trên toàn bộ khoảng thời gian của mỗi người; hai sự kiện cùng loại cách nhau dưới 2 giây
tính là một. Hệ số và trần mặc định nằm trong `ai-leak-predictor`, đổi được qua `ACTION_WEIGHTS`/`ACTION_CAPS` (JSON)
trong `.env` của service. Bảng kết quả hiện từng khoản điểm của mỗi người.

| Hành động | Nhóm | Hệ số | Trần số lần |
| --- | --- | --- | --- |
| Sửa hoặc gỡ lớp mã hiển thị (`WATERMARK_TAMPERED`) | `watermark-tamper` | 8 | 2 |
| PrtSc, Snipping Tool (Win+Shift kèm mất focus) | `screenshot` | 5 | 3 |
| Mở DevTools (`DEVTOOLS_DETECTED`) | `devtools` | 4 | 2 |
| In (Ctrl+P, `beforeprint`) | `print` | 3 | 2 |
| Sao chép (Ctrl+C) | `copy` | 2 | 3 |
| Chọn tất cả (Ctrl+A) | `select-all` | 2 | 3 |
| Lưu trang, xem nguồn (Ctrl+S/U) | `save` | 2 | 2 |
| F12, Ctrl+Shift+I/J/C | `devtools-shortcut` | 1 | 3 |
| Chuột phải | `right-click` | 1 | 3 |
| Rời cửa sổ (`PREVIEW_FOCUS_LOST`) | `blur` | 0,5 | 4 |

Không tính: chỉ giữ Win+Shift mà không mất focus; lần rời cửa sổ cách lần chụp màn hình không quá 5 giây (đã được
giải thích bởi lần chụp đó).

| Điểm ngữ cảnh | Điểm | Trạng thái |
| --- | --- | --- |
| Mã trên ảnh khớp phiên đọc (canary) | +40 | Đã tính, chỉ khi ảnh có mã |
| Từ 3 IP khác nhau trở lên | +3 | Đã tính (IP từ mọi sự kiện đọc và `security_event_log`) |
| Đã xem đúng trang xuất hiện trong ảnh rò | +10 | Tính khi admin nhập **Trang trong ảnh** (ô tự điền khi truy vết ra trang) và có dữ liệu xem trang |
| Đọc gần thời điểm ảnh rò | +3 | Tính khi admin nhập **Thời điểm chụp ảnh**: có hoạt động đọc trong 60 phút trước đến 5 phút sau |
| Đọc dồn nhiều trang trong thời gian rất ngắn | +3 | Tính khi có dữ liệu xem trang: từ 10 trang khác nhau trong 60 giây |

Ba dòng cuối chỉ tính khi đủ dữ liệu đầu vào; thiếu thì bằng chứng đó vắng cả ở tử số lẫn mẫu số của `Re_max` và hiện ở
banner kèm lý do. Dữ liệu xem trang đến từ sự kiện `PAGE_VIEW` của bản đọc PDF (`canary_reading_event`, chi tiết
`p:3,4,5`, gom 3 giây một lần) và từ `book_preview_distribution` của bản đọc thử. Đổi điểm và ngưỡng qua
`VIEWED_PAGE_POINTS`, `NEAR_CAPTURE_POINTS`, `NEAR_CAPTURE_MINUTES`, `DENSE_PAGING_POINTS`, `DENSE_PAGING_PAGES`,
`DENSE_PAGING_SECONDS` trong `.env` của service.

Mức rủi ro theo điểm: dưới 10 là thấp, từ 10 trung bình, từ 25 cao, từ 50 rất cao. Người đọc không có hành vi đáng
ngờ vẫn có trong bảng với 0 điểm, xếp cuối. Cùng điểm thì xếp theo điểm phiên cao nhất, rồi số phiên đáng ngờ.

Nguồn sự kiện: `canary_reading_event` (bỏ các dòng sao chép từ `security_event_log`), `security_event_log`, và
`book_preview_event` của phiên đọc thử không gắn canary token. Mỗi hành vi chỉ được đếm một lần.

### 5.3 Vai trò của AI

Thứ tự: người khớp canary đứng trước, sau đó theo điểm giảm dần. Điểm của mọi người vẫn trung thực, nên khi một người
không khớp canary có điểm cao hơn người khớp canary thì hệ thống gắn cờ cả hai bên và đặt banner đầu kết quả:
**Nhất quán** (người khớp cũng điểm cao nhất), **Cần xem lại** (người khác cao hơn, chênh dưới 10 điểm) hoặc
**Mâu thuẫn** (chênh từ 10 điểm, đổi qua `CONFLICT_SCORE_MARGIN`). Cờ chỉ để admin xem kỹ, không đổi thứ hạng.

Gemini đối chiếu hồ sơ bằng chứng đã ẩn danh của mọi người (kể cả người khớp canary), chỉ dẫn không tính lại và không
đổi thứ tự. Với mỗi người, nó trả mức rủi ro, độ tin cậy, tổ hợp hành vi, lý do, và bốn danh sách ngắn: **ủng hộ nghi
vấn**, **còn thiếu**, **mâu thuẫn**, **nên kiểm tra**. Hệ thống chỉ thấy hành vi trong trình duyệt, nên hành vi sạch không
chứng minh vô tội (có thể chụp bằng thiết bị khác); AI được dặn không kết luận như vậy. Các bằng chứng chưa có dữ liệu
(đã xem đúng trang, đọc gần thời điểm ảnh, đọc dồn trang) khi thiếu đầu vào hoặc dữ liệu hiện ở banner dưới dạng "chưa nhìn thấy" kèm lý do, không được tính.
Bảng đặt nhận định này cạnh điểm:

- Dòng tô vàng **AI cho cao hơn điểm**: AI đánh giá rủi ro cao hơn mức theo điểm. Đây là ca nên xem kỹ.
- **Tin cậy** là AI tự đánh giá, chưa hiệu chuẩn, không phải xác suất người đó làm rò rỉ.
- Không có ai trong phạm vi, hoặc mọi người đều 0 điểm: không gọi Gemini.

Dữ liệu gửi sang Gemini dùng mã ẩn danh (`U1`, `S1`, `IP-A`), không gửi email, họ tên hay IP thật.

### 5.4 Lịch sử điều tra

Mỗi lần xếp hạng thành công được LMS lưu vào bảng `leak_investigation` (Flyway V25): người chạy, sách, token khớp
trực tiếp, khoảng thời gian, model, người đứng đầu và nguyên kết quả. API:
`GET /api/v1/admin/leak-investigations?page=&bookId=` và `GET /api/v1/admin/leak-investigations/{id}`.
Bảng trong lịch sử chỉ để xem, không có nút thu hồi token.

### 5.5 Lưu ý

- Kết quả là manh mối điều tra, không phải bằng chứng: người đọc bình thường cũng có thể bấm PrtSc.
- Hành vi trong khung Google Books (khác origin) không bắt được; chỉ bắt các sự kiện ngoài khung.
- Cần cả `ai-leak-predictor` đang chạy (xem `RUN_GUIDE.md` mục 6); xem lịch sử thì không cần.
