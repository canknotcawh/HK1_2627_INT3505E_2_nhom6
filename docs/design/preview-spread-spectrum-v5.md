# Watermark preview DWT Spread Spectrum V5

## Bật và tắt phát hành

Đặt `APP_BOOK_PREVIEW_WATERMARK_MODE=SPREAD_SPECTRUM_V5` trong cấu hình backend
của môi trường kiểm thử. Cấp `APP_BOOK_PREVIEW_SPREAD_SPECTRUM_SECRET` riêng với
ít nhất 32 byte UTF-8 và đặt `APP_BOOK_PREVIEW_SPREAD_SPECTRUM_KEY_ID`.
Sau khi khởi động lại, mở một phiên đọc thử mới để nhận preview V5 kèm QR.

Để tắt phát hành V5, đặt mode thành `QR_ONLY` rồi khởi động lại backend.
Giữ khóa đã dùng cho các phiên phát hành. Khi xoay khóa, đổi cả khóa và key ID,
đồng thời đưa khóa trước vào `APP_BOOK_PREVIEW_SPREAD_SPECTRUM_RETAINED_KEYS`
theo dạng `key-id=secret`, phân cách các cặp bằng dấu phẩy. Dùng key ID mới cho
mỗi khóa mới. Phiên đang mở sử dụng cấu hình đã ghi khi tạo phiên.

Nhật ký ghi `qr-v2+DWT_SPREAD_SPECTRUM:V5` và
`V5:haar128-y-l2-1024-1:<key-id>` trong các cột phiên bản hiện có.

## Quy ước nhúng

- Lưới 128 × 128 bắt đầu tại góc trên trái của raster PDFBox. Tọa độ block bắt
  đầu từ 0, số trang bắt đầu từ 1. Haar trực chuẩn chạy theo hàng rồi theo cột,
  với mức thứ hai trên góc thấp–thấp của mức thứ nhất. `HL` là cao theo trục x,
  `LH` là cao theo trục y. Các block biên phản xạ có lặp pixel biên.
- Cường độ sáng là `(299R + 587G + 114B) / 1000`. Vùng xám trung tính gần đen
  hoặc trắng có lân cận 3 × 3 trung tính và chênh tối đa 16 được đưa vào
  khoảng 8–247. Sau IDWT, cộng delta Y đã làm tròn vào cả ba kênh và clip về
  0–255. Canonical lưu trữ vẫn là raster PDFBox ban đầu.
- Mỗi subband `HL1`, `LH1`, `HL2`, `LH2` có 256 slot, duyệt từ trái sang phải
  và từ trên xuống trong lưới 16 × 16 của subband. Mỗi slot lấy hệ số có alpha
  cao nhất. Thứ tự xét bắt đầu từ offset do HMAC sinh với miền `positions`
  và Session ID rỗng. Vùng hỗ trợ chạm padding hoặc vùng QR bị loại.
  Slot bị loại giữ nguyên index để tái tạo vector.
- Với vùng hỗ trợ 2 × 2 hoặc 4 × 4, mức kết cấu là `0.8 + rangeY / 100` khi
  khoảng Y không quá 50 và `0.35` khi vượt 50. Beta theo mức là 3 và 6.
  Giới hạn trên theo mức là 5 và 9. Khoảng nhúng `h` là giá trị nhỏ nhất của
  `min(channel, 255 - channel)` trong vùng hỗ trợ. Alpha là giá trị nhỏ hơn
  giữa `clip(beta × texture, 0.55, maxAlpha)` và
  `h × supportWidth / (4 × 3.5)`. Bỏ hệ số nếu alpha nhỏ hơn 0.55.
- Seed HMAC-SHA256 nhận lần lượt miền `fingerprint`, phiên bản thuật toán
  `V5`, cấu hình `haar128-y-l2-1024-1`, UUID sách dạng chuỗi, SHA-256 master
  và Session ID. Mỗi chuỗi UTF-8 có tiền tố độ dài 32 bit big-endian.
  Tiếp theo là trang, hàng block và cột block, mỗi trường 32 bit big-endian.
  Dùng toàn bộ seed làm khóa HMAC cho bộ đếm 64 bit big-endian bắt đầu từ 0.
  Mỗi đầu ra HMAC cung cấp bốn từ 64 bit. Lấy 53 bit cao, cộng 0.5 rồi nhân
  với 2⁻⁵³ để dùng Box–Muller cùng `StrictMath`.
