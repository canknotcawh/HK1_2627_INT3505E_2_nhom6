# Kế hoạch kiểm thử — commit `d2287ef`

- **Commit:** `d2287ef0909f73ebef638858483922dd90729da4` — "Add performance results for staging spike on 2026-12-15"
- **Ngày lập kế hoạch:** 19/12/2026
- **Trạng thái:** Kế hoạch. Chưa chạy lại kiểm thử nào cho commit này. Mọi số liệu nêu dưới đây là dữ liệu đã ghi sẵn trong commit, không phải kết quả vừa đo.

## 1. Thay đổi trong commit (nguồn: `git show d2287ef`)

| Tệp | Thay đổi |
|---|---|
| `backend/src/lms/src/main/resources/application.yaml` | Thêm cấu hình Hikari: `maximum-pool-size=${DB_POOL_MAX_SIZE:40}`, `minimum-idle=${DB_POOL_MIN_IDLE:10}`. Trước đây dùng mặc định 10. |
| `performance/load-common.js` | Tạo chỉ số độ trễ động cho từng endpoint (`categories_ms`, `search_ms`, `detail_ms`). Bỏ `Counter request_failed`; `check()` vẫn đếm pass/fail qua metric `checks`. Ghi chú cập nhật thành phần dùng chung cho cả `stress-levels.js`. |
| `performance/spike-api.js` | Tách 3 scenario riêng: `baseline` (5 it/s, 30s), `peak` (5→200 it/s trong 5s, giữ 45s), `recovery` (200→5 it/s trong 5s, giữ 45s). Thêm trend `baseline_ms`, `peak_ms`, `recovery_ms`. Giới hạn `maxVUs: 500`, `preAllocatedVUs` 50/100/100. |
| `performance/results/staging-spike-2026-12-15.json` | Dữ liệu kết quả k6 ghi ngày 15/12/2026 (mới, chỉ thêm dữ liệu). |

Ghi chú: `performance/results/staging-spike-2026-12-15.log` có trong thư mục làm việc nhưng **không** được commit và không thấy trong `git ls-files`. Log cho biết lần đo dùng script `performance/spike-api.js`, 3 scenario, 1000 max VUs, 2m40s.

## 2. Phạm vi

### 2.1 Trong phạm vi

1. **Backend — cấu hình bể kết nối Hikari**
   - Ứng dụng khởi động được với giá trị mặc định (`DB_POOL_MAX_SIZE` chưa đặt → 40, `DB_POOL_MIN_IDLE` chưa đặt → 10).
   - Giá trị biến môi trường ghi đè được cấu hình (ví dụ đặt `DB_POOL_MAX_SIZE=20`).
   - Kết nối thực sự được mở tới PostgreSQL và các API đọc công khai trả 200.
   - Không vượt giới hạn kết nối của PostgreSQL/Neon ở môi trường đích.
   - Các test backend hiện có vẫn chạy được (`./mvnw test`), đặc biệt nhóm cấu hình/khởi động.
   - `application-dev.yaml` không ghi đè cấu hình này; profile `dev` và profile `prod` đều nhận giá trị mới.
2. **Kịch bản k6**
   - `performance/load-common.js` xuất đúng các trend `categories_ms`, `search_ms`, `detail_ms`; không còn tham chiếu `request_failed`.
   - `performance/stress-api.js` và `performance/stress-levels.js` vẫn chạy được sau khi bỏ `Counter` (kiểm tra cú pháp/nạp module, không cần chạy tải đầy đủ).
   - `performance/spike-api.js` chạy đúng 3 scenario, đúng thời lượng, trend theo pha được ghi.
   - Ngưỡng `thresholds` trong `load-common.js` vẫn được áp dụng: `checks rate==1`, `http_req_failed rate<0.01`, `http_req_duration p(95)<2000`.
3. **Dữ liệu kết quả**
   - Tệp JSON kết quả hợp lệ, đọc được bằng `jq`/JSON parser.
   - Nội dung tệp khớp với log và cấu hình script (số scenario, số check, ngưỡng).

### 2.2 Ngoài phạm vi

- Thay đổi giao diện, xác thực, canary, mượn/trả, AI leak predictor (commit không sửa các phần này).
- Benchmark SLA chính thức cho toàn hệ thống. Commit chỉ chứa một lần đo spike; một lần đo không đủ để kết luận SLA.
- Chỉnh sửa hoặc chạy migration Flyway (không có migration mới).
- Chạy đo tải trên môi trường staging dùng chung khi chưa được quản trị viên chấp thuận.
- Kiểm thử UI/E2E trình duyệt.
- Tối ưu thêm mã nguồn ngoài phạm vi commit.

