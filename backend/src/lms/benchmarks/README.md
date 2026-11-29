# Benchmark decoder V5 trên ảnh chụp thật

Chạy từ thư mục gốc của repo bằng PowerShell 7.4+ và JDK 25.
PostgreSQL local `lms_web_dev` và worker page matching phải đang chạy.
Giữ cấu hình khóa V5, dữ liệu canonical và nhật ký phát hành gốc của bộ ảnh.

```powershell
pwsh -NoProfile -File backend/src/lms/benchmarks/run-v5-benchmark.ps1
```

Dùng `-DatabasePort` để đổi cổng PostgreSQL và `-OutputDirectory` để đổi nơi
lưu báo cáo. Mặc định, các báo cáo nằm trong
`.cache/lms-dev/v5-capture-benchmark/`.
Dùng `-Kind phone` hoặc `-Kind screenshot` để chạy riêng một nhóm ảnh. Chọn
thư mục đầu ra riêng khi cần giữ lại kết quả từ nhiều lượt chạy.

## Bộ ảnh và cách đọc kết quả

- [Manifest](v5-benchmark.csv) tham chiếu 18 ảnh trong `images-testcase`.
  Mã kỳ vọng của 17 ảnh dương tính là `a9c9aaa1c717`. Screenshot `155253`
  được đo riêng với kỳ vọng chưa đủ căn cứ. Cột trang để trống khi chưa có
  nhãn độc lập, và dùng dấu `|` cho nhiều trang hợp lệ.
- Mỗi ảnh chạy tuần tự qua `QR_ONLY`, `V5_ONLY` và `END_TO_END`.
  `END_TO_END` gọi cùng controller và decoder như tab Dev bên trong JVM.
  Thời gian đo bao gồm các lượt gọi worker, truy vấn nhật ký và xử lý ảnh.
- `details.csv` ghi kết quả từng ảnh và chế độ. Các ô Top 2 hoặc margin trống
  tương ứng với giá trị không áp dụng. `summary.md` tổng hợp theo loại ảnh,
  kèm p50/p95 và kết quả trên những trang có ít nhất hai ứng viên.
  `responses/` giữ các JSON trả về từ decoder V5 và toàn luồng để đối chiếu
  với giao diện.
- Tab Dev hiển thị ngưỡng V5 và ứng viên đầu bảng kể cả khi kết luận
  **Không đạt**. Tên người đọc được tra qua nhật ký theo Session ID của ứng viên.
- Benchmark truy vấn PostgreSQL ở chế độ chỉ đọc. Ca xác nhận nhầm mã,
  xác nhận ảnh ít bằng chứng, lỗi kỹ thuật hoặc tập ứng viên thay đổi
  trong khi đo sẽ làm Maven trả mã lỗi sau khi ghi báo cáo.

Bộ ảnh này kiểm tra một phiên phát hành của một giáo trình. Cần đối chứng
âm tính có nhãn riêng để ước lượng false-positive rate.
