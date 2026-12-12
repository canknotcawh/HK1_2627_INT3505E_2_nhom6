# Hướng Dẫn Chạy Dự Án LMS

Tài liệu hướng dẫn cài đặt và khởi chạy dự án, bao gồm 3 phần: **Backend** (Spring Boot), **Frontend** (React / npm) và **AI Leak Predictor** (FastAPI / Python).

---

## 0. Chuẩn bị: Google OAuth Client ID (chỉ cần cho `main-web`)

Hệ thống có **2 cách đăng nhập** ở `main-web` (bạn đọc): email/mật khẩu (tự đăng ký ngay
trên trang) và Google OAuth2. `admin-web` (quản trị) **chỉ đăng nhập bằng email/mật khẩu**,
không có nút Google. JWT do backend tự ký (không dùng Keycloak nữa).

Email đăng ký bằng mật khẩu và email đăng nhập Google **không tự gộp tài khoản** — nếu 1
email đã dùng cách này, thử cách khác với cùng email sẽ bị báo lỗi rõ ràng (vd: "email này
đăng nhập bằng Google").

Để đăng nhập Google ở `main-web` cần một Google OAuth2 Client ID:

1. Vào [Google Cloud Console](https://console.cloud.google.com/apis/credentials).
2. Tạo **OAuth client ID** → loại **Web application**.
3. Thêm vào **Authorized JavaScript origins**: `http://localhost:5173`.
4. Copy **Client ID** (dạng `xxxx.apps.googleusercontent.com`) — dùng cho backend và
   `main-web` ở dưới (không cần cho `admin-web`).

Không có Client ID vẫn chạy được toàn bộ hệ thống — chỉ cần dùng đăng ký/đăng nhập bằng
email/mật khẩu, không cần nút Google.

---

## 0.1 Tài khoản test có sẵn (môi trường dev local)

Đã tạo sẵn 2 tài khoản bằng mật khẩu trong database dev local để thử ngay, không cần Google:

| Vai trò | Email | Mật khẩu |
|---|---|---|
| **Admin** | `admin.test@lms.local` | `Admin@12345` |
| **User thường** | `user.test@lms.local` | `User@12345` |

Và 6 cuốn sách mẫu đã nạp vào danh mục (qua `POST /api/v1/admin/books`): *Clean Code*,
*Design Patterns*, *Sapiens: Lược sử loài người*, *Đắc Nhân Tâm*, *Nhà Giả Kim*, *Python
Crash Course*.

> Lưu ý: tài khoản/sách này chỉ tồn tại trong volume Postgres local hiện tại
> (`backend/src/lms`, container `lms-postgres-1`). Nếu bạn `docker compose down -v` (xóa
> volume) thì mất hết, cần đăng ký lại qua `/api/v1/public/auth/register` và thêm sách lại
> qua `/api/v1/admin/books` (cần token admin — xem mục 3 bên dưới để biết cách cấp quyền admin
> cho tài khoản mật khẩu, vì đăng ký bằng mật khẩu không được tự cấp admin).

---

## 1. Backend

### Công nghệ sử dụng
- **Ngôn ngữ & Nền tảng**: Java 25
- **Framework**: Spring Boot 4.1.1
- **Cơ sở dữ liệu**: PostgreSQL 16, schema do **Flyway** tạo từ `db/migration` (V1…V11), Hibernate chỉ kiểm tra (`ddl-auto: validate`)
- **Lưu PDF gốc của sách**: `book_file` + `StorageService` (mặc định ghi đĩa dưới `./data/books`)
- **Xác thực**: JWT tự ký (HMAC) ở backend + Google OAuth2 (không còn Keycloak, không còn Redis)
- **Email dev**: Mailpit tại `http://localhost:8025` để nhận liên kết đặt lại mật khẩu
- **Tài liệu API**: SpringDoc OpenAPI / Swagger UI
- **Công cụ build**: Apache Maven
- **Ảo hóa & Môi trường**: Docker & Docker Compose (chỉ còn Postgres + Mailpit)

### Các command để chạy Backend

1. **Di chuyển vào thư mục backend:**
   ```bash
   cd backend/src/lms
   ```

2. **Tạo file `.env` từ mẫu và điền giá trị:**
   ```bash
   cp .env.example .env
   ```
   Mở `.env` và điền `GOOGLE_CLIENT_ID` (Client ID ở bước 0), chỉnh `APP_BOOTSTRAP_ADMIN_EMAILS`
   thành email Google bạn sẽ dùng để đăng nhập admin lần đầu.

3. **Khởi động Postgres + Mailpit:**
   ```bash
   docker compose up -d
   ```

   Backend chạy trực tiếp trên máy dùng Mailpit SMTP mặc định `localhost:1025`. Nếu chạy backend trong container riêng, đặt `MAIL_HOST=mailpit` và nối container vào cùng Compose network.

4. **Build dự án (bỏ qua test cho nhanh):**
   - Trên **Windows**:
     ```cmd
     .\mvnw.cmd clean install -DskipTests
     ```
   - Trên **Linux / macOS**:
     ```bash
     ./mvnw clean install -DskipTests
     ```

5. **Khởi chạy Spring Boot:**
   - Trên **Windows**:
     ```cmd
     set SPRING_PROFILES_ACTIVE=dev
     .\mvnw.cmd spring-boot:run
     ```
   - Trên **Linux / macOS** (`run-dev.sh` tự đọc `.env` nếu có và đặt profile dev):
     ```bash
     ./run-dev.sh
     ```

> **Cấu hình tệp PDF (tuỳ chọn):** `STORAGE_ROOT` (thư mục lưu PDF, mặc định `./data/books`) và
> `BOOK_FILE_MAX_SIZE` (giới hạn upload, mặc định `50MB`). Tệp không bao giờ public; admin upload
> và tải nội dung qua `/api/v1/admin/books/{bookId}/files`.
>
> **Canary token:** `CANARY_READ_TTL` (mặc định `30m`), `CANARY_PREVIEW_TTL` (`15m`),
> `CANARY_EXTERNAL_PREVIEW_ALLOWANCE` (thời gian đọc thử miễn phí mỗi người mỗi sách trong 24 giờ, mặc định `3m`),
> `CANARY_MAX_TTL` (`12h`), `CANARY_RETENTION` (`180d`), `CANARY_IP_PEPPER` (bắt buộc ≥ 32 byte khi
> chạy ngoài profile `dev`), `CANARY_ISSUE_PER_MINUTE` (`10`, mỗi user/book) và
> `CANARY_STREAM_PER_MINUTE` (`120`, mỗi token) — vượt hạn mức trả `429 RATE_LIMITED`. Người đọc xin link qua `POST /api/v1/users/me/books/{bookId}/reading-links`,
> PDF được stream tại `/api/v1/reader/files/{token}`; admin tra cứu/thu hồi tại `/admin/canary`.

> **Địa chỉ dịch vụ:**
> - Backend API: `http://localhost:8080`
> - Swagger UI: `http://localhost:8080/swagger-ui.html`
> - Mailpit (xem email test): `http://localhost:8025`

---

## 2. Frontend

Dự án Frontend gồm 2 phân hệ: **`main-web`** (dành cho bạn đọc) và **`admin-web`** (dành cho quản trị viên).

### Công nghệ sử dụng
- **Nền tảng & Quản lý gói**: Node.js, npm
- **Thư viện giao diện & Ngôn ngữ**: React 19, TypeScript
- **Công cụ build & Dev Server**: Vite 8
- **Styling**: Tailwind CSS v4, tw-animate-css
- **UI Components & Icons**: shadcn UI, Base UI, Lucide React
- **Điều hướng (Routing)**: React Router DOM v7
- **Xác thực**: JWT nhận từ backend, lưu trong `localStorage` (không còn Keycloak JS). `main-web` có thêm Google Identity Services (nút "Sign in with Google"); `admin-web` chỉ đăng nhập email/mật khẩu.
- **HTTP Client**: Axios

---

### Các command để chạy Frontend

#### A. Chạy `main-web` (Giao diện bạn đọc)

1. **Di chuyển vào thư mục `main-web`:**
   ```bash
   cd frontend/main-web
   ```

2. **Tạo file `.env` từ mẫu và điền `VITE_GOOGLE_CLIENT_ID`:**
   ```bash
   cp .env.example .env
   ```

3. **Cài dependencies:**
   ```bash
   npm install
   ```

4. **Khởi chạy:**
   ```bash
   npm run dev
   ```
   *(Truy cập tại: `http://localhost:5173`)*

---

#### B. Chạy `admin-web` (Giao diện quản trị)

1. **Di chuyển vào thư mục `admin-web`:**
   ```bash
   cd frontend/admin-web
   ```

2. **Tạo file `.env` từ mẫu** (không cần Google Client ID — `admin-web` chỉ đăng nhập email/mật khẩu):
   ```bash
   cp .env.example .env
   ```

3. **Cài đặt dependencies:**
   ```bash
   npm install
   ```

4. **Khởi chạy:**
   ```bash
   npm run dev
   ```
   *(Truy cập tại: `http://localhost:5175`)*

---

## 3. Thử luồng đầy đủ

Cách nhanh nhất: dùng luôn 2 tài khoản dựng sẵn ở mục 0.1 qua form email/mật khẩu (nút
"hoặc" dưới nút Google) — không cần Google Client ID.

1. Mở `http://localhost:5173` → đăng nhập bằng `user.test@lms.local` / `User@12345` → vào
   **Danh mục sách** (đã có 6 cuốn sẵn) → mượn 1 cuốn → vào **Lịch sử mượn** → **Trả sách**
   (chuyển trạng thái "Đang chờ xác nhận").
2. Mở `http://localhost:5175` → đăng nhập bằng `admin.test@lms.local` / `Admin@12345` →
   **Yêu cầu trả sách** → **Xác nhận** khoản mượn vừa trả → quay lại `main-web`, tải lại
   **Lịch sử mượn** sẽ thấy trạng thái "Đã trả".
3. Ở `admin-web` → **Quản lý mượn/trả** để xem/đánh dấu quá hạn, báo mất, thu hồi sách; ở
   **Quản lý người dùng** để khóa/mở khóa, cấp/hạ quyền admin.

**Muốn thử bằng Google** (cần Client ID ở mục 0): bấm "Đăng nhập" → nút Google → đăng nhập
bằng email có trong `APP_BOOTSTRAP_ADMIN_EMAILS` để được cấp admin tự động (được tự động đẩy
sang `admin-web` nếu role là ADMIN).

**Muốn tạo thêm tài khoản mật khẩu mới**: bấm "Chưa có tài khoản? Đăng ký" ở `main-web`
(không được cấp admin tự động — chỉ email đăng nhập Google trong `APP_BOOTSTRAP_ADMIN_EMAILS`
mới được cấp). Muốn tài khoản đó có quyền admin thì đăng nhập `admin-web` bằng
`admin.test@lms.local` rồi vào **Quản lý người dùng** → **Cấp admin**.

**Quên mật khẩu**: chọn liên kết **Quên mật khẩu?** ở trang đăng nhập của một trong hai web, nhập email, rồi mở Mailpit `http://localhost:8025` để lấy liên kết. Liên kết có hiệu lực 30 phút và chỉ dùng một lần. Đổi mật khẩu hoặc đặt lại mật khẩu thu hồi các refresh session hiện có; cần đăng nhập lại.

**Chạy ngoài môi trường dev**: khóa JWT local chỉ có trong profile `dev`; profile này phải được chọn rõ ràng qua `run-dev.sh` hoặc `SPRING_PROFILES_ACTIVE=dev`. Khi triển khai, đặt `SPRING_PROFILES_ACTIVE=prod` (hoặc một profile khác `dev`) và cung cấp `JWT_SECRET` riêng tối thiểu 32 byte UTF-8. Backend từ chối khởi động nếu thiếu/weak key hoặc dùng khóa dev đã biết ngoài profile dev.

**Muốn thêm sách mới** (cần token admin):
```bash
TOKEN=$(curl -s -X POST http://localhost:8080/api/v1/public/auth/login \
  -H "Content-Type: application/json" \
  -d '{"email":"admin.test@lms.local","password":"Admin@12345"}' \
  | python3 -c "import json,sys; print(json.load(sys.stdin)['accessToken'])")

curl -X POST http://localhost:8080/api/v1/admin/books \
  -H "Authorization: Bearer $TOKEN" -H "Content-Type: application/json" \
  -d '{"title":"Tên sách","totalCopies":3}'
```

## 4. Chạy test backend

```bash
cd backend/src/lms
./mvnw clean test              # unit + web test, không cần Postgres chạy
./mvnw clean verify            # thêm báo cáo coverage: target/site/jacoco/index.html
```

Hai test trong `database/MigrationIntegrityTest` kiểm tra migration thật trên PostgreSQL: chạy
Flyway trên một database tạm (`lms_flyway_check`) rồi cho Hibernate `validate` đối chiếu schema
với entity, nên drift kiểu "entity map bảng/cột mà migration không tạo" sẽ làm test đỏ. Chúng
tự **skip** nếu không có biến môi trường, và cần role có quyền `CREATEDB` khi bật:

```bash
LMS_TEST_DB_URL='jdbc:postgresql://127.0.0.1:5433/lms_test' \
LMS_TEST_DB_USER=lms LMS_TEST_DB_PASSWORD=lms ./mvnw clean test
```

## 5. Nhận dạng trang PDF trong tab Dev

Chạy Spring với PostgreSQL trong Compose để Flyway tạo bảng lập chỉ mục. Đặt
`PAGE_MATCHING_TOKEN` thành cùng một giá trị bí mật trong môi trường của Spring
và Docker Compose. Có thể dùng `.env` cục bộ nếu dùng script khởi động của dự án.
Worker nghe tại `127.0.0.1:8092` và tải mô hình vào volume riêng ở lần chạy đầu.

Chạy từ `backend/src/lms`. Thay đường dẫn PDF bằng đường dẫn tuyệt đối mà Docker
truy cập được. Khi chạy Docker qua WSL, dùng đường dẫn dạng `/mnt/d/…`.

```bash
docker compose --profile page-matching up -d --build page-matching
docker compose --profile page-matching logs -f page-matching
docker compose --profile page-matching run --rm \
  -v "/absolute/path/to/giao-trinh.pdf:/input/document.pdf:ro" \
  page-matching python index_pdf.py /input/document.pdf --name "Giáo trình Kiểm thử Phần mềm"
```

Bản giáo trình kiểm thử có 340 trang tại
`backend/src/lms/samples/giao-trinh-kiem-thu-phan-mem.pdf`. Từ thư mục gốc của
repo, chạy lệnh dưới đây để chuẩn bị cả preview V6 và chỉ mục nhận dạng. Dùng
UUID của sách đã có bản preview trùng SHA-256 trong môi trường đang chạy.

```bash
python3 dev/index_preview.py BOOK_UUID backend/src/lms/samples/giao-trinh-kiem-thu-phan-mem.pdf \
  --local-jar backend/src/lms/target/lms-0.0.1-SNAPSHOT.jar
```

Chạy với cấu hình Java, Spring và Python của backend local sau khi PostgreSQL
và Flyway sẵn sàng. Lệnh chuẩn bị trang 1 trước và tiếp tục theo thứ tự trang.
Sau khi khởi động lại, chạy lại cùng lệnh để kiểm tra checksum và bổ sung
trang thiếu. Khi dữ liệu còn nguyên, kết quả cuối là `prepared=0` và
`pages=340 rebuilt=0`. Giữ volume của page-matching và thư mục
`APP_BOOK_PREVIEW_STORAGE_DIRECTORY` cùng với PostgreSQL. Số trang trong Dev
tính từ trang đầu của PDF.

Đăng nhập admin và vào **Dev** để tải JPEG hoặc PNG tối đa 10 MiB. Khi tìm được
trang, Dev hiển thị ảnh gốc cạnh ảnh nghi vấn. Ảnh chụp bị cắt quá sát hoặc có
nhiều trang phù hợp có thể cho kết quả chưa xác định.

Chọn chế độ **Căn chỉnh ảnh** để xem ảnh canonical cạnh ảnh nghi vấn đã đưa về
cùng hệ tọa độ. Vùng trong suốt nằm ngoài phần ảnh hợp lệ. Có thể tải mặt nạ
PNG riêng để dùng trong bước xử lý tiếp theo.

`POST /api/v1/admin/page-matching/alignments` nhận ảnh như endpoint nhận dạng. Khi
có phép biến đổi SIFT đã xác minh, kết quả `alignment` chứa PNG đã căn chỉnh,
PNG mặt nạ, homography từ ảnh đầu vào sau khi áp dụng hướng EXIF, vùng còn nhìn
thấy và góc, tỷ lệ hiệu chỉnh tại tâm ảnh. Mặt nạ có giá trị 255 ở pixel hợp
lệ và 0 nơi thiếu dữ liệu ảnh. Nó đánh dấu vùng có dữ liệu theo hình học,
còn vật che hoặc giao diện trình duyệt vẫn có thể xuất hiện trong vùng đó.

`dwtGrid` liệt kê các block đủ 128×128 px hợp lệ với hàng và cột tính từ 1,
tọa độ pixel tính từ 0. `space: preview` dùng kích thước bản đọc ghi trong
nhật ký, còn `space: canonical` dùng kích thước ảnh lập chỉ mục khi thiếu
thông tin bản đọc.

Chọn **Tiền xử lý ảnh** trong mục **Chế độ**, tải ảnh, rồi chọn **Chuẩn bị tiền
xử lý**. Sau khi Dev căn chỉnh ảnh, chọn các nhánh theo loại nhiễu và bấm
**Chạy bộ lọc đã chọn**. Mỗi nhánh nhận cùng PNG đã căn chỉnh và trả một PNG
có kích thước canonical và mặt nạ alpha ban đầu. Dev hiển thị từng phiên bản
riêng để đối chiếu.

API `POST /api/v1/admin/page-matching/documents/{documentId}/pages/{pageNumber}/preprocessings?method=...`
nhận PNG RGBA đã căn chỉnh có mặt nạ alpha nhị phân. Các giá trị `method` là
`notch`, `color`, `gamma`, `contrast`, `wiener`, `median`, `deblock` và
`esdnet`. Giới hạn đầu vào tiền xử lý là 25 MiB và 6 triệu pixel. Nhánh
ESDNet chạy trên vùng bao dữ liệu hợp lệ tối đa 2,5 triệu pixel.

Để cài nhánh ESDNet trên môi trường khác, lấy `model/nets.py` và
`uhdm_checkpoint.pth` từ [kho UHDM chính thức](https://github.com/CVMI-Lab/UHDM).
Đặt hai tệp trong cùng một thư mục, rồi chạy từ `backend/src/lms`.

```bash
docker compose --profile page-matching build page-matching
docker compose --profile page-matching run --rm -v "/absolute/model-dir:/artifacts" \
  page-matching python export_esdnet.py /artifacts/nets.py /artifacts/uhdm_checkpoint.pth /artifacts/esdnet.pt
docker compose --profile page-matching cp /absolute/model-dir/esdnet.pt page-matching:/models/esdnet.pt
```

Trong chế độ **Tiền xử lý ảnh**, chọn **Giải mã mã phiên** để giải mã từ ảnh
đã căn chỉnh và các phiên bản lọc tạo thành công. Decoder lấy kích thước raster
bản đọc từ dữ liệu đã lưu và chỉ bỏ phiếu trên các block DWT có đủ pixel hợp lệ.
Các trọng số cho ảnh không lọc, notch, hiệu chỉnh màu và Wiener lần lượt là
0,10, 0,40, 0,35 và 0,15. ESDNet có trọng số 0,20 và các nhánh còn lại dùng
0,15. Mỗi bit được quyết định theo tổng trọng số của các nhánh gửi lên.

Kết quả cần vượt kiểm tra pilot, Reed–Solomon và HMAC của encoder. Điểm tin
cậy là tỷ lệ đồng thuận có trọng số với codeword sau khi sửa lỗi, tính trung
bình trên các block được xác thực của mã đó. Dev chỉ hiện liên kết đến phiên
trong Nhật ký khi điểm đạt từ 80%, có một mã duy nhất và database có bản phát
đúng tài liệu và trang trong thời hạn lưu Nhật ký.

`POST /api/v1/admin/page-matching/decode/{documentId}/{pageNumber}` nhận
`multipart/form-data`, với phần `raw` bắt buộc và các phần tùy chọn mang tên
nhánh lọc. Tổng tải lên dùng chung giới hạn multipart của LMS.

Để chạy toàn bộ luồng, chọn **Bỏ phiếu** rồi tải ảnh lên. Dev dùng chỉ mục
hiện có để tìm trang và căn chỉnh, chạy bảy bộ lọc cổ điển độc lập trên cùng
ảnh căn chỉnh, rồi tự giải mã từ ảnh đó và các nhánh tạo thành công.
ESDNet có thể chọn riêng trong chế độ **Tiền xử lý ảnh**.

Chạy kiểm thử xác minh hình học trong worker bằng
`docker compose --profile page-matching run --rm page-matching python -m unittest test_matching`.

### Kết quả trên bộ ảnh cục bộ

Đối chiếu 15 ảnh trong `images-testcase` với bản giáo trình 340 trang. Các tên
dưới đây dùng tiền tố tên JPEG hoặc giờ trong tên PNG. Kết quả chỉ phản ánh
bộ ảnh này.

| Ảnh | Trang xuất hiện | Kết quả |
| --- | --- | --- |
| JPEG `1795872741914`, `1795872742523`, `1795872742749`, `1795872743026`, `1795872743297`, `1795872743531` | 6 | Xác minh trang 6 bằng SIFT |
| JPEG `1795872742111` | 7 | Xác minh trang 7 bằng SIFT |
| PNG `202933`, `202937` | 1 | Xác minh trang 1 khi SIFT và LightGlue cùng cho phép chiếu nhất quán |
| PNG `202944` | 3 | Xác minh trang 3 bằng SIFT |
| PNG `202949` | 4 | Xác minh trang 4 bằng SIFT |
| PNG `202957` | 5 | Xác minh trang 5 bằng SIFT |
| PNG `203001`, `203007` | 6 | Phần văn bản nhìn thấy quá nhỏ để xác minh |
| PNG `203012` | 5 và 6 | Chỉ phần thuộc trang 5 đủ bằng chứng hình học, xác minh trang 5 bằng SIFT |

---

## 6. Chạy AI Leak Predictor (`ai-leak-predictor`, cổng `6767`)

Chi tiết đầy đủ xem tại [backend/src/ai-leak-predictor/README.md](backend/src/ai-leak-predictor/README.md).

**Lần đầu cài đặt (chỉ làm 1 lần):**

```powershell
cd backend/src/ai-leak-predictor
pip install -r requirements.txt
copy .env.example .env   # mở .env và điền GEMINI_API_KEY (Linux/macOS dùng cp)
```

`.env.example` đã có sẵn `INTERNAL_API_KEY=dev-only-ai-leak-internal-key`, trùng khóa mặc định của
backend ở profile `dev`, nên chạy dev không cần cấu hình thêm. Ngoài dev: đặt cùng một giá trị ngẫu
nhiên cho `INTERNAL_API_KEY` (AI service) và `AI_LEAK_INTERNAL_API_KEY` (backend).

**Các lần sau (đã cài xong — đảm bảo PostgreSQL ở mục 1 đang chạy):**

Service đọc thẳng các bảng `book_preview_session`, `book_preview_event` (Flyway V18–V21) của LMS. DB còn ở phiên bản
cũ thì chạy backend LMS một lần trước để Flyway nâng schema (tới V25), nếu không phân tích sẽ trả `503`.

```powershell
cd backend/src/ai-leak-predictor
python -m uvicorn app.main:app --host 127.0.0.1 --port 6767 --reload
```

- Service chỉ nghe `127.0.0.1` và không bật CORS: `admin-web` gọi qua backend tại
  `POST /api/v1/admin/leak-investigations` (cần token ADMIN, giới hạn 5 lần/phút/admin);
  backend chuyển tiếp sang `6767` kèm header `X-Internal-Api-Key`. Backend và AI service phải chạy
  trên cùng máy (hoặc đặt `AI_LEAK_BASE_URL`).
- Dùng trên giao diện: `admin-web` → **Truy vết rò rỉ** → ô **Xếp hạng nghi vấn** dưới mỗi kết quả truy vết (hoặc
  ở token tìm được bằng mã CNR). Mỗi lần chạy được LMS lưu lại; mục **Lịch sử xếp hạng nghi vấn** cùng trang mở lại
  kết quả cũ mà không cần AI service. Công thức và cách đọc bảng: `LEAK_GUIDE.md` mục 5.
- Swagger UI: `http://localhost:6767/docs`
- Health check: `GET http://localhost:6767/health`
- Chạy test: `python -m pytest -v`

## Dữ liệu giả để thử (chỉ dùng local/dev)

Chạy lại được nhiều lần; mỗi lệnh xóa dữ liệu cũ của nick giả rồi tạo lại, mốc thời gian tính từ lúc chạy.

Cách nhanh nhất là để script nạp cả hai bộ (hệ thống đã chạy thì script chỉ nạp seed, không khởi động lại gì):

```powershell
.\run-all.ps1 -Seed        # nạp dữ liệu demo
.\run-all.ps1 -Restart     # dừng rồi chạy lại (sau khi thêm migration hoặc đổi .env)
```

Hoặc nạp riêng từng bộ:

```powershell
# 10 độc giả trên 1 sách: kịch bản nhất quán / mâu thuẫn của xếp hạng nghi vấn
docker compose -f backend/src/lms/docker-compose.yml exec -T postgres psql -U lms -d lms -v ON_ERROR_STOP=1 < dev/seed-leak-demo.sql
# 24 độc giả trên 6 sách: thêm mượn/trả, đánh giá và khiếu nại ở nhiều trạng thái
docker compose -f backend/src/lms/docker-compose.yml exec -T postgres psql -U lms -d lms -v ON_ERROR_STOP=1 < dev/seed-more-demo.sql
```