## 3. Môi trường an toàn

Thứ tự ưu tiên:

1. **Máy cá nhân (ưu tiên số 1)** — PostgreSQL 16 trong Docker Compose local (`127.0.0.1:5433/lms`), backend chạy bằng profile `dev`, k6 chạy trên cùng máy với `BASE_URL=http://localhost:8080`. Không ảnh hưởng dữ liệu staging hay production.
   - Lưu ý: k6 spike tạo tải lên tới 200 it/s và 500 VU. Chỉ chạy khi máy không phục vụ người khác hoặc ứng dụng khác.
   - Dùng DB local riêng (có thể tạo database `lms_perf` trên cùng container) để tránh làm bẩn dữ liệu dev hiện có.
2. **Môi trường staging** (`https://api.lms-staging.workers.dev`, backend trên home server, DB Neon `lms-staging`) — **chỉ khi được quản trị viên đồng ý bằng văn bản** và ngoài giờ có thể ảnh hưởng người dùng khác. Staging dùng chung với kiểm thử Playwright/CD. Không chạy nếu chưa xác nhận đây là môi trường kiểm thử và chưa có bản sao lưu/đồng ý.
3. **Không chạy** trên bất kỳ URL nào không xác nhận được là kiểm thử. `staging-common.js` có URL mặc định `https://lms-api-production-8e78628b.up.railway.app` — không dùng URL này cho bất kỳ lệnh nào nếu chưa xác nhận.

Trước mọi lệnh thay đổi dữ liệu, kiểm tra các dấu hiệu sau và ghi lại kết quả:

```bash
# Xác nhận endpoint là môi trường kiểm thử (local hoặc staging đã được duyệt)
echo "BASE_URL=$BASE_URL"
curl -sS -o /dev/null -w "%{http_code}\n" "$BASE_URL/api/v1/public/categories"

# Local: xác nhận container và cổng DB
docker ps --filter name=postgres --format '{{.Names}} {{.Ports}}'
docker compose -f backend/src/lms/docker-compose.yml ps
```

Chỉ chạy lệnh ghi dữ liệu/xóa dữ liệu khi cả hai điều kiện đúng:
- `BASE_URL` trỏ tới `127.0.0.1`/`localhost` (local) hoặc staging đã được duyệt.
- Người vận hành đã xác nhận bằng lời rằng đó là môi trường kiểm thử.

## 4. Dịch vụ phụ thuộc

| Dịch vụ | Cần cho | Mặc định/địa chỉ | Ghi chú |
|---|---|---|---|
| PostgreSQL 16 (Docker Compose) | Backend + k6 | `127.0.0.1:5433`, DB `lms`, user/pass `lms` | Bắt buộc. Staging dùng Neon qua TLS. |
| Backend Spring Boot | k6 gọi API | `http://localhost:8080` | Profile `dev` cho local. |
| Mailpit | Chỉ khi backend khởi động cần SMTP | `localhost:1025`, UI `localhost:8025` | Spike không gửi email; có thể bỏ qua nếu backend vẫn khởi động được. |
| k6 | Chạy script đo tải | Cài trên máy hoặc qua `grafana/setup-k6-action@v1` | Bắt buộc. |
| `jq` | Kiểm tra tệp JSON và biến tài khoản | — | Tùy chọn. |

Không cần: Google OAuth, Gemini, ai-leak-predictor, page-matching, V6 worker, frontend.

## 5. Tài khoản và dữ liệu mẫu

### 5.1 k6 spike/stress (không cần tài khoản)

- `performance/spike-api.js`, `stress-api.js`, `stress-levels.js` chỉ gọi 3 API đọc công khai:
  - `GET /api/v1/public/categories`
  - `GET /api/v1/public/books?q=<QUERY>`
  - `GET /api/v1/public/books/<BOOK_ID>`
- Không đăng nhập, không cần tài khoản.
- Dữ liệu cần: danh mục có ít nhất 1 bản ghi, ít nhất 1 sách có UUID khớp `BOOK_ID`, và kết quả tìm kiếm có dữ liệu (endpoint vẫn trả 200 dù rỗng).
- Mặc định trong `load-common.js`: `BOOK_ID=f9097f08-d67e-55f5-a372-c33e37d5157c`, `QUERY=software`. Cần kiểm tra UUID này có tồn tại trong DB đích không; nếu không, đặt `BOOK_ID` theo sách có thật. Nếu sách không tồn tại, check `detail HTTP 200` sẽ fail và làm threshold `checks rate==1` fail — đó là lỗi dữ liệu, không phải lỗi mã nguồn.
- Nên có đủ số lượng sách/danh mục tương đương dữ liệu seed để kết quả có ý nghĩa. Ghi lại số lượng bản ghi trước khi đo.

