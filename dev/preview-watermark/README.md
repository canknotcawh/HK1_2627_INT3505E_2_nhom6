# Watermark và truy vết bản đọc thử

## Cấu hình backend

Đặt PDF do thư viện quản lý vào `APP_BOOK_PREVIEW_DIRECTORY` với tên `<bookId>.pdf`.
Công bố phiên bản PDF mới bằng cách thay tệp nguyên tử trên cùng filesystem.
Backend giữ bản Master theo SHA-256 khi mở phiên. Nó dùng PDFBox để áp dụng hướng
trang từ PDF, render RGB ở cạnh dài 1600 px như trình đọc hiện tại rồi lưu PNG
Canonical không có watermark hoặc metadata nguồn. Không có bước thu nhỏ thêm.
Migration V14 ghi kích thước, SHA-256, phiên bản render và đường dẫn Canonical.

- `APP_BOOK_PREVIEW_DWT_SECRET` nhận khóa ngẫu nhiên riêng tối thiểu 32 byte UTF-8.
  Có thể tạo bằng `openssl rand -base64 48` và lưu trong cấu hình bí mật của backend.
- `APP_BOOK_PREVIEW_WATERMARK_MODE` nhận `HYBRID`, `QR_ONLY` hoặc `DWT_ONLY`.
  Để trống sẽ chọn `HYBRID` nếu có khóa DWT và `QR_ONLY` cho cài đặt cũ chưa có khóa.
  Chọn rõ `HYBRID` hoặc `DWT_ONLY` mà thiếu khóa làm cấu hình khởi động thất bại.
- `APP_BOOK_PREVIEW_DWT_KEY_ID` mặc định là `v1`. Đặt ID mới khi đổi khóa. ID cấu
  hình được lưu cùng bản phân phối. Khi cần điều tra ảnh cũ, chạy bộ giải mã với
  khóa tương ứng từ nơi lưu bí mật. Backend hiện nạp một khóa DWT mỗi lần chạy.
- `APP_BOOK_PREVIEW_STORAGE_DIRECTORY` mặc định là `./private/preview-forensics`.
  Trên môi trường triển khai, trỏ đến volume riêng bền vững, cấp quyền đọc/ghi cho
  tiến trình backend và dùng cùng một volume cho các instance chia sẻ cơ sở dữ liệu.
  Lưu Master, Canonical và ảnh nghi vấn ở đây. Phiên và ảnh nghi vấn có thời hạn 30
  ngày. Master và Canonical được giữ theo nội dung để phục vụ đối chứng các phiên bản.

### Tham số DWT v2

| Thành phần | Cấu hình |
| --- | --- |
| Wavelet | Haar cấp 2, chi tiết ngang HL trên kênh xanh lá, hỗ trợ 4×4 px |
| QIM | Hai lớp chỉ số chẵn/lẻ, bước 100 theo tổng 8 pixel bên trái trừ 8 pixel bên phải |
| Vùng | 128×128 px, gốc (0,0), mỗi vùng đầy đủ mang vị trí riêng |
| Đồng bộ | Pilot 24 bit, chấp nhận tối đa 2 bit sai trước khi chạy ECC |
| Dữ liệu | 6 byte fingerprint, 4 byte số trang big-endian, 1 byte hàng, 1 byte cột |
| Xác thực | HMAC-SHA256 cắt 6 byte để kiểm tra payload; layout xáo trộn bằng HMAC với nhãn riêng |
| ECC | 12 byte Reed–Solomon trên GF(256), sửa tối đa 6 codeword byte mỗi vùng |

