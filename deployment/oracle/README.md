# Vận hành LMS staging trên Oracle

Compose chạy trong `/srv/lms/deployment` với tên dự án `lms-oracle`.
Các image ARM64 trong compose.yaml là bản đã kiểm thử lưu trên Oracle.
Giữ lại các image này để khôi phục. Không chạy Docker prune.

## Cấu hình

- `/srv/lms/config` chứa ba file `.env.lms-api`, `.env.ai-leak`, `.env.page-matching` có quyền 0600. Giữ nguyên khóa JWT, canary và kết nối Neon. Flyway tắt khi chạy staging.
- `/srv/lms/data` chứa sách và preview, thuộc UID 1001. `/srv/lms/index` và `/srv/lms/models` thuộc UID 10001. Page Matching cần truy cập được kho model khi khởi động OCR.
- Java agent 2.34.0 nằm cạnh compose.yaml, SHA-256 `da44154cea128257779c8a782b9651fd7c0c6aa177cd3810f9a867ac8509555d`.
- Collector lọc telemetry rồi gửi tới `signoz-ingester:4318` trên `signoz-network`. Giữ cổng loopback 8080 cho SigNoz.
- Hai Workers api và docs dùng VPC service `lms-oracle-api` qua tunnel `lms-staging-signoz`, đích localhost:18080. Không dừng tunnel này khi cập nhật LMS.

## Kiểm tra

```bash
cd /srv/lms/deployment
sudo docker compose ps
curl -fsS http://127.0.0.1:13133/ >/dev/null
curl -fsS http://127.0.0.1:18080/api/v1/public/books >/dev/null
curl -fsS https://api.lms-staging.workers.dev/api/v1/public/books >/dev/null
```

## CI/CD

GitHub Actions kết nối trực tiếp qua SSH đến `lms-ci` bằng secret
`STAGING_SSH_PRIVATE_KEY` của environment `staging`. Chỉ cài public key với
`restrict,command="staging"` trong `/var/lib/lms-ci/.ssh/authorized_keys`
thuộc root. Không cấp quyền sudo, Docker hay shell tương tác cho tài khoản CI.

Các file trong `ci/` được quản trị viên cài đặt thủ công. Đặt các script
trong `/usr/local/lib/lms-staging-deploy`, thuộc root. Dùng `gateway.py` làm
login shell của tài khoản hệ thống `lms-ci`. Python hệ thống cần PyJWT và
cryptography. Gateway kiểm tra chữ ký GitHub OIDC, repository, workflow,
environment, sự kiện push lên main, SHA và SHA-256 của gói. Token chỉ dùng
một lần. Cài hai unit vào `/etc/systemd/system` và bật `lms-staging.socket`.
Worker dùng tài khoản hệ thống `lms-unpack` để giải nén mà không cần quyền root.
Tạo các thư mục `incoming`, `used` và `docker` thuộc root với quyền 0700 trong
`/var/lib/lms-staging-deploy`. Docker CLI ghi cấu hình vào thư mục `docker`
vì systemd chặn truy cập vào `/root`. Ba Dockerfile đã duyệt được lưu tại
`/srv/lms/deployment/{lms-api,ai-leak,page-matching}.Dockerfile`. Khi Dockerfile
thay đổi, cần kiểm tra và cập nhật bản đã duyệt trên Oracle trước khi deploy.

Kiểm tra bằng `sudo journalctl -u 'lms-staging@*' --since '1 hour ago'`.
Xem [quy trình CI/CD](../home-server/CI-CD.md) để biết các bước Neon và Vercel.
Sau lần deploy đầu, dùng thêm `-f compose.yaml -f /var/lib/lms-staging-deploy/current.yaml`
khi chạy Compose để tránh quay lại image ban đầu.

## Khôi phục về home-server

1. Tạm ngừng ghi, sao lưu và đối chiếu dữ liệu mới trong data và index trước khi đồng bộ ngược. Kiểm tra tương thích schema Neon.
2. Trên home-server, chạy `sudo docker start lms-home-ai-leak-1 lms-home-page-matching-1 lms-home-lms-api-1`. Kiểm tra API ở cổng 8080.
3. Đổi binding LMS_API của cả api và docs về VPC service `01a25ed3-821f-7511-86a6-37c5dab38434`. Giữ DOCS_WORKER=true trên docs.
4. Xác nhận API public đến đúng home-server, dừng ba dịch vụ Oracle và cập nhật đích CI/CD nếu cần.
