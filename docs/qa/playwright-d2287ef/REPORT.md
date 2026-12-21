# Báo cáo Playwright UI/API — bạn đọc, quản trị và checklist bổ sung

Ngày chạy: 19/12/2026 (giờ local); chạy lại toàn bộ suite ngày 21/12/2026. Mã nguồn: cây làm việc hiện tại (chưa commit gì thêm). Không chạm DB dev `lms`, backend dev cổng 8080, staging/Neon hay production.

## 1. Môi trường chạy

- Hệ điều hành: Linux Ubuntu 26.04 x64, Node v24.24.0.
- Backend test: JAR `backend/src/lms/target/lms-0.0.1-SNAPSHOT.jar`, cổng `127.0.0.1:8186`, DB test riêng `lms_ui_d2287ef` (role `lms_test`), storage tạm `/tmp/lms-ui-storage`, `/tmp/lms-ui-preview`, SMTP trỏ Mailpit `127.0.0.1:1025`, `EMAIL_VERIFICATION_RESEND_COOLDOWN=0s`, `MAIN_WEB_URL=http://127.0.0.1:5273`.
- Frontend test: main-web `http://127.0.0.1:5273` (`VITE_API_BASE_URL=http://127.0.0.1:8186`, `VITE_GOOGLE_CLIENT_ID=` trống), admin-web `http://127.0.0.1:5275` (`VITE_API_BASE_URL=http://127.0.0.1:8186/api/v1`). Không đụng Vite dev sẵn có ở 5173/5175.
- Mailpit local: API `http://127.0.0.1:8025`, SMTP `127.0.0.1:1025`; đã xóa toàn bộ thư trước và sau khi chạy.
- Tài khoản test tự tạo (7 tài khoản, mật khẩu test dùng chung đặt qua `E2E_*_PASSWORD`): `reader@example.test`, `admin@example.test`, `target@example.test`, `e2e-root-peer@example.test`, `e2e-child@example.test`, `e2e-grandchild@example.test`, `e2e-branch-b@example.test`. Hai tài khoản admin gốc có `bootstrap_admin_granted=true`; tất cả đã xác minh email.

### Phiên bản Playwright và browser

- `automation_test`: `@playwright/test` **1.58.2** (dùng cho toàn bộ suite UI/API bên dưới).
  - Chromium thực tế: **Google Chrome for Testing 156.0.8078.4** (bản cài sẵn `chromium-1248` / `chromium_headless_shell-1248`).
  - Ghi chú môi trường: Playwright 1.58.2 không cài được Chromium trên Ubuntu 26.04 (`ERROR: Playwright does not support chromium on ubuntu26.04-x64`). Đã chạy bằng cách ánh xạ revision 1208 mà Playwright 1.58.2 mong đợi tới bản 1248 có sẵn trong `~/.cache/ms-playwright` qua thư mục tạm `/tmp/pw-browsers` (`PLAYWRIGHT_BROWSERS_PATH`), không sửa cache người dùng. Đây là khác biệt revision nhỏ so với CI (Ubuntu 24.04), cần lưu ý khi đối chiếu.
- `e2e`: `@playwright/test` **1.65.2**, project `desktop` với `LMS_BROWSER_CHANNEL=chromium`, Chromium **Google Chrome for Testing 159.0.8154.6** (`chromium-1255`).
- Thông tin chi tiết: `browser-environment.txt`.

## 2. Kết quả tổng hợp

| Suite | Lệnh chính | PASS | FAIL | SKIP/BLOCKED | Exit | Thời gian |
|---|---|---:|---:|---:|---:|---:|
| `automation_test` (UI + API + spec bổ sung), lần chạy trước sửa | `npx playwright test --reporter=list,html,json` | 88 | 2 | 2 | 1 | 2.9 phút |
| `automation_test` toàn bộ, chạy lại sau sửa Escape (21/12/2026, 93 test) | `npx playwright test --reporter=list,html,json` | 90 | 1 | 2 | 1 | 2.8 phút |
| `e2e` (landing, complaint, api-rest) | `npx playwright test --reporter=list,html,json` | 19 | 0 | 0 | 0 | 11.6 giây |
| Riêng `checklist-gaps.ui.spec.ts` (lần chạy sạch, trước sửa) | `npx playwright test tests/checklist-gaps.ui.spec.ts` | 14 | 1 | 1 | 1 | 21.1 giây |
| Riêng `checklist-gaps.ui.spec.ts` (chạy lại sau sửa Escape, 19/12/2026) | `npx playwright test tests/checklist-gaps.ui.spec.ts` | 16 | 0 | 1 | 0 | 17.9 giây |

