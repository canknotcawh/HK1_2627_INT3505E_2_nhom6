# Khôi phục mã phiên từ ảnh chụp bản đọc thử

Backend lặp lại cùng một QR trên nhiều vùng của mỗi trang với độ trong suốt 99%.
QR mang mã tra cứu và số trang trong bản đọc thử, ví dụ `LMS:B8BF0613A605:27`.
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
4. Giữ payload có dạng `LMS:` theo sau bởi 12 ký tự hex và số trang nếu có.
   Gộp các bản sao của cùng mã phiên và sắp xếp số trang đọc được. Nếu nhận ra nhiều
   mã phiên khác nhau, script báo lỗi và trả mã thoát `2`.

Ưu tiên ảnh chụp PNG còn màu. Ảnh cắt cần giữ đủ ô QR để bộ đọc nhận diện và sửa lỗi.
Chuyển sang ảnh xám, nén mạnh hoặc thu nhỏ quá mức có thể làm mất tín hiệu.
Script báo lỗi và trả mã thoát `1` khi không đọc được mã.
