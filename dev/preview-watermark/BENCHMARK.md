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
| QR_ONLY | 3/3 | 3/3 | 0/3 | 49.35 | 0.99995 | 291.9 | 504.6 |
| DWT_ONLY | 0/3 | 0/3 | 3/3 | 45.78 | 0.97403 | 182.9 | 581.7 |
| HYBRID | 3/3 | 3/3 | 3/3 | 44.20 | 0.97399 | 233.4 | 640.3 |

## Biến đổi và đối chứng

Mỗi ô ghi số ảnh khôi phục đúng token trên số ảnh có dữ liệu, thời gian giải mã trung bình,
và BER nếu có lưới pixel tương ứng. Với ảnh sạch, tử số là số dương tính giả.
Với ảnh xung đột, tử số là số ảnh trả đúng CONFLICT.

| Biến đổi | QR_ONLY | DWT_ONLY | HYBRID |
| --- | --- | --- | --- |
| Original | 3/3 · 55.9 ms | 3/3 · 173.2 ms · BER 0.0% | 3/3 · 213.9 ms · BER 0.0% |
| Screenshot Chromium 1:1 | 3/3 · 67.3 ms | 3/3 · 100.6 ms · BER 0.0% | 3/3 · 221.3 ms · BER 0.0% |
| JPEG Q90 | 2/3 · 82.4 ms | 2/3 · 233.5 ms · BER 11.8% | 2/3 · 193.9 ms · BER 11.6% |
| JPEG Q70 | 0/3 · 48.5 ms | 0/3 · 128.5 ms · BER 32.0% | 0/3 · 139.8 ms · BER 32.1% |
| JPEG Q50 | 0/3 · 38.4 ms | 0/3 · 109.1 ms · BER 36.5% | 0/3 · 123.2 ms · BER 36.3% |
| Resize 75% | 3/3 · 28.4 ms | 0/3 · 45.1 ms | 3/3 · 79.5 ms |
| Resize 50% | 3/3 · 12.9 ms | 0/3 · 22.2 ms | 3/3 · 39.5 ms |
| Resize 25% | 3/3 · 6.3 ms | 0/3 · 2.4 ms | 3/3 · 8.7 ms |
| Crop 50% diện tích | 3/3 · 24.6 ms | 3/3 · 66.3 ms · BER 0.0% | 3/3 · 74.7 ms · BER 0.0% |
| Crop 25% diện tích | 3/3 · 14.2 ms | 3/3 · 18.4 ms · BER 0.0% | 3/3 · 25.6 ms · BER 0.0% |
| Crop 10% diện tích | 3/3 · 2.9 ms | 3/3 · 6.6 ms · BER 0.0% | 3/3 · 14.4 ms · BER 0.0% |
| Crop 5% diện tích | 0/3 · 1.5 ms | 3/3 · 2.0 ms · BER 0.0% | 3/3 · 3.6 ms · BER 0.0% |
| Offset crop 25% tại (73, 59) | 3/3 · 8.7 ms | 3/3 · 27.4 ms · BER 0.0% | 3/3 · 37.4 ms · BER 0.0% |
| Rotate 1° | 3/3 · 45.6 ms | 0/3 · 105.6 ms | 3/3 · 136.0 ms |
| Rotate 3° | 3/3 · 58.1 ms | 0/3 · 82.3 ms | 3/3 · 160.3 ms |
| Rotate 5° | 3/3 · 43.1 ms | 0/3 · 111.5 ms | 3/3 · 167.2 ms |
| Phone capture thực tế | — | — | — |
| Negative · ảnh sạch | 0/3 · 26.9 ms | 0/3 · 105.4 ms | 0/3 · 122.3 ms |
| Conflict · QR và DWT khác token | — | — | 3/3 · 198.8 ms |

## Thử nghiệm wavelet và kích thước vùng

Cùng khóa, payload và ba trang thử. Ô gốc, offset crop và JPEG ghi số trang đọc đúng.
Offset crop 25% giữ nguyên mật độ pixel tại (73, 59).

| Wavelet / băng | Vùng (px) | Bước QIM | Gốc | Offset crop | JPEG Q90 | PSNR (dB) |
| --- | ---: | ---: | ---: | ---: | ---: | ---: |
| HAAR_1_HL | 128 | 40 | 3/3 | 3/3 | 0/3 | 54.33 |
| HAAR_2_HL | 128 | 40 | 3/3 | 3/3 | 0/3 | 53.82 |
| HAAR_2_HL | 256 | 40 | 3/3 | 3/3 | 0/3 | 61.08 |
| HAAR_2_HL | 512 | 40 | 3/3 | 0/3 | 0/3 | 68.92 |
| HAAR_2_LH | 128 | 40 | 3/3 | 3/3 | 0/3 | 54.07 |
| DB2_1_HL | 128 | 40 | 3/3 | 3/3 | 0/3 | 52.45 |
| HAAR_2_HL | 128 | 60 | 3/3 | 3/3 | 0/3 | 50.33 |
| HAAR_2_HL | 128 | 80 | 3/3 | 3/3 | 1/3 | 47.78 |
| HAAR_2_HL | 128 | 100 | 3/3 | 3/3 | 2/3 | 45.78 |
| HAAR_2_HL | 128 | 120 | 3/3 | 3/3 | 1/3 | 44.16 |

Kết quả có tính mô tả cho bộ mẫu này. Độ bền theo thiết bị, trang thật, thay đổi tỷ lệ,
xoay và phối cảnh cần dữ liệu bổ sung. Ảnh chụp điện thoại phải đến từ thiết bị thật.
