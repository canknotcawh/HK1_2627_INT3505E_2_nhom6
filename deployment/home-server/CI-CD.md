# CI/CD staging

Workflow: [ci-cd.yml](../../.github/workflows/ci-cd.yml).

Mọi push và pull request chạy bốn nhóm kiểm tra song song:

- Java 25: `mvnw clean verify`, bật integration test với PostgreSQL 16 riêng trên runner.
- Hai web: `npm ci`, `npm run lint`, `npm run build`.
- Python: test AI, page matching/V6 và script deploy.
- Playwright: reader/admin/API trên các dịch vụ local của runner.

Chỉ push vào `main`, sau khi **tất cả nhóm đạt**, mới deploy ba dịch vụ backend
qua Tailscale/SSH. PR và nhánh khác không nhận secret deploy. Hai web hiện được
host trên Vercel; workflow này kiểm tra chúng và không thay đổi cấu hình deploy Vercel.
Test AI gọi Gemini thật, k6 và các phép đo staging vẫn chạy riêng; live AI local
chạy bằng `workflow_dispatch` của workflow Playwright, cần `GEMINI_API_KEY`.

## Cấu hình GitHub một lần

Tạo environment `staging` tại Settings → Environments, chỉ cho nhánh `main`.
Không bật required reviewers nếu muốn deploy hoàn toàn tự động.

Thêm environment secrets:

| Secret | Nội dung |
| --- | --- |
| `TS_OAUTH_CLIENT_ID` | Tailscale OAuth client ID |
| `TS_OAUTH_SECRET` | OAuth secret có quyền ghi `auth_keys`, được cấp `tag:ci` |
| `STAGING_SSH_PRIVATE_KEY` | Private key riêng của CI, không dùng lại key cá nhân |
| `STAGING_SSH_KNOWN_HOSTS` | Dòng host key đã xác minh trực tiếp trên server cho IP Tailscale |

Environment variables tùy chọn: `STAGING_HOST` (mặc định `100.100.248.100`),
`STAGING_USER` (mặc định `mitkl`). Tailscale ACL cần cho `tag:ci` kết nối TCP 22
đến server staging. Không cần mở SSH ra Internet.

Lấy host public key trên server qua phiên SSH đã tin cậy:

```bash
printf '100.100.248.100 '
cat /etc/ssh/ssh_host_ed25519_key.pub
```

Đưa public key riêng của CI vào `~mitkl/.ssh/authorized_keys`, thêm tiền tố
`restrict` để tắt forwarding/PTY. Bảo vệ `main` bằng PR và required checks để chỉ
code đã duyệt có thể nhận quyền deploy.

## Cài helper trên server một lần

Từ checkout chứa thay đổi này trên server, chạy bằng tài khoản có sudo:

```bash
sudo install -d -m 755 /var/lib/lms-staging-deploy
sudo install -d -o mitkl -g mitkl -m 700 /var/lib/lms-staging-deploy/incoming
sudo install -d -m 755 /usr/local/lib/lms-staging-deploy
sudo install -o root -g root -m 755 deployment/home-server/deploy-staging.sh /usr/local/sbin/lms-deploy-staging
sudo install -o root -g root -m 644 deployment/home-server/validate-release.py /usr/local/lib/lms-staging-deploy/validate-release.py
printf '%s\n' 'mitkl ALL=(root) NOPASSWD: /usr/local/sbin/lms-deploy-staging' | sudo tee /etc/sudoers.d/lms-staging-deploy >/dev/null
sudo chmod 440 /etc/sudoers.d/lms-staging-deploy
sudo visudo -cf /etc/sudoers.d/lms-staging-deploy
```

Helper nhận đúng một SHA 40 ký tự. Không cấp sudo toàn bộ hoặc lưu mật khẩu sudo
trong GitHub. Quyền deploy cho phép chạy code backend trên server; giữ key riêng,
giới hạn environment và thu hồi key khi không dùng.

Helper mặc định dùng compose đang chạy tại
`/srv/home-server/apps/lms-preview-v31/deployment/home-server/compose.yaml`, project
`lms-home`. Nếu chuyển server/path, quản trị viên cần sửa và cài lại helper.
Docker Compose, Python 3, `flock`, `timeout`, `curl`, dung lượng build và ba dịch vụ
đang chạy là điều kiện bắt buộc.

## Deploy và khôi phục

1. Runner kiểm tra SHA vẫn là đầu nhánh `main`, đóng gói chính SHA đã test.
2. Server khóa deploy, kiểm tra archive, build image có tag SHA trong release riêng.
   Build lỗi sẽ giữ nguyên các container đang chạy.
3. Ghi lại image ID cũ, thay ba container bằng image mới. Không chạy migration,
   không sửa `.env`, dữ liệu sách, volume hay cấu hình V6 1 GiB hiện tại.
4. Kiểm tra API public books, AI `/health` và HTTP của page matching. Nếu thay
   container hoặc health check lỗi, chạy lại image ID cũ và báo job thất bại.
5. Thành công ghi SHA vào `/var/lib/lms-staging-deploy/revision`.

Đây là restart Compose, có khoảng gián đoạn ngắn. Health check chỉ xác nhận dịch vụ
khởi động; không thay thế phép đo V6/AI thật. Rollback không đảo ngược dữ liệu DB.
Thay đổi schema cần kế hoạch migration tương thích riêng trước khi merge.

Override đang dùng: `/var/lib/lms-staging-deploy/current.yaml`. Khi thao tác Compose
thủ công, luôn thêm `-f /var/lib/lms-staging-deploy/current.yaml` sau compose gốc để
không vô tình quay lại image cũ. Helper không tự cập nhật compose gốc, file `.env`
hay chính helper từ commit được deploy; thay đổi hạ tầng cần quản trị viên áp dụng.
Giữ release/image hiện tại và bản trước để rollback; định kỳ kiểm tra dung lượng
và dọn các bản cũ hơn. Không chạy `docker system prune -a` trong lúc deploy.

## Kiểm tra cục bộ

```bash
bash -n deployment/home-server/deploy-staging.sh
shellcheck deployment/home-server/deploy-staging.sh
python -m unittest discover -s deployment/home-server/tests -v
```

Test deploy trên Linux dùng Docker/HTTP giả, kiểm tra thành công, build lỗi,
khởi động lỗi, health lỗi và khôi phục image. Không chạm staging thật.
Trên Windows nhóm test này được skip; test archive vẫn chạy.