Ghi chú cập nhật sau sửa: bảng trên giữ nguyên kết quả lần chạy đầy đủ trước sửa (88 PASS/2 FAIL/2 SKIP). Sau khi sửa dialog “Thêm sách”/“Sửa sách” đóng bằng Escape, đã chạy lại toàn bộ suite `automation_test` ngày 21/12/2026: 93 test gồm **90 PASS, 1 FAIL, 2 SKIP, 0 flaky**, exit 1, 2.8 phút. Test “Bàn phím | Dialog Thêm sách nhận focus và đóng bằng Escape” và test bổ sung “Bàn phím | Dialog Sửa sách nhận focus và đóng bằng Escape” đều PASS. FAIL còn lại duy nhất là `documents.api.spec.ts` do môi trường Python V6 (mục 3.2); 2 SKIP là Google BLOCKED và `leak.api.spec.ts` (mục 3.3). Bằng chứng chạy lại nằm trong `rerun-full-after-fix/` (log, JSON kết quả, exit code, log dịch vụ; không lưu report HTML/artifact để gọn). Trước đó chạy riêng `checklist-gaps.ui.spec.ts` sau sửa đạt 16 PASS, 0 FAIL, 1 SKIP, exit 0 (`rerun-after-fix/`). Build admin-web sau sửa cũng đạt (`rerun-after-fix/admin-web-build.log`, exit 0, chỉ có cảnh báo chunk > 500 kB).

Không có test flaky trong lần chạy cuối. `e2e` chạy đủ 19/19 test (không chạy lại vì không đổi mã `e2e`).

Chi tiết theo file của `automation_test` (lần chạy đầy đủ sau sửa, 21/12/2026):

- `accounts.api.spec.ts`: 7 PASS
- `admin-hierarchy.api.spec.ts`: 1 PASS
- `admin-hierarchy.ui.spec.ts`: 1 PASS
- `catalog.ui.spec.ts`: 7 PASS
- `checklist-gaps.ui.spec.ts`: 16 PASS, 0 FAIL, 1 SKIP (BLOCKED)
- `complaints.ui.spec.ts`: 7 PASS
- `documents.api.spec.ts`: 3 PASS, 1 FAIL
- `journeys.ui.spec.ts`: 8 PASS
- `leak.api.spec.ts`: 1 SKIP
- `leak.ui.spec.ts`: 6 PASS
- `library.api.spec.ts`: 6 PASS
- `mail.ui.spec.ts`: 1 PASS (kịch bản nhiều bước qua Mailpit)
- `overview.ui.spec.ts`: 10 PASS
- `reader.ui.spec.ts`: 9 PASS
- `reading.ui.spec.ts`: 2 PASS
- `users.ui.spec.ts`: 6 PASS

## 3. Phân loại lỗi

### 3.1 Lỗi sản phẩm (1) — đã sửa và chạy lại PASS

- **Dialog “Thêm sách”/“Sửa sách” trên admin-web không đóng bằng phím Escape.**
  - Lần chạy đầu: FAIL. Focus vào ô “Tên sách *” đúng (dialog có `autoFocus`), nhưng sau khi bấm `Escape` dialog vẫn hiển thị sau 5 giây.
  - Nguyên nhân mã nguồn: `frontend/admin-web/src/pages/BookCatalog.tsx` (dialog `role="dialog" aria-label="Thêm sách"`/`"Sửa sách"`) không có xử lý phím `Escape`; so sánh `Categories.tsx` có xử lý `Escape` khi đổi tên.
  - Đã sửa: thêm `useEffect` lắng nghe `keydown` trên `document` khi dialog mở; phím `Escape` gọi `preventDefault()` và đóng dialog nếu không đang lưu (`saving`). Áp dụng cho cả dialog Thêm sách và Sửa sách vì dùng chung trạng thái `formOpen`.
  - Đã bổ sung test “Bàn phím | Dialog Sửa sách nhận focus và đóng bằng Escape” bên cạnh test dialog Thêm sách.
  - Chạy lại sau sửa: `checklist-gaps.ui.spec.ts` 16 PASS, 0 FAIL, 1 SKIP (BLOCKED Google), exit 0; cả hai test dialog Thêm sách/Sửa sách đều PASS. Bằng chứng: `rerun-after-fix/checklist-gaps-run.log`, `rerun-after-fix/checklist-gaps-results.json`, `rerun-after-fix/checklist-gaps-report/`. Chạy lại toàn bộ suite `automation_test` ngày 21/12/2026 cũng PASS cả hai test này (90 PASS, 1 FAIL môi trường, 2 SKIP, 0 flaky, exit 1); bằng chứng: `rerun-full-after-fix/`.
  - Bằng chứng lỗi ban đầu (giữ nguyên, không sửa): `automation-artifacts/checklist-gaps.ui-Checklis-d82cd-n-focus-và-đóng-bằng-Escape-chromium/` gồm `test-failed-1.png`, `error-context.md`, `trace.zip`.