### 5.2 Tài khoản/dữ liệu mẫu cho các kiểm tra phụ (tùy chọn)

- Tài khoản dev theo `RUN_GUIDE.md` mục 0.1 (chỉ tồn tại trong volume local hiện tại): `admin.test@lms.local` / `Admin@12345`, `user.test@lms.local` / `User@12345`. Không dùng cho đo tải.
- Tài khoản staging nằm trong secret CI `STAGING_MEASURE_ACCOUNTS` và `staging.env`. Không ghi vào tài liệu, không commit.
- Seed local (chỉ local/dev, mỗi lệnh xóa dữ liệu cũ của nick giả rồi tạo lại — xem mục 8 về điều kiện chạy):
  - `dev/seed-leak-demo.sql`
  - `dev/seed-more-demo.sql`
- Dữ liệu catalog: `database/books.sql` (chỉ nạp trên DB mới/trống theo hướng dẫn `docker-compose.yml`).

## 6. Biến cấu hình

### 6.1 Backend (commit này)

| Biến | Ý nghĩa | Mặc định mới | Nơi đặt |
|---|---|---|---|
| `DB_POOL_MAX_SIZE` | Kích thước tối đa bể Hikari | `40` | Env backend hoặc `.env` |
| `DB_POOL_MIN_IDLE` | Số kết nối nhàn rỗi tối thiểu | `10` | Env backend hoặc `.env` |

Biến liên quan (không đổi trong commit này): `DB_HOST`, `DB_PORT`, `DB_NAME`, `DB_USER`, `DB_PASSWORD`, `SPRING_PROFILES_ACTIVE`, `JWT_SECRET`, `CANARY_IP_PEPPER`, `APP_CORS_ALLOWED_ORIGINS`.

### 6.2 k6 (`performance/load-common.js`, `spike-api.js`)

| Biến | Ý nghĩa | Mặc định |
|---|---|---|
| `BASE_URL` | URL gốc backend, bỏ `/` cuối | `http://localhost:8080` |
| `BOOK_ID` | UUID sách cho endpoint detail | `f9097f08-d67e-55f5-a372-c33e37d5157c` |
| `QUERY` | Từ khóa tìm kiếm | `software` |

Ghi chú: script `spike-api.js` không có biến tùy chọn cho công suất; muốn giảm tải phải sửa tạm bản sao script (không sửa tệp trong repo). k6 tự dùng `K6_NO_USAGE_REPORT=true` nếu cần tránh gửi thống kê sử dụng.

### 6.3 Biến CI/workflow liên quan (chỉ khi chạy qua GitHub Actions)

`E2E_API_URL`, `E2E_READER_URL`, `E2E_ADMIN_URL`, `STAGING_MEASURE_ACCOUNTS`, `STAGING_PERF_VUS`, `PREVIEW_BOOK_ID`, `PREVIEW_READERS_JSON`. Workflow `staging-measurements.yml` và `performance.yml` **không chạy `spike-api.js`**; chỉ chạy `staging-api.js`, `preview.js`, `staging-pages.js`, `staging-v6.js`. Vì vậy phải chạy `spike-api.js` thủ công bằng k6.

## 7. Rủi ro và biện pháp