- Kiểm tra phát hành dùng cosine theo block giữa vector đã nhúng và residual
  chia alpha. Trọng số là số hệ số hợp lệ. Cần ít nhất 32 hệ số mỗi block,
  2 block và 256 hệ số mỗi trang với cosine trung bình từ 0.70. Chạy kiểm
  tra trên raster sau IDWT và trên PNG cuối sau QR. Giới hạn clipping lúc
  nhúng là 0.1% số pixel. Đây là ngưỡng kiểm tra encoder. Ngưỡng và trọng số
  cho ảnh nghi vấn sẽ được kiểm thử ở đợt decoder.

## Kiểm thử trên PDF thật

Chạy từ `backend/src/lms` với JDK 25. Thư mục PDF chứa hai tệp
`58869ca5-a37f-44f3-8938-678730ccd876.pdf` và
`08c4cc3c-e761-4800-aa24-cfe8eb04f287.pdf`.

```powershell
$env:V5_TEST_PDF_DIRECTORY = (Resolve-Path '../../../.cache/lms-dev/previews').Path
.\mvnw.cmd -o verify
```

| Giáo trình | Trang | Cosine sau QR | PSNR trước / sau QR (dB) | SSIM Y trước / sau QR |
| --- | ---: | ---: | ---: | ---: |
| Kiểm thử phần mềm | 1 | 0.9180 | 30.12 / 29.84 | 0.9965 / 0.9964 |
| Kiểm thử phần mềm | 170 | 0.9200 | 30.54 / 30.25 | 0.9941 / 0.9941 |
| Kiểm thử phần mềm | 340 | 0.9194 | 30.07 / 29.79 | 0.9964 / 0.9963 |
| Software Engineering | 1 | 0.9708 | 48.77 / 47.01 | 0.9971 / 0.9970 |
| Software Engineering | 15 | 0.9199 | 30.33 / 30.08 | 0.9955 / 0.9954 |
| Software Engineering | 30 | 0.8407 | 32.92 / 32.66 | 0.9954 / 0.9954 |

Clipping lúc nhúng là 0% trên sáu trang trên. Hai phiên đọc trên mỗi sách
đã tải trang 1 qua giao diện người đọc và có bản ghi phát hành V5 trong
PostgreSQL của môi trường local.

Trang 1 và 30 của Software Engineering cần raster đối chứng để đọc đủ hai dấu QR.
Kết quả đo cosine trong bảng dùng tín hiệu spread spectrum trên PNG gốc.

Ảnh screenshot và ảnh điện thoại dùng cho kiểm thử decoder sẽ lấy từ
`images-testcase` sau khi nhận ảnh mới có nhãn.

## Phân tích ảnh trong tab Dev

Tab Dev gửi PNG hoặc JPEG trực tiếp đến
`POST /api/v1/admin/page-matching/analyze`. Tuyến này yêu cầu quyền admin.
QR được xác thực trước bằng ít nhất hai vị trí độc lập, cùng Session ID và khớp
nhật ký phát hành. Kết quả QR trả mã phiên và danh sách dấu QR xác thực.

Khi QR chưa đủ căn cứ, worker xác minh trang và đưa ảnh về đúng raster PDFBox
dùng khi phát hành. Worker dùng homography để warp trực tiếp từ ảnh đầu vào.
Mask chỉ đánh dấu pixel có đủ dữ liệu sau nội suy. Decoder loại vùng có dấu
hiệu che khuất do bão hòa, sau đó xét đầy đủ vùng hỗ trợ Haar 2 × 2 hoặc 4 × 4
của từng hệ số. Layout, alpha, thứ tự slot và khóa được lấy theo nhật ký.

- Nhánh gốc có trọng số 1. Các nhánh `notch`, `color`, `gamma`, `contrast`,
  `wiener`, `median` và `deblock` dùng trọng số lần lượt
  0.06, 0.08, 0.08, 0.08, 0.05, 0.04 và 0.06. Mỗi nhánh xử lý ảnh căn chỉnh và
  canonical đối chứng cùng mask. `notch` và `wiener` chia sẻ tham số lọc do
  ảnh nghi vấn cung cấp và bỏ qua vùng crop có lỗ mask trong hình chữ nhật bao.