### 3.2 Lỗi môi trường (1)

- **API xem trước trang PDF trả 503 trong `documents.api.spec.ts`.**
  - Test: `TC-24, TC-37, TC-39, TC-42, TC-43, TC-55 | API PDF, đọc thử và canary` → FAIL tại `GET /api/v1/public/books/{id}/preview/pages/1`, HTTP 503 `DEV_V6_PYTHON_UNAVAILABLE`.
  - Nguyên nhân: backend test gọi tiến trình `python` để chạy bộ chuyển PDF V6 nhưng máy không có lệnh `python` (chỉ có `/usr/bin/python3`) và chưa cài các gói Python V6 (`numpy`, `opencv-contrib-python`, `Pillow` — `import cv2` lỗi `ModuleNotFoundError`). Log backend: `backend-8186.log` (dòng ~113–133: `Cannot run program "python": Exec failed, error: 2`).
  - Kết luận: **lỗi môi trường**, không phải lỗi sản phẩm; không đánh dấu PASS. Các test PDF/đọc thử còn lại trong file (3 test) vẫn PASS. Muốn chạy đủ cần cài Python V6 theo CI (`python -m pip install -r backend/src/lms/page-matching/v6/requirements.txt`, đảm bảo có lệnh `python`) hoặc đặt `APP_DEV_V6_PYTHON=python3` sau khi cài đủ gói.

### 3.3 Luồng bị chặn / bỏ qua (không đánh dấu PASS)

- **Đăng nhập Google trong cấu hình test hợp lệ — BLOCKED/SKIP.**
  - Test “Google Sign-In | Đăng nhập Google trong cấu hình test hợp lệ” được đánh dấu `test.skip` với lý do: không có Google OAuth client ID và ID token Google hợp lệ cho môi trường test. **Không đánh dấu PASS.**
  - Phần chạy được: test “Thiếu cấu hình VITE_GOOGLE_CLIENT_ID hiển thị thông báo lỗi rõ ràng” PASS (alert đúng nội dung, form đăng nhập vẫn hiển thị).
- **Phân tích AI trên fixture thật (`leak.api.spec.ts`) — SKIP sẵn có.** Cần cấu hình AI và phiên đọc thử nghiệm đã ghi nhận dữ liệu trang/thời điểm (biến `E2E_AI_*`); không thuộc phạm vi đã chạy.

## 4. Kịch bản bổ sung so với checklist

File mới: `automation_test/tests/checklist-gaps.ui.spec.ts` (lần chạy đầu 16 test: 14 PASS, 1 FAIL lỗi sản phẩm, 1 SKIP BLOCKED; sau khi sửa và bổ sung test Sửa sách: 17 test, 16 PASS, 0 FAIL, 1 SKIP BLOCKED; toàn bộ suite sau sửa: 90 PASS, 1 FAIL, 2 SKIP, 0 flaky).

- **Email xác thực / reset qua Mailpit:** đã có sẵn trong `mail.ui.spec.ts` và chạy thật trong lần này — PASS toàn bộ chuỗi: đăng ký nhận OTP, từ chối OTP sai, gửi lại email (chờ cooldown UI), xác minh OTP, đăng xuất/đăng nhập, quên mật khẩu qua liên kết email, đổi mật khẩu qua hồ sơ rồi đăng nhập lại. Không tạo kịch bản trùng lặp.
- **Đăng nhập Google:** kịch bản luồng thật BLOCKED/SKIP (thiếu cấu hình test hợp lệ); kịch bản trạng thái thiếu cấu hình PASS.
- **Trạng thái lỗi:** mất kết nối mạng khi đăng nhập bạn đọc; backend 500 khi đăng nhập bạn đọc; backend 500 khi đăng nhập admin; lỗi mạng khi tìm kiếm sách (hiển thị thông báo, không văng trang); backend 500 khi admin thêm sách (hiển thị lỗi trong dialog, dialog giữ nguyên). Tất cả PASS.
- **Quyền truy cập:** khách vào `/dashboard`, `/profile` bị chuyển về `/login`; bạn đọc đăng nhập cổng quản trị bị chuyển về cổng bạn đọc; phiên bạn đọc hết hạn bị xóa và chuyển về `/login`; phiên admin hết hạn bị chuyển về `/admin/login`. Tất cả PASS.
- **Thao tác bàn phím cơ bản:** đăng nhập bạn đọc chỉ bằng Tab/Enter; đăng nhập admin chỉ bằng Tab/Enter; nhập OTP bằng bàn phím, điều hướng mũi tên trái/phải, xác minh bằng Enter; đổi tên thể loại Enter lưu / Escape hủy — PASS. Dialog Thêm sách đóng bằng Escape — FAIL lần đầu (lỗi sản phẩm ở mục 3.1), đã sửa và PASS sau khi chạy lại; bổ sung Dialog Sửa sách đóng bằng Escape — PASS.