| Rủi ro | Mức | Biện pháp |
|---|---|---|
| Chạy nhầm lên production hoặc staging dùng chung gây quá tải, ảnh hưởng người dùng thật | Cao | Kiểm tra `BASE_URL` trước khi chạy; chỉ dùng local, hoặc staging khi đã được duyệt. Không dùng URL mặc định trong `staging-common.js`. |
| `DB_POOL_MAX_SIZE=40` vượt giới hạn kết nối của Neon staging (giới hạn phụ thuộc gói) khi nhiều tiến trình cùng dùng | Cao | Kiểm tra giới hạn kết nối Neon trước khi deploy. Có thể đặt `DB_POOL_MAX_SIZE` thấp hơn qua env trên staging. Đây là thay đổi hành vi runtime, cần xác nhận trên staging đã được duyệt. |
| Lệnh dọn dữ liệu (TRUNCATE) xóa nhầm dữ liệu thật | Cao | Chỉ chạy `TRUNCATE`/reset sau khi xác nhận DB là local/test. Trên staging không chạy TRUNCATE. Ưu tiên database local riêng `lms_perf`. |
| Spike tạo tải cao trên máy dev gây chậm hoặc tự ngắt kết nối JDBC | Trung bình | Chạy ngoài giờ làm việc; theo dõi log backend và DB; dừng k6 bằng Ctrl+C nếu lỗi tăng. |
| Bể kết nối 40 vẫn cạn ở tải đỉnh, gây timeout, dropped iterations, threshold fail | Trung bình | Đây có thể là phát hiện thật. Ghi lại số liệu; không kết luận pass cho đến khi xem đủ metric. |
| `check` không còn `request_failed` Counter: công cụ/report cũ dựa vào `request_failed` sẽ lỗi hoặc thiếu dữ liệu | Trung bình | Kiểm tra mọi tệp/test tham chiếu `request_failed`; xác nhận `http_req_failed` thay thế đủ. |
| Script dùng `__ITER % endpoints.length`: không đảm bảo phân bổ đều nếu số iteration không chia hết, ảnh hưởng so sánh giữa các endpoint | Thấp | Ghi nhận khi phân tích số liệu. |
| Kết quả ghi ngày 15/12 có sẵn trong commit bị hiểu nhầm là kết quả test hiện tại | Trung bình | Tài liệu ghi rõ kết quả là dữ liệu lịch sử; mọi kết luận mới cần chạy lại và lưu log mới. |
| `spike-api.js` giới hạn `maxVUs: 500` nhưng log ghi `vus_max` 881 do k6 dùng chung VU giữa các scenario | Thấp | Ghi nhận; không sửa nếu không thuộc yêu cầu. |
| Tệp log `.log` không được commit nên không tái lập được bằng chứng gốc từ git | Thấp | Khi chạy lại, tự lưu log kèm commit hash, phiên bản k6 và cấu hình. |

## 8. Làm sạch dữ liệu

**Điều kiện bắt buộc:** chỉ thực hiện khi đã xác nhận database là local/test. Không chạy trên staging (Neon) hoặc bất kỳ DB dùng chung nào.

Cách khuyến nghị: dùng database local riêng cho đo tải, tạo trước khi chạy và xóa sau khi xong.

```bash
# TẠO database test riêng (chỉ local) — chạy khi đã xác nhận container local
docker compose -f backend/src/lms/docker-compose.yml exec -T postgres \
  psql -U lms -d postgres -c "CREATE DATABASE lms_perf;"

# Sau khi đo xong, XÓA database test riêng (chỉ local)
docker compose -f backend/src/lms/docker-compose.yml exec -T postgres \
  psql -U lms -d postgres -c "DROP DATABASE IF EXISTS lms_perf;"
```

Nếu dùng chính DB dev local `lms`, làm sạch dữ liệu QA theo `FINAL_QA_REPORT.md` mục 11 (chỉ khi xác nhận DB local và chấp nhận mất dữ liệu dev):

```bash
PGPASSWORD=lms psql -h 127.0.0.1 -p 5433 -U lms -d lms -c "TRUNCATE app_user, book, category, \
  book_file, loan, book_review, canary_token, canary_access, canary_reading_event, \
  security_event_log, email_verification_challenge, password_reset_token, \
  auth_refresh_session, author, book_author, book_category CASCADE;"
```

Seed demo (chỉ local/dev) ghi đè dữ liệu của nick giả mỗi lần chạy — xem `RUN_GUIDE.md` mục "Dữ liệu giả để thử".

Dữ liệu do `spike-api.js` tạo ra: không có. Script chỉ gọi API GET công khai. Tuy nhiên request vẫn có thể tạo log truy cập ở backend/reverse proxy; cần xóa hoặc bỏ qua log thử nghiệm theo quy trình vận hành.

Bản ghi kết quả thử: lưu ngoài repo hoặc trong thư mục tạm, đặt tên có ngày, commit, môi trường. Chỉ commit kết quả khi được yêu cầu.

## 9. Lệnh tái lập

Các lệnh dưới đây là hướng dẫn, **chưa được chạy** trong lần lập kế hoạch này.

### 9.1 Chuẩn bị backend local

