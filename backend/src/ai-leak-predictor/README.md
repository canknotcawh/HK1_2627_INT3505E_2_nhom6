# AI Leak Predictor (`ai-leak-predictor`)

Microservice Python (FastAPI, cổng mặc định `6767`, **chỉ nghe `127.0.0.1`**) dự đoán người dùng có nguy cơ cao làm rò rỉ tài liệu PDF trong hệ thống LMS. Service đọc dữ liệu hành vi đáng ngờ từ PostgreSQL (chế độ read-only), tính điểm Re(w) cho từng người đọc (thang 0–100, xem mục 1.3), xếp hạng theo điểm đó, rồi gọi Gemini API để bổ sung nhận định (mức rủi ro, độ tin cậy, lý do) cạnh điểm và trả về JSON structured schema. Gemini không đổi được thứ tự. Model chính là `gemini-3.1-flash-lite`; khi model bị quá tải hoặc giới hạn lượt gọi thì tự chuyển sang model dự phòng (xem mục 1.1).

## 1. Cài đặt & cấu hình lần đầu (chỉ làm 1 lần)

Di chuyển vào thư mục `backend/src/ai-leak-predictor`, cài dependency trực tiếp và tạo `.env`:

```powershell
cd backend/src/ai-leak-predictor
pip install -r requirements.txt
copy .env.example .env   # mở .env và điền GEMINI_API_KEY (Linux/macOS dùng cp)
```

Hoặc cài dạng editable package thay cho `pip install -r requirements.txt`:

```powershell
cd backend/src/ai-leak-predictor
pip install -e ".[dev]"
```

Các biến quan trọng trong `.env`:

| Biến | Mặc định | Ý nghĩa |
|---|---|---|
| `APP_HOST` | `127.0.0.1` | Host lắng nghe khi chạy `python -m app.main` (chỉ loopback, xem mục 1.2) |
| `APP_PORT` | `6767` | Cổng chạy service |
| `INTERNAL_API_KEY` | *(trống)* | Khóa nội bộ dùng chung với LMS backend (`AI_LEAK_INTERNAL_API_KEY`). Để trống thì mọi lời gọi `/api/v1/leak-analyses` và `/api/v1/watermark-readings` bị từ chối (`503`). Dev: `dev-only-ai-leak-internal-key` |
| `DB_HOST` / `DB_PORT` | `localhost` / `5433` | PostgreSQL của LMS |
| `DB_NAME` / `DB_USER` / `DB_PASSWORD` | `lms` / `lms` / `lms` | Thông tin kết nối DB (chỉ đọc) |
| `GEMINI_API_KEY` | *(trống)* | API key lấy từ Google AI Studio |
| `GEMINI_MODEL` | `gemini-3.1-flash-lite` | Model Gemini chính dùng để nhận định & giải thích |
| `GEMINI_FALLBACK_MODELS` | `gemini-3.8-flash,gemini-3.5-flash-lite` | Model dự phòng, thử lần lượt khi model trước bị quá tải (xem mục 1.1) |
| `GEMINI_TIMEOUT_SECONDS` | `20` | Timeout cho mỗi lần gọi một model |
| `DEFAULT_LOOKBACK_DAYS` | `30` | Cửa sổ mặc định khi không truyền `from` |
| `DEFAULT_TOP_K` | `10` | Số người tối đa trong kết quả (và gửi cho Gemini) |
| `DEDUP_SECONDS` | `2` | Khử trùng lặp cùng nhóm hành vi trong `N` giây |
| `SESSION_GAP_MINUTES` | `30` | Khoảng nghỉ tách phiên cho `security_event_log` ngoài token |
| `CONTEXT_MULTI_IP_MIN` / `CONTEXT_MULTI_IP_POINTS` | `3` / `3` | Điểm ngữ cảnh: đọc từ ít nhất `N` IP khác nhau thì cộng thêm điểm (đặt `0` để tắt) |
| `CANARY_MATCH_POINTS` | `40` | Điểm bằng chứng cộng cho người mà mã canary trên ảnh rò trỏ tới (0 = tắt). Chỉ là một bằng chứng, không ghim hạng |
| `CONFLICT_SCORE_MARGIN` | `10` | Người khác vượt điểm người khớp canary từ ngưỡng này (thang 0–100) là **mâu thuẫn**, thấp hơn là **cần xem lại** |
| `VIEWED_PAGE_POINTS` | `10` | Điểm cho người đã xem đúng trang trong ảnh; chỉ tính khi request có `page_number` và có dữ liệu xem trang |
| `NEAR_CAPTURE_POINTS` / `NEAR_CAPTURE_MINUTES` | `3` / `60` | Điểm cho người có hoạt động đọc trong `N` phút trước đến 5 phút sau `captured_at`; chỉ tính khi request có `captured_at` |
| `DENSE_PAGING_POINTS` / `DENSE_PAGING_PAGES` / `DENSE_PAGING_SECONDS` | `3` / `10` / `60` | Điểm cho người xem từ `PAGES` trang khác nhau trong `SECONDS` giây |
| `ACTION_WEIGHTS` / `ACTION_CAPS` | *(trống)* | JSON ghi đè hệ số / trần của một số nhóm, ví dụ `{"screenshot": 6}` (xem mục 1.3) |
| `SCORE_BAND_MEDIUM` / `SCORE_BAND_HIGH` / `SCORE_BAND_CRITICAL` | `10` / `25` / `50` | Ngưỡng dưới của các mức rủi ro trên thang Re(w) 0–100 (phải tăng dần); dưới `SCORE_BAND_MEDIUM` là `LOW`. Dùng để so với nhận định của AI |