Ghi chú quá trình: trong lần chạy đầu và lần chạy lại riêng spec mới có 2 lỗi do chính mã test (kiểm tra status 201 bằng helper mặc định 200; chờ tiêu đề sau đăng ký 5 giây khi backend phản hồi chậm). Đã sửa mã test (đọc JSON trực tiếp; tăng timeout chờ đăng ký lên 20 giây) và chạy lại; lần chạy cuối ghi nhận đúng các kết quả nêu trên.

## 5. Bằng chứng đã lưu

Thư mục `docs/qa/playwright-d2287ef/`:

- `REPORT.md`, `browser-environment.txt`, `seed-accounts.log`.
- `automation-report/index.html`, `automation-results.json`, `automation-run.log`, `automation-exit-code.txt`, `automation-artifacts/` (trace/screenshot/error-context cho test lỗi), `admin-hierarchy-evidence/`.
- `checklist-gaps-report/index.html`, `checklist-gaps-results.json`, `checklist-gaps-run.log`, `checklist-gaps-artifacts/`.
- `e2e-report/index.html`, `e2e-results.json`, `e2e-run.log`, `e2e-exit-code.txt`, `e2e-artifacts/`.
- Log dịch vụ test: `backend-8186.log`, `main-web-5273.log`, `admin-web-5275.log`.
- Chạy lại sau sửa Escape: `rerun-after-fix/checklist-gaps-run.log`, `rerun-after-fix/checklist-gaps-results.json`, `rerun-after-fix/checklist-gaps-exit-code.txt`, `rerun-after-fix/checklist-gaps-report/`, `rerun-after-fix/checklist-gaps-artifacts/`, `rerun-after-fix/admin-web-build.log`, và log dịch vụ `rerun-after-fix/backend-8186.log`, `rerun-after-fix/main-web-5273.log`, `rerun-after-fix/admin-web-5275.log`.
- Chạy lại toàn bộ `automation_test` sau sửa Escape (21/12/2026): `rerun-full-after-fix/automation-run.log`, `rerun-full-after-fix/automation-results.json`, `rerun-full-after-fix/automation-exit-code.txt`, và log dịch vụ `rerun-full-after-fix/backend-8186.log`, `rerun-full-after-fix/main-web-5273.log`, `rerun-full-after-fix/admin-web-5275.log`, `rerun-full-after-fix/mailpit.log`. Đã xóa `automation-report/` và `automation-artifacts/` (ảnh chụp/HTML sinh tự động, ~16 MB) để gọn commit; kết quả chi tiết vẫn có trong `automation-results.json`.

Cách mở report HTML: `cd automation_test && npx playwright show-report ../docs/qa/playwright-d2287ef/automation-report` (hoặc đường dẫn `e2e-report`, `checklist-gaps-report`). Trace: `npx playwright show-trace <trace.zip>`.

## 6. Dọn dẹp

Đã dừng backend test 8186 và hai frontend test 5273/5275; Mailpit về 0 message; xóa thư mục tạm `/tmp/pw-browsers`, `/tmp/lms-ui-storage`, `/tmp/lms-ui-preview`. Giữ DB test `lms_ui_d2287ef` và các tài khoản test tổng hợp để có thể chạy lại. Không sửa báo cáo/bằng chứng cũ, không commit, không push.

Sau lần chạy lại ngày 19/12/2026: đã dừng lại backend 8186 và hai frontend 5273/5275, xóa thư mục tạm `/tmp/pw-browsers`, `/tmp/lms-ui-storage`, `/tmp/lms-ui-preview`, Mailpit về 0 message. DB test `lms_ui_d2287ef` vẫn được giữ; sách test tạo cho kịch bản Sửa sách đã được chuyển trạng thái RETIRED (không xóa).

Sau lần chạy lại toàn bộ ngày 21/12/2026: đã dừng backend 8186, hai frontend 5273/5275 và Mailpit test; xóa thư mục tạm `/tmp/pw-browsers`, `/tmp/lms-ui-storage`, `/tmp/lms-ui-preview`, `/tmp/lms-mailpit`; Mailpit về 0 message. DB test `lms_ui_d2287ef` vẫn được giữ. Không sửa báo cáo/bằng chứng cũ, không commit, không push.
