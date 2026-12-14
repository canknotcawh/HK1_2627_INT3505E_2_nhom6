# CI/CD staging

Workflow: [ci-cd.yml](../../.github/workflows/ci-cd.yml).

Mọi push và pull request chạy bốn nhóm kiểm tra song song:

- Java 25: `mvnw clean verify`, bật integration test với PostgreSQL 16 riêng trên runner.
- Hai web: `npm ci`, `npm run build`.
- Python: test AI, page matching/V6 và script deploy.
- Playwright: reader/admin/API trên các dịch vụ local của runner.

Sau khi CI đạt trên push vào `main`, CD kiểm tra Neon, triển khai backend qua
Tailscale và SSH rồi cập nhật hai dự án Vercel staging.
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
| `NEON_STAGING_API_KEY` | Khóa riêng cho dự án Neon lms-staging |
| `VERCEL_MAIN_TOKEN` | Token riêng cho lms-staging-main-web |
| `VERCEL_ADMIN_TOKEN` | Token riêng cho lms-staging-admin-web |

Cho phép `tag:ci` kết nối TCP 22 tới `STAGING_HOST` (mặc định `100.100.248.100`).
Tài khoản `lms-ci` dùng SSH gateway đã cài trên server để kiểm tra GitHub OIDC,
SHA và mã băm của gói deploy. Không cấp sudo hoặc quyền Docker cho tài khoản này.

## Deploy và khôi phục

1. Runner kiểm tra SHA rồi dùng Flyway trong JAR đã qua CI để xác minh schema.
   Khi có migration chờ chạy, runner tạo nhánh Neon dự phòng
   `before-<run_id>-<attempt>` có hạn 48 giờ và chờ nhánh sẵn sàng.
   Migration lỗi sẽ dừng deploy trước khi thay container.
2. Server xác minh gói, build image và kiểm tra sức khỏe ba dịch vụ. Khi khởi
   động thất bại, server khôi phục image trước. Migration phải tương thích với
   phiên bản trước vì rollback container không hoàn tác thay đổi database.
3. Sau khi API công khai trả về JSON, runner build và phát hành lần lượt
   `main-web` và `admin-web` từ cùng SHA. Mỗi dự án dùng biến môi trường Production
   của dự án staging tương ứng. Runner kiểm tra trang và JavaScript công khai.
4. Nếu Vercel lỗi, các dịch vụ đã phát hành vẫn giữ phiên bản vừa triển khai.
   Sửa cấu hình và chạy lại job deploy của commit mới nhất trên `main`.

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