```bash
cd backend/src/lms
# DB local (PostgreSQL 16, cổng 5433). Không chạy down -v nếu muốn giữ dữ liệu hiện có.
docker compose up -d --wait postgres mailpit

# Khởi động backend với DB local
SPRING_PROFILES_ACTIVE=dev \
DB_HOST=127.0.0.1 DB_PORT=5433 DB_NAME=lms DB_USER=lms DB_PASSWORD=lms \
./mvnw spring-boot:run

# Kiểm tra phản hồi
curl -fsS http://localhost:8080/api/v1/public/categories > /dev/null && echo OK
```

### 9.2 Kiểm tra cấu hình bể kết nối

```bash
# Mặc định: 40/10
SPRING_PROFILES_ACTIVE=dev ./mvnw spring-boot:run
# Kiểm tra log/actuator hoặc kết nối trong PostgreSQL:
docker compose -f backend/src/lms/docker-compose.yml exec -T postgres \
  psql -U lms -d lms -c "SELECT count(*) FROM pg_stat_activity WHERE datname='lms';"

# Ghi đè qua biến môi trường
SPRING_PROFILES_ACTIVE=dev DB_POOL_MAX_SIZE=20 DB_POOL_MIN_IDLE=5 ./mvnw spring-boot:run
```

### 9.3 Kiểm tra tĩnh k6 và chạy khói (rất nhẹ, local)

```bash
# Kiểm tra cú pháp/nạp module (không gửi request)
k6 inspect performance/spike-api.js > /tmp/spike-options.json
k6 inspect performance/stress-api.js > /tmp/stress-options.json
k6 inspect performance/stress-levels.js > /tmp/stress-levels-options.json

# Xác nhận sách mặc định có tồn tại trong DB đích
curl -sS -o /dev/null -w "%{http_code}\n" \
  "${BASE_URL:-http://localhost:8080}/api/v1/public/books/f9097f08-d67e-55f5-a372-c33e37d5157c"
```

### 9.4 Chạy lại kịch bản spike (chỉ local, hoặc staging đã được duyệt)

```bash
# Chỉ đặt BASE_URL sau khi đã xác nhận môi trường
BASE_URL=http://localhost:8080 \
BOOK_ID=f9097f08-d67e-55f5-a372-c33e37d5157c \
QUERY=software \
k6 run --summary-export /tmp/staging-spike-$(date +%F).json \
  performance/spike-api.js 2>&1 | tee /tmp/staging-spike-$(date +%F).log
```

Kịch bản chạy khoảng 2 phút 40 giây (gồm gracefulStop) với tải đỉnh 200 iteration/giây và tối đa 500 VU. Không chạy trên môi trường chưa xác nhận.

### 9.5 Chạy test backend hiện có

```bash
cd backend/src/lms
./mvnw test
```

### 9.6 Kiểm tra tệp kết quả đã commit

```bash
jq -e '.metrics.checks, .metrics.http_req_failed, .metrics["p(95)"]' \
  performance/results/staging-spike-2026-12-15.json
git show --stat d2287ef
```

## 10. Tiêu chí pass/fail

### 10.1 Cấu hình bể kết nối

| Mã | Tiêu chí | Pass | Fail |
|---|---|---|---|
| P-01 | Backend khởi động với giá trị mặc định | Khởi động thành công, log không lỗi Hikari/DB, `/api/v1/public/categories` trả 200 | Khởi động lỗi hoặc không kết nối được DB |
| P-02 | Giá trị mặc định đúng | Bể có `maximumPoolSize=40`, `minimumIdle=10` (xem qua log/metrics) | Giá trị khác mặc định |
| P-03 | Ghi đè bằng biến môi trường | Đặt `DB_POOL_MAX_SIZE=20`, `DB_POOL_MIN_IDLE=5` thì bể dùng 20/5 | Biến không có tác dụng |
| P-04 | Không vượt giới hạn DB đích | Số kết nối mở ≤ giới hạn PostgreSQL/Neon đã xác nhận | Vượt giới hạn hoặc DB từ chối kết nối |
| P-05 | Test backend | `./mvnw test` không có failure/error mới do commit này; các skip giữ nguyên lý do | Có failure/error mới |

### 10.2 Script k6

