# Nghiên cứu Encoder Spread Spectrum V6

V5 là mốc đối chiếu cố định. V6 là thử nghiệm ngoại tuyến. Mục tiêu là tăng
khả năng phân biệt phiên sau khi chụp màn hình bằng điện thoại ở cùng mức
biến dạng ảnh phát hành.

## Thiết kế thử nghiệm

- **SWT + Spread Spectrum.** Giữ các hệ số chi tiết trên lưới đầy đủ, trải
  mã giả ngẫu nhiên lên nhiều mức và hướng, sau đó tổng hợp lại ảnh. SWT bỏ
  bước giảm mẫu của DWT, giúp tín hiệu hệ số dịch cùng ảnh đối với dịch
  nguyên pixel trong vùng không chịu hiệu ứng biên. Khả năng này là lý do
  để thử nghiệm khi pha căn chỉnh thay đổi. Hiệu quả dưới pixel và qua blur
  vẫn cần đo. Hệ số dư thừa có tương quan. Ngân sách nhúng được đo trên ảnh
  tái tạo vì số lượng hệ số không trực tiếp cho biết mức biến dạng ảnh.
  [Starck, Fadili và Murtagh, 2007](https://fadili.users.greyc.fr/Pub/bibtex/manuscript/manuscrit335.pdf)
- **Block DCT + Spread Spectrum.** Trải mã vào AC thấp–trung bình trên
  nhiều block, tránh DC. Đo các nhóm tần số riêng và kiểm tra sai lệch pha
  lưới khi cắt, dịch hoặc nội suy. Cox và cộng sự đặt tín hiệu phổ trải
  trong hệ số phổ có ý nghĩa tri giác. Cách chọn block và vị trí AC trong
  V6 là giả thuyết benchmark riêng. [Cox và cộng sự, 1997](https://www.ee.columbia.edu/~ywang/MSS/HW2/CoxSpectrumWatermarking.pdf)
- **Dư thừa có kiểm soát.** So sánh mã riêng từng block với việc lặp cùng
  đoạn mã qua nhiều block và dải. Dùng lại cùng ngân sách biến dạng và
  ghi tỷ lệ diện tích còn quan sát được. Mẫu lặp giúp khi một phần trang
  bị mất, nhưng các bản lặp có thể tạo nhiễu tương quan và mỗi bản nhận ít
  năng lượng hơn. Fang và cộng sự đã thử lặp watermark qua nhiều vùng
  nhỏ để chống mất chi tiết khi chụp màn hình.
  [Fang và cộng sự, 2019](https://signalprocessingsociety.org/index.php/publications-resources/ieee-transactions-information-forensics-and-security/2019/06/screen-shooting-resilient-watermarking)
- **Synchronization pilot.** Thử mẫu chung theo trang và theo vùng, dùng
  miền sinh khóa riêng với fingerprint. Ước lượng một lần độ dịch dưới
  pixel từ pilot và độ tin cậy của đỉnh tương quan, rồi dùng kết quả
  cho mọi phiên và mẫu null. Nếu đỉnh yếu hoặc mơ hồ, giữ căn chỉnh
  theo nội dung. Đo sai số dịch so với dịch đã biết trên replay, tỷ lệ
  pilot đủ tin cậy, và Z-margin khi bật hoặc tắt pilot. Tính năng lượng
  pilot trong ngân sách PSNR và SSIM. Các hệ thống đã công bố dùng
  mẫu đồng bộ riêng với dữ liệu, tạo cơ sở cho thiết kế pilot V6.
  [Real-time and screen-cam robust screen watermarking](https://oulurepo.oulu.fi/server/api/core/bitstreams/cad34162-85b9-4bb0-9f4f-b52a5bc3ee37/content)

## Đo lường và đối chứng

Với ảnh V5 thật có nhãn phiên, đo cả cosine và hệ số chiếu có dấu
`dot(residual, template) / dot(template, template)` ở từng subband Haar
có hỗ trợ mask đầy đủ. So với tín hiệu nhúng ở ảnh phát hành để thấy dải
nào còn đồng pha. Năng lượng tổng của residual cũng chứa lỗi căn chỉnh,
texture và moiré, nên được dùng làm chỉ báo nhiễu riêng. Báo cáo số block và
hệ số quan sát được cạnh mỗi thống kê.

Đo PSNR và SSIM trên cùng ảnh canonical và ảnh phát hành đã lượng tử hóa
và giới hạn kênh màu. Dùng cặp mức chất lượng định trước kèm sai số cho
phép. Nếu hai thiết kế đạt cùng PSNR nhưng chưa đạt cùng SSIM, công bố
chênh lệch và chạy thêm một lượt ghép theo SSIM trước khi kết luận ở cùng
chất lượng. SSIM đo cấu trúc cục bộ mà sai số bình phương trung bình
trong PSNR không phản ánh đầy đủ.
[Wang và cộng sự, 2004](https://ece.uwaterloo.ca/~z70wang/publications/ssim.pdf)

Ước lượng camera toàn trang và cục bộ từ nội dung ảnh, độc lập với danh
tính phiên. Với mỗi cặp encoder–detector, dựng lại 100 mẫu null và xử lý
qua cùng biến đổi, mask và bộ chấm như ứng viên thật. Dùng cùng tập ứng
viên và cùng ảnh cho so sánh theo cặp. Giữ ngưỡng Z và Z-margin. Báo cáo
Detection Rate trên ảnh có phiên nguồn trong tập ứng viên. Đo FPR riêng
trên ảnh canonical chưa nhúng được chụp bằng điện thoại, và trên ảnh đã
nhúng mà phiên nguồn bị loại khỏi tập ứng viên. Ghi rõ mẫu số từng nhóm,
bao gồm ảnh từ chối do thiếu căn chỉnh hoặc thiếu dữ liệu. Một trăm mẫu
null dùng để tính Z-score. Ước lượng FPR rất nhỏ cần tập âm tính lớn hơn.

Replay dùng ảnh hoặc residual từ V5 có thể dùng để chọn thiết kế đáng
đưa ra chụp thử. Thử trên ảnh V6 chụp từ màn hình với thiết bị, trang và
phiên được giữ riêng khỏi tập chọn tham số là điều kiện để kết luận về
khả năng bảo toàn qua kênh thật. Báo cáo thời gian căn chỉnh, fit camera
và chấm mẫu theo cùng phạm vi cho mọi thiết kế. Các nghiên cứu mô phỏng
kênh màn hình–camera cũng coi chênh lệch mô phỏng và ảnh thật là một
nguồn sai số thực nghiệm.
[Wu và cộng sự, Sim-to-Real](https://arxiv.org/abs/2504.18906)