- Điểm mỗi block là cosine có dấu giữa vector đối chứng và residual chia
  alpha. Trọng số block là số hệ số hợp lệ nhân với chất lượng đo từ sai lệch
  độ sáng sau hiệu chỉnh, tương quan độ sắc nét và tỷ lệ bão hòa. Điểm mỗi nhánh
  được lấy trung bình có trọng số theo block. Khi gộp các nhánh, nhân trọng số
  nhánh với tổng trọng số block của nhánh. Điểm từng block và nhánh có trong
  log `DEBUG` của `SpreadSpectrumCorrelation`.
- Mặc định cần ít nhất 48 hệ số mỗi block, 4 block và 512 hệ số duy nhất mỗi
  ảnh. Sai số chiếu lại trung vị tối đa 2.5 px trong raster chỉ mục của worker,
  với tỷ lệ inlier tối thiểu 0.45.

D8 dùng cùng scorer D7 cho ứng viên và 1.000 fingerprint đối chứng mỗi nhóm.
Mỗi nhóm dùng hệ số đã trích xuất, layout, alpha và mask của chính nhóm đó.
HMAC-SHA256 dùng domain `NULL_V5` và bộ đếm mẫu. Khi đã có chuỗi điểm đối chứng,
decoder tính trung bình mẫu, độ lệch chuẩn mẫu và Z-score cho từng ứng viên.

- Empirical p-value đếm các điểm đối chứng lớn hơn hoặc bằng điểm ứng viên
  với hiệu chỉnh cộng một. Độ phân giải mặc định là 1/1001.
- Normal p-value là ước lượng một phía theo giả định chuẩn. Adjusted p-value
  dùng Bonferroni trên tổng số ứng viên của yêu cầu. API kèm log tự nhiên của
  hai giá trị để hiển thị và so sánh ở vùng đuôi rất nhỏ. Các p-value mô tả
  điểm dưới giả thuyết đối chứng.
- Xác nhận yêu cầu Z Top 1 ≥ 6.0, Z-margin ≥ 3.0, adjusted p-value ≤ 1e-6,
  căn chỉnh đạt, bằng chứng đủ, nhật ký hợp lệ và hồ sơ phê duyệt. Với một
  ứng viên, Z-margin là `N/A` và cần hồ sơ phê duyệt riêng. Điểm hòa, nhóm
  khác cấu hình, thiếu điểm hoặc phân phối đối chứng suy biến đều trả
  `INSUFFICIENT_EVIDENCE`.
- Cả hai hồ sơ phê duyệt mặc định trống. Sau khi phê duyệt, cấu hình danh
  sách `validationScope` từ API qua
  `APP_BOOK_PREVIEW_TRACE_NULL_MODEL_APPROVALS` và
  `APP_BOOK_PREVIEW_TRACE_SINGLE_CANDIDATE_APPROVALS`. Phân cách các scope
  bằng dấu phẩy. Scope gồm phiên bản thuật toán, cấu hình nhúng, phiên bản
  kiểm định, số mẫu và các ngưỡng quyết định.
- Lỗi worker, thiếu khóa và vượt giới hạn 64 ứng viên trả lỗi xử lý. Yêu
  cầu V5 hết thời gian trả HTTP 504. Mỗi yêu cầu dùng đủ số mẫu được cấu hình
  để xét xác nhận.

Chạy worker đã cập nhật từ `backend/src/lms` bằng
`docker compose --profile page-matching up -d --build page-matching`.
Khi tắt phát hành V5, giữ các khóa để truy vết ảnh V5 cũ trong thời hạn
nhật ký 30 ngày. Preview lịch sử phát hành chỉ với QIM sẽ mất khả năng truy
vết qua watermark. Preview lịch sử có QR vẫn đi qua luồng xác thực QR.

Các ngưỡng chất lượng và trọng số nhánh là thiết lập ban đầu. Chỉ đo độ bền
và hiệu chỉnh sau khi có ảnh chụp mới và nhãn đối chứng.