Backend nhúng DWT rồi nhúng QR 1% và kiểm tra ảnh kết quả. QR mới có dạng
`LMS:<fingerprint>:<trang>:<hàng>:<cột>`. Cả hai lớp đánh số hàng, cột và
trang từ 1. Backend tiếp tục đọc QR cũ và DWT v1.
Khi bắt buộc một lớp mà kiểm tra thất bại, yêu cầu trang trả lỗi. Bộ nhớ đệm 8 MiB
dùng fingerprint, trang, ID Canonical và cấu hình làm khóa. Phiên được xác thực
trước khi tra cache, ảnh đệm hết hạn cùng phiên, và HTTP trả `Cache-Control: no-store`.
Khóa truy cập đọc thử chỉ được lưu dạng hash. ID phiên trong dữ liệu truy vết là
fingerprint 12 ký tự, cũng là khóa ngoại của bản phân phối.

## Phân tích ảnh trong admin

Tại `/admin/logs`, chọn tệp hoặc dán ảnh nghi vấn để phân tích ngay. Kết quả
hiển thị mã phiên và số trang khớp. Chọn **Hiển thị** để đánh dấu mã
đã đọc trên ảnh nghi vấn. Với mã mang vị trí, backend dùng hàng, cột và kích
thước trang đã phân phối để trả chính xác hình vuông trên **Bản gốc**. Giao diện
vẽ một khung ngoài bao các vùng mã còn thấy trong crop, kể cả phần ô ở mép,
khi xác định được vị trí crop trên Bản gốc. Mã cũ có thể dùng căn chỉnh ảnh
khi tìm được kết quả rõ ràng. Kết quả xung đột cần đối chứng thủ công.
Backend đọc các QR trên toàn bộ ảnh trước, rồi chạy DWT nếu có khóa. Hai lớp
cùng mã thì trả `MATCH`. Khi QR cho biết vị trí và tỷ lệ của ảnh chụp màn hình,
backend đối chiếu với Bản gốc, đưa ảnh về gần tỷ lệ gốc để đọc DWT và khoanh
các vùng theo cấu hình nhúng của bản phân phối.

`POST /api/v1/admin/book-preview-logs/analyze-image` nhận body PNG hoặc JPEG tùy
theo `Content-Type`. Có thể gửi thêm hai query parameter `referenceFingerprint`
và `referencePage` để chỉ định ảnh đối chứng. Phản hồi chứa `analysisId`, `dwtStatus`, trạng
thái `MATCH`, `QR_ONLY`, `DWT_ONLY`, `CONFLICT` hoặc `NOT_DETECTED`, token mỗi lớp, các
rect pixel, thông tin phiên/bản phân phối nếu xác minh được và tọa độ căn chỉnh nếu có.
Mỗi vùng có thể có `cell` (hàng và cột trong payload) và `original` (hình vuông
tính bằng pixel trên Bản gốc sau đối chiếu với bản phân phối).
Endpoint cũ `/lookup-image` vẫn nhận PNG. Admin có thể gọi nó từ nút **Tra dấu
nhận diện cũ** khi phân tích mới trả `NOT_DETECTED`.

## Benchmark tái lập

Từ thư mục gốc, chạy với Java 25 và Python 3.10 trở lên.

```powershell
python dev/preview-watermark/run-benchmark.py
python -m pip install playwright
python -m playwright install chromium
python dev/preview-watermark/run-benchmark.py --browser
```

Có thể dùng `--browser --channel msedge` nếu máy đã có Microsoft Edge. Kết quả
nằm trong `backend/src/lms/target/preview-benchmark/report.md`. Để đo ảnh chụp
điện thoại thật, hiển thị các PNG nhúng được tạo trong thư mục đó và chụp bằng
thiết bị. Đặt JPEG vào một thư mục riêng với tên như `text-HYBRID.jpg`,
`illustrated-QR_ONLY.jpg` hoặc `scan-DWT_ONLY.jpg` rồi chạy với
`--phone-directory <thư-mục>`. Mẫu thiếu được bỏ khỏi mẫu số.

