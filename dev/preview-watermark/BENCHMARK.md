# Benchmark watermark QR + DWT

Bộ mẫu cố định gồm ba trang tổng hợp 960x1184 (văn bản, minh họa màu và nhiễu kiểu scan),
mỗi trang dùng cùng một token cho ba chế độ. Kết quả từ một lần chạy cục bộ với Java 25.
Bảng biến đổi dùng decoder blind và chỉ tính token khớp khi mọi token thu được đều đúng.
BER DWT đo trên codeword trước ECC ở một vùng có tọa độ gốc đã biết, kể cả khi pilot thất bại.
PSNR RGB và SSIM độ sáng theo cửa sổ 8×8 đo phần thân trang, loại footer dùng chung.
Thời gian nhúng gồm xác minh ảnh cuối và mã hóa PNG, thời gian giải mã gồm tìm kiếm offset.

## Ảnh phân phối

| Chế độ | QR blind | QR có Canonical | DWT blind | PSNR (dB) | SSIM | Nhúng (ms) | PNG (KiB) |
| --- | ---: | ---: | ---: | ---: | ---: | ---: | ---: |
| QR_ONLY | 3/3 | 3/3 | 0/3 | 50.18 | 0.99996 | 365.4 | 507.5 |
| DWT_ONLY | 0/3 | 0/3 | 3/3 | 45.68 | 0.97346 | 198.4 | 591.6 |
| HYBRID | 3/3 | 3/3 | 3/3 | 44.35 | 0.97342 | 292.6 | 651.5 |

## Biến đổi và đối chứng

Mỗi ô ghi số ảnh khôi phục đúng token trên số ảnh có dữ liệu, thời gian giải mã trung bình,
và BER nếu có lưới pixel tương ứng. Với ảnh sạch, tử số là số dương tính giả.
Với ảnh xung đột, tử số là số ảnh trả đúng CONFLICT.

| Biến đổi | QR_ONLY | DWT_ONLY | HYBRID |
| --- | --- | --- | --- |
| Original | 3/3 · 36.7 ms | 3/3 · 182.6 ms · BER 0.0% | 3/3 · 190.1 ms · BER 0.0% |
| Screenshot Chromium 1:1 | 3/3 · 55.1 ms | 3/3 · 138.7 ms · BER 0.0% | 3/3 · 193.6 ms · BER 0.0% |
| JPEG Q90 | 0/3 · 42.3 ms | 3/3 · 172.8 ms · BER 10.4% | 2/3 · 216.6 ms · BER 10.4% |
| JPEG Q70 | 0/3 · 51.3 ms | 0/3 · 130.6 ms · BER 28.9% | 0/3 · 264.2 ms · BER 28.9% |
| JPEG Q50 | 0/3 · 52.9 ms | 0/3 · 128.0 ms · BER 32.6% | 0/3 · 160.7 ms · BER 32.6% |
| Resize 75% | 3/3 · 21.4 ms | 0/3 · 83.4 ms | 3/3 · 88.1 ms |
| Resize 50% | 3/3 · 9.3 ms | 0/3 · 34.4 ms | 3/3 · 25.0 ms |
| Resize 25% | 3/3 · 3.6 ms | 0/3 · 4.8 ms | 3/3 · 5.3 ms |
| Crop 50% diện tích | 3/3 · 24.5 ms | 3/3 · 73.8 ms · BER 0.0% | 3/3 · 88.6 ms · BER 0.0% |
| Crop 25% diện tích | 3/3 · 12.7 ms | 3/3 · 32.4 ms · BER 0.0% | 3/3 · 59.9 ms · BER 0.0% |
| Crop 10% diện tích | 0/3 · 3.9 ms | 3/3 · 6.3 ms · BER 0.0% | 3/3 · 10.8 ms · BER 0.0% |
| Crop 5% diện tích | 0/3 · 3.3 ms | 3/3 · 3.8 ms · BER 0.0% | 3/3 · 4.2 ms · BER 0.0% |
| Offset crop 25% tại (73, 59) | 3/3 · 7.1 ms | 3/3 · 38.5 ms · BER 0.0% | 3/3 · 52.7 ms · BER 0.0% |
| Rotate 1° | 3/3 · 24.3 ms | 0/3 · 133.6 ms | 3/3 · 148.6 ms |
| Rotate 3° | 3/3 · 39.9 ms | 0/3 · 137.2 ms | 3/3 · 138.1 ms |
| Rotate 5° | 3/3 · 37.1 ms | 0/3 · 120.8 ms | 3/3 · 142.1 ms |
| Phone capture thực tế | — | — | — |
| Negative · ảnh sạch | 0/3 · 40.4 ms | 0/3 · 113.6 ms | 0/3 · 136.8 ms |
| Conflict · QR và DWT khác token | — | — | 3/3 · 181.8 ms |

## Thử nghiệm wavelet và kích thước vùng

Cùng khóa, payload và ba trang thử. Ô gốc, offset crop và JPEG ghi số trang đọc đúng.
Offset crop 25% giữ nguyên mật độ pixel tại (73, 59).

| Wavelet / băng | Vùng (px) | Bước QIM | Gốc | Offset crop | JPEG Q90 | PSNR (dB) |
| --- | ---: | ---: | ---: | ---: | ---: | ---: |
| HAAR_1_HL | 128 | 40 | 3/3 | 3/3 | 0/3 | 54.19 |
| HAAR_2_HL | 128 | 40 | 3/3 | 3/3 | 0/3 | 53.64 |
| HAAR_2_HL | 256 | 40 | 3/3 | 3/3 | 0/3 | 60.88 |
| HAAR_2_HL | 512 | 40 | 3/3 | 0/3 | 0/3 | 68.71 |
| HAAR_2_LH | 128 | 40 | 3/3 | 3/3 | 0/3 | 53.91 |
| DB2_1_HL | 128 | 40 | 3/3 | 3/3 | 0/3 | 52.28 |
| HAAR_2_HL | 128 | 60 | 3/3 | 3/3 | 1/3 | 50.20 |
| HAAR_2_HL | 128 | 80 | 3/3 | 3/3 | 1/3 | 47.66 |
| HAAR_2_HL | 128 | 100 | 3/3 | 3/3 | 3/3 | 45.68 |
| HAAR_2_HL | 128 | 120 | 3/3 | 3/3 | 1/3 | 44.07 |

Kết quả có tính mô tả cho bộ mẫu này. Độ bền theo thiết bị, trang thật, thay đổi tỷ lệ,
xoay và phối cảnh cần dữ liệu bổ sung. Ảnh chụp điện thoại phải đến từ thiết bị thật.