### 1.1. Cơ chế model dự phòng

Service thử lần lượt `GEMINI_MODEL` rồi tới từng model trong `GEMINI_FALLBACK_MODELS` (bỏ trùng, giữ thứ tự):

```
gemini-3.1-flash-lite  →  gemini-3.8-flash  →  gemini-3.5-flash-lite
```

- **Chỉ chuyển model khi lỗi tạm thời**: thông báo lỗi chứa `503`, `429`, `service_unavailable`, `high demand`, `rate limit` hoặc `timeout`. Mỗi lần chuyển đều ghi một dòng `WARNING` (`Gemini model ... unavailable, trying next fallback: ...`) ra log của uvicorn.
- Lỗi khác (sai API key, tên model không tồn tại, JSON trả về sai schema...) thì **dừng ngay** và trả `503`, không thử model tiếp theo.
- Trường `model` trong response là **model thực sự đã trả lời**, có thể khác `GEMINI_MODEL`.
- Thực tế đã gặp (03/12/2026): `gemini-4-hydrogen` và `gemini-3.8-flash` cùng trả `503 service_unavailable` (*"currently experiencing high demand"*). Đây là quá tải tạm thời phía Google, không phải lỗi cấu hình: cả hai model đều có trong `models.list()` của API key. Lúc đó request được `gemini-3.5-flash-lite` trả lời.

### 1.2. Xác thực: chỉ LMS backend được gọi

```
admin-web ──Bearer JWT──▶ LMS /api/v1/admin/leak-investigations ──X-Internal-Api-Key──▶ ai-leak-predictor 127.0.0.1:6767
                          (Spring: verify JWT, đọc lại role/status từ DB, ROLE_ADMIN,
                           hạn mức 5 lần/phút/admin, log audit)
```

- Trình duyệt **không gọi thẳng** service này nữa, nên service không bật CORS.
- `POST /api/v1/leak-analyses` bắt buộc header `X-Internal-Api-Key` trùng `INTERNAL_API_KEY`: thiếu hoặc sai thì `401`; service chưa cấu hình key thì `503` (fail closed).
- `GET /health` vẫn public (không chứa dữ liệu người dùng), có trường `internal_api_key_configured` để kiểm tra nhanh.
- Phía LMS cấu hình trong `application.yaml` (`app.ai-leak.*`): `AI_LEAK_BASE_URL` (mặc định `http://127.0.0.1:6767`), `AI_LEAK_INTERNAL_API_KEY` (profile `dev` có sẵn `dev-only-ai-leak-internal-key`), `AI_LEAK_READ_TIMEOUT` (`90s`), `AI_LEAK_ANALYZE_PER_MINUTE` (`5`).