Xem [báo cáo benchmark](BENCHMARK.md) để biết số liệu theo từng biến đổi.
Vùng 128×128 và bước QIM 100 được chọn sau thử nghiệm. Trong bộ mẫu này, vùng
512×512 không còn nguyên sau crop lệch 25%, còn bước 100 khôi phục 2/3 JPEG Q90
ở chế độ DWT_ONLY.
Đồng bộ hiện tại tìm tịnh tiến nguyên pixel. Crop cần giữ đủ một vùng DWT,
và việc căn chỉnh Canonical còn phụ thuộc nội dung đủ phân biệt giữa các vị trí.
Xoay, đổi tỷ lệ, phối cảnh và nén JPEG làm suy giảm tín hiệu DWT. Chưa có bộ ảnh
chụp điện thoại thật hoặc corpus tài liệu production. Số vùng và số codeword
được sửa là số đo của decoder, không phải xác suất quy trách nhiệm.

## Công cụ QR dòng lệnh

Trong các chế độ có QR, backend nhúng QR với độ trong suốt 99% trên nhiều vùng
của mỗi trang. Các QR cùng mang mã tra cứu và số trang, với hàng và cột riêng
cho từng vùng, ví dụ `LMS:B8BF0613A605:27:2:3`.
Backend lấy 12 ký tự hex đầu của SHA-256 trên chuỗi UTF-8
`lms-preview-v1|userId|bookId|sessionNonce`. Repo hiện quản lý bản đọc thử theo sách,
nên dùng `bookId`. Với khách, `userId` trong chuỗi là `null`. `sessionNonce` là giá trị
ngẫu nhiên riêng cho mỗi lần mở phiên. PostgreSQL dùng mã tra cứu làm khóa chính.

## Chạy công cụ

Từ thư mục gốc của repo, dùng Python 3.10 trở lên để cài thư viện và chạy script.

```powershell
python -m pip install numpy opencv-python-headless
python dev/preview-watermark/decode.py "C:/duong-dan/anh-chup.png"
python dev/preview-watermark/decode.py "C:/duong-dan/anh-chup.png" --show-page
```

Script in ra mã 12 ký tự khi đọc được đúng một mã. Dán kết quả vào ô **Mã phiên**
trong **Nhật ký đọc thử** (`/admin/logs`) để xem sách, thời điểm mở phiên và tài khoản
nếu người đọc đã đăng nhập. Dùng `--show-page` để in thêm số trang nếu ảnh mang QR mới.
Admin cũng thấy số trang khi tra trực tiếp từ ảnh. Đây là số trang trong bản đọc thử PDF,
tính từ 1. Trang tra cứu yêu cầu quyền admin.

## Các bước xử lý ảnh

1. OpenCV đọc ảnh màu theo thứ tự BGR. NumPy đổi các giá trị kênh sang `int16` để
   phép trừ giữ được cả giá trị âm.
2. Tính `B - R` cho từng pixel. Giá trị dương thành màu đen, phần còn lại
   thành màu trắng. Mặt nạ này làm nổi các ô QR vốn chỉ khác nhẹ về màu.
3. Thêm viền trắng và dùng `QRCodeDetector.detectAndDecodeMulti` để đọc các QR.
   Nếu chưa đọc được mã LMS, thử bộ đọc một QR rồi thử lại trên mặt nạ phóng 2×.
4. Giữ payload có dạng `LMS:` theo sau bởi 12 ký tự hex, số trang và vị trí nếu có.
   Gộp các bản sao của cùng mã phiên và sắp xếp số trang đọc được. Nếu nhận ra nhiều
   mã phiên khác nhau, script báo lỗi và trả mã thoát `2`.

Ưu tiên ảnh chụp PNG còn màu. Ảnh cắt cần giữ đủ ô QR để bộ đọc nhận diện và sửa lỗi.
Chuyển sang ảnh xám, nén mạnh hoặc thu nhỏ quá mức có thể làm mất tín hiệu.
Script báo lỗi và trả mã thoát `1` khi không đọc được mã.