| Mã | Tiêu chí | Pass | Fail |
|---|---|---|---|
| K-01 | Nạp module | `k6 inspect` thành công cho `spike-api.js`, `stress-api.js`, `stress-levels.js` | Lỗi cú pháp/import |
| K-02 | Chỉ số theo endpoint | Kết quả có `categories_ms`, `search_ms`, `detail_ms` với count khớp số request từng endpoint | Thiếu chỉ số hoặc count sai |
| K-03 | Chỉ số theo pha | Kết quả có `baseline_ms`, `peak_ms`, `recovery_ms`; count mỗi pha > 0 | Thiếu chỉ số hoặc pha không có dữ liệu |
| K-04 | Không còn phụ thuộc `request_failed` | Không còn tham chiếu `request_failed` trong script/report; `http_req_failed` được ghi | Lỗi tham chiếu hoặc thiếu metric fail |
| K-05 | Cấu trúc scenario khớp commit | `k6 inspect` cho 3 scenario: `baseline` 5 it/s-30s-50 VU, `peak` 5→200 it/s-5s+45s-100 VU, `recovery` 200→5 it/s-5s+45s-100 VU, maxVUs 500 | Khác cấu hình |

### 10.3 Kết quả chạy (khi thực sự chạy lại)

| Mã | Tiêu chí | Pass | Fail |
|---|---|---|---|
| R-01 | Ngưỡng `checks rate==1` | 100% check pass | Có check fail (xem log để phân biệt lỗi dữ liệu hay mã nguồn) |
| R-02 | Ngưỡng `http_req_failed rate<0.01` | < 1% request lỗi | ≥ 1% |
| R-03 | Ngưỡng `http_req_duration p(95)<2000` | p95 < 2000 ms | p95 ≥ 2000 ms |
| R-04 | Kết thúc sạch | k6 kết thúc không lỗi runtime; không có `dropped_iterations` bất thường (ghi lại con số; ngưỡng cụ thể do người duyệt chốt trước khi chạy) | k6 crash hoặc dừng giữa chừng |
| R-05 | Bằng chứng | Có log và JSON kết quả mới kèm commit hash, môi trường, phiên bản k6, cấu hình biến | Thiếu bằng chứng |

Quy tắc kết luận:
- Không đổi nhãn skip thành pass.
- Không ghi lại kết quả của lần chạy mới nếu chưa thực sự chạy.
- Nếu kết quả fail ngưỡng, ghi nhận là fail, không tự nới ngưỡng để pass.

### 10.4 Tiêu chí dữ liệu kết quả đã commit (chỉ kiểm tra tính nhất quán, không phải chạy lại)

| Mã | Tiêu chí | Pass | Fail |
|---|---|---|---|
| D-01 | JSON hợp lệ | `jq` đọc được, đủ các khóa chính | Lỗi cú pháp/thiếu khóa |
| D-02 | Khớp log | Số check pass/fail, ngưỡng, thời lượng trong JSON khớp log `staging-spike-2026-12-15.log` | Lệch số liệu |
| D-03 | Không ghi đè kết quả cũ | Commit chỉ thêm JSON, không xóa/sửa kết quả trước | Kết quả cũ bị sửa |

## 11. Dữ liệu lịch sử đã ghi trong commit (không phải kết quả vừa chạy)

Để tham khảo, tệp `performance/results/staging-spike-2026-12-15.json` và log đi kèm ghi lại lần đo ngày 15/12/2026. Theo dữ liệu này:

- 3 scenario, khoảng 1923 request HTTP và 1921 check.
- Check đạt 1919/1921; 2 check `search HTTP 200` fail.
- `http_req_failed`: 2/1923 ≈ 0.10%, ngưỡng `rate<0.01` đạt.
- `checks rate==1` **không đạt** (99.89%).
- `http_req_duration p(95)<2000` **không đạt** (khoảng 40.96 giây).
- Có 8387 iteration bị bỏ (`dropped_iterations`), log ghi cảnh báo "Insufficient VUs" và lỗi "thresholds on metrics ... have been crossed".

Những số này là dữ liệu lịch sử của lần đo 15/12/2026. Kế hoạch này **không** kết luận rằng commit hiện tại pass hay fail. Cần chạy lại theo mục 9 trên môi trường được duyệt để có kết luận mới.

## 12. Bằng chứng cần lưu cho lần chạy sau

- Commit hash đã checkout (`git rev-parse HEAD`).
- Môi trường (local/staging), URL, phiên bản PostgreSQL/Neon, số bản ghi catalog.
- Phiên bản k6 và lệnh đầy đủ.
- JSON tóm tắt kết quả, log đầy đủ, log backend trong lúc chạy.
- Ảnh chụp hoặc kết quả truy vấn `pg_stat_activity` và giới hạn kết nối DB.
- Kết quả `./mvnw test` (tổng, fail, skip).
- Danh sách phần đã chạy, chưa chạy và lý do.