### 1.3. Điểm Re(w)

`Re(w) = Σ min(số lần, trần) × hệ số + điểm ngữ cảnh`, trần tính trên toàn bộ khoảng thời gian của mỗi người (nhiều phiên ngắn không cộng dồn vượt trần). Điểm trả về `deterministic_score = Re(w) / Re_max × 100`, với `Re_max` là tổng `hệ số × trần` của mọi nhóm cộng mọi điểm ngữ cảnh (mặc định 69 + 3 = 72). Bảng theo `LEAK_GUIDE.md` mục 5.2:

| Nhóm | Nguồn | Hệ số | Trần |
|---|---|---|---|
| `watermark-tamper` | `WATERMARK_TAMPERED` | 8 | 2 |
| `screenshot` | PrtSc, Snipping Tool khi Win+Shift kèm mất focus (`SCREENSHOT_ATTEMPT`, `screenshot-key`). Chỉ giữ Win+Shift thì không tính | 5 | 3 |
| `devtools` | `DEVTOOLS_DETECTED` | 4 | 2 |
| `print` | Ctrl+P, `PRINT_ATTEMPT` | 3 | 2 |
| `copy` / `select-all` | Ctrl+C, copy / Ctrl+A | 2 | 3 |
| `save` | Ctrl+S, Ctrl+U | 2 | 2 |
| `devtools-shortcut` / `right-click` | F12, Ctrl+Shift+I/J/C / chuột phải | 1 | 3 |
| `blur` | Rời cửa sổ (`PREVIEW_FOCUS_LOST`). Không tính nếu cách lần chụp màn hình không quá 5 giây | 0,5 | 4 |

Điểm ngữ cảnh (trả trong `context_points`, tách khỏi `breakdown`):

| Khoản | Điểm | Điều kiện |
|---|---|---|
| `multi-ip` | +3 | Đọc từ ít nhất 3 IP khác nhau. IP lấy từ mọi sự kiện đọc (mở, đóng, tải lại, đáng ngờ) và `security_event_log`; không dùng `canary_access` vì bảng đó chỉ lưu IP đã băm |

Các khoản ngữ cảnh khác trong `LEAK_GUIDE.md` (đã xem đúng trang trong ảnh rò, đọc gần thời điểm ảnh rò, đọc dồn nhiều trang) chưa có dữ liệu nên chưa tính.

Nguồn sự kiện: `canary_reading_event` (bỏ qua các dòng LMS sao chép từ `security_event_log`, dạng `SCREENSHOT_ATTEMPT: ...`), `security_event_log`, và `book_preview_event` của các phiên đọc thử PDF **không** gắn canary token (phiên có canary token đã được LMS sao sang `canary_reading_event`). Nhờ vậy mỗi hành vi chỉ được đếm một lần.

Người đọc sách trong phạm vi nhưng không có hành vi đáng ngờ vẫn có trong kết quả với điểm 0, xếp cuối. Nếu mọi người đều 0 điểm thì không gọi Gemini.

## 2. Chạy service (các lần sau chỉ cần chạy mục này)

Đảm bảo PostgreSQL (`docker compose up -d` trong `backend/src/lms`) đang chạy, sau đó tại thư mục `backend/src/ai-leak-predictor`:

```powershell
cd backend/src/ai-leak-predictor
python -m uvicorn app.main:app --host 127.0.0.1 --port 6767 --reload
```

- Swagger UI: `http://localhost:6767/docs`
- Health check: `GET http://localhost:6767/health`

## 3. API Endpoints

### `GET /health`
Kiểm tra trạng thái service, model chính, danh sách model dự phòng và xem `GEMINI_API_KEY` đã được nạp hay chưa:

```json
{
  "status": "ok",
  "service": "ai-leak-predictor",
  "port": 6767,
  "model": "gemini-3.1-flash-lite",
  "fallback_models": ["gemini-3.8-flash", "gemini-3.5-flash-lite"],
  "gemini_configured": true,
  "internal_api_key_configured": true
}
```

### `POST /api/v1/leak-analyses`
> Admin-web (ô **Xếp hạng nghi vấn** trên trang **Truy vết rò rỉ**) gọi qua LMS: `POST http://localhost:8080/api/v1/admin/leak-investigations` (Bearer token admin), cùng body/response như dưới, nhưng nhận `direct_match_token_id` thay cho `direct_match_user_ids`. Gọi thẳng cổng `6767` cần header `X-Internal-Api-Key`.
>
> LMS lưu mỗi lần phân tích thành công vào bảng `leak_investigation` (Flyway V25) và trả `201` kèm header `Location` (lưu lỗi thì vẫn trả kết quả với `200`). Xem lại không cần service này: `GET /api/v1/admin/leak-investigations?page=&bookId=` và `GET /api/v1/admin/leak-investigations/{id}` (trường `result` là nguyên response bên dưới).

Phân tích hành vi đáng ngờ của các tài khoản đã xác thực (`user_id IS NOT NULL`) trong cửa sổ thời gian.

**Request body (tất cả đều tùy chọn; có thể gửi `{}`):**

```json
{
  "from": "2026-11-23T00:00:00Z",
  "to": "2026-11-30T23:59:59Z",
  "book_id": null,
  "top_k": 10,
  "direct_match_user_ids": [],
  "page_number": 12,
  "captured_at": "2026-11-29T14:05:00Z"
}
```

`page_number` (1..100000) và `captured_at` mô tả ảnh rò, đều tùy chọn (endpoint admin nhận cùng tên). Có `page_number` thì người đã xem đúng trang đó được cộng `viewed-page`; có `captured_at` thì người đọc gần thời điểm đó được cộng `near-capture-time`. Thiếu đầu vào hoặc chưa có dữ liệu xem trang (sự kiện `PAGE_VIEW` của bản đọc PDF trong `canary_reading_event`, `book_preview_distribution` của bản đọc thử) thì bằng chứng đó không tính, không nằm trong mẫu số `Re_max`, và hiện trong `unavailable_evidence` kèm `reason`. Response trả lại `image_signals` (`page_number`, `captured_at`).

`direct_match_user_ids` (tối đa 10, UUID): người đọc mà mã canary trên ảnh rò trỏ tới. LMS tra canary token (`direct_match_token_id` ở endpoint admin) ra người đọc rồi gửi id sang đây; token không rời LMS. Những người này được cộng bằng chứng `canary-match` (`CANARY_MATCH_POINTS`), đứng đầu kết quả với `direct_match: true` và không tính vào `top_k`, kể cả khi không có hoạt động nào trong khoảng thời gian. Điểm của họ vẫn trung thực: người khác điểm cao hơn thì hai bên được gắn `conflict_flag` và `consistency` ở cấp tổng là `review` hoặc `conflict`.

**Ví dụ gọi bằng PowerShell:**

```powershell
Invoke-RestMethod -Method Post `
  -Uri "http://127.0.0.1:6767/api/v1/leak-analyses" `
  -Headers @{ "X-Internal-Api-Key" = "dev-only-ai-leak-internal-key" } `
  -ContentType "application/json" `
  -Body '{"top_k": 10}' | ConvertTo-Json -Depth 6
```

**Response mẫu (`200 OK`):**

```json
{
  "window": {
    "from": "2026-11-23T10:00:00Z",
    "to": "2026-11-30T10:00:00Z",
    "book_id": null
  },
  "total_candidates_evaluated": 2,
  "model": "gemini-3.1-flash-lite",
  "summary": "Tài khoản b@lms.local có dấu hiệu rủi ro cao nhất.",
  "consistency": "none",
  "unavailable_evidence": [
    { "kind": "viewed-page", "label": "Đã xem đúng trang xuất hiện trong ảnh" }
  ],
  "ranked_suspects": [
    {
      "rank": 1,
      "direct_match": false,
      "conflict_flag": null,
      "user_id": "22222222-2222-2222-2222-222222222222",
      "email": "b@lms.local",
      "full_name": "Tran Thi B",
      "user_status": "ACTIVE",
      "deterministic_score": 9.7,
      "raw_score": 7.0,
      "max_session_score": 7.0,
      "suspicious_session_count": 1,
      "score_risk_level": "LOW",
      "risk_level": "HIGH",
      "confidence": 0.9,
      "ai_above_score": true,
      "breakdown": {
        "devtools": 4.0,
        "print": 3.0
      },
      "context_points": {},
      "raw_counts": {
        "devtools": 1,
        "print": 1
      },
      "capped_counts": {
        "devtools": 1,
        "print": 1
      },
      "detected_combinations": [
        "Kết hợp mở DevTools và thử in PDF"
      ],
      "reasoning": "Có tổ hợp hành vi trích xuất rõ ràng trong cùng phiên.",
      "evidence": [
        { "kind": "behavior", "group": "devtools", "label": "Mở DevTools", "points": 4.0, "count": 1, "strength": "medium" },
        { "kind": "behavior", "group": "print", "label": "In / lưu PDF", "points": 3.0, "count": 1, "strength": "weak" }
      ],
      "supporting_evidence": ["Mở DevTools kèm thử in trong cùng phiên"],
      "missing_evidence": [],
      "conflicts": [],
      "suggested_checks": []
    }
  ]
}
```

- `rank`, `deterministic_score` (Re(w) 0–100), `raw_score`, `breakdown` (điểm từng nhóm), `context_points` (điểm ngữ cảnh), `raw_counts`, `capped_counts` và `score_risk_level` do code tính: danh sách luôn xếp theo Re(w) giảm dần.
- `evidence` (bằng chứng có nhãn và độ mạnh; điểm các dòng cộng lại bằng `raw_score`), `conflict_flag` (`outscored_by_others` trên người khớp canary bị vượt điểm, `outscores_canary` trên người vượt), `consistency` (`none` / `consistent` / `review` / `conflict`) và `unavailable_evidence` (bằng chứng chưa có dữ liệu nên không tính) cũng do code tính.
- `risk_level`, `confidence`, `detected_combinations`, `reasoning`, `supporting_evidence`, `missing_evidence`, `conflicts`, `suggested_checks` là nhận định của Gemini. `confidence` là AI tự đánh giá, chưa hiệu chuẩn. Nếu Gemini bỏ sót một người, người đó vẫn giữ hạng, `risk_level` và `confidence` là `null`.
- `ai_above_score` là `true` khi mức rủi ro AI đưa ra cao hơn `score_risk_level`: ca điểm thấp nhưng AI thấy bất thường, người điều tra nên xem kỹ.
- Không có ai đọc sách trong phạm vi: trả về `ranked_suspects: []`. Có người đọc nhưng tất cả 0 điểm: trả danh sách đó, không gọi Gemini.
- Thiếu/sai `X-Internal-Api-Key`: `401`. Service chưa đặt `INTERNAL_API_KEY`: `503`.
- Nếu `from > to` hoặc `book_id` không đúng định dạng UUID: trả `422` (qua LMS thành `400 VALIDATION_FAILED`).
- Nếu DB không kết nối được, thiếu `GEMINI_API_KEY` (khi có ứng viên), hoặc Gemini lỗi (kể cả khi mọi model dự phòng đều quá tải): trả `503`.
- Dữ liệu gửi cho Gemini đã được ẩn danh: user là `U1, U2…`, phiên là `S1, S2…`, IP là `IP-A, IP-B…`; không gửi email, họ tên, UUID hay IP thật. Tên sách chỉ lấy từ catalog. Alias trong `summary`/`reasoning` được đổi lại thành email trước khi trả về.

## 4. Chạy test

```powershell
cd backend/src/ai-leak-predictor
python -m pytest -v
```
