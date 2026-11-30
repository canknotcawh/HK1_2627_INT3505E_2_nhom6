# AI Leak Predictor (`ai-leak-predictor`)

Microservice Python (FastAPI, cổng mặc định `6767`) dự đoán người dùng có nguy cơ cao làm rò rỉ tài liệu PDF trong hệ thống LMS. Service đọc dữ liệu hành vi đáng ngờ từ PostgreSQL (chế độ read-only), tính điểm rủi ro định lượng theo từng phiên bằng `risk_score`, sau đó gọi Gemini API (`gemini-4-hydrogen`) để xếp hạng ngữ cảnh và trả về JSON structured schema.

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
| `APP_HOST` | `0.0.0.0` | Host lắng nghe của Uvicorn |
| `APP_PORT` | `6767` | Cổng chạy service |
| `DB_HOST` / `DB_PORT` | `localhost` / `5433` | PostgreSQL của LMS |
| `DB_NAME` / `DB_USER` / `DB_PASSWORD` | `lms` / `lms` / `lms` | Thông tin kết nối DB (chỉ đọc) |
| `GEMINI_API_KEY` | *(trống)* | API key lấy từ Google AI Studio |
| `GEMINI_MODEL` | `gemini-4-hydrogen` | Model Gemini dùng để xếp hạng & giải thích |
| `DEFAULT_LOOKBACK_DAYS` | `7` | Cửa sổ mặc định khi không truyền `from` |
| `DEFAULT_TOP_K` | `15` | Số ứng viên tối đa gửi cho Gemini |
| `DEDUP_SECONDS` | `2` | Khử trùng lặp cùng nhóm hành vi trong `N` giây |
| `EVENT_CAP` | `3` | Trần số lần tính điểm mỗi nhóm trong 1 phiên |
| `SESSION_GAP_MINUTES` | `30` | Khoảng nghỉ tách phiên cho `security_event_log` ngoài token |

## 2. Chạy service (các lần sau chỉ cần chạy mục này)

Đảm bảo PostgreSQL (`docker compose up -d` trong `backend/src/lms`) đang chạy, sau đó tại thư mục `backend/src/ai-leak-predictor`:

```powershell
cd backend/src/ai-leak-predictor
python -m uvicorn app.main:app --host 0.0.0.0 --port 6767 --reload
```

- Swagger UI: `http://localhost:6767/docs`
- Health check: `GET http://localhost:6767/health`

## 3. API Endpoints

### `GET /health`
Kiểm tra trạng thái service và xem `GEMINI_API_KEY` đã được nạp hay chưa.

### `POST /api/v1/leak-predictions/analyze`
Phân tích hành vi đáng ngờ của các tài khoản đã xác thực (`user_id IS NOT NULL`) trong cửa sổ thời gian.

**Request body (tất cả đều tùy chọn; có thể gửi `{}`):**

```json
{
  "from": "2026-11-23T00:00:00Z",
  "to": "2026-11-30T23:59:59Z",
  "book_id": null,
  "top_k": 15
}
```

**Ví dụ gọi bằng PowerShell:**

```powershell
Invoke-RestMethod -Method Post `
  -Uri "http://localhost:6767/api/v1/leak-predictions/analyze" `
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
  "model": "gemini-4-hydrogen",
  "summary": "Tài khoản b@lms.local có dấu hiệu rủi ro cao nhất.",
  "ranked_suspects": [
    {
      "rank": 1,
      "user_id": "22222222-2222-2222-2222-222222222222",
      "email": "b@lms.local",
      "full_name": "Tran Thi B",
      "user_status": "ACTIVE",
      "deterministic_score": 2.0,
      "max_session_score": 2.0,
      "suspicious_session_count": 1,
      "risk_level": "HIGH",
      "confidence": 0.9,
      "breakdown": {
        "devtools": 1.0,
        "print": 1.0
      },
      "detected_combinations": [
        "Kết hợp mở DevTools và thử in PDF"
      ],
      "reasoning": "Có tổ hợp hành vi trích xuất rõ ràng trong cùng phiên.",
      "recommended_action": "REVOKE_TOKENS"
    }
  ]
}
```

- Nếu không có user nào có `score > 0`: trả về `ranked_suspects: []` (không tốn lượt gọi Gemini).
- Nếu `from > to` hoặc `book_id` không đúng định dạng UUID: trả `422`.
- Nếu DB không kết nối được, thiếu `GEMINI_API_KEY` (khi có ứng viên), hoặc Gemini lỗi: trả `503`.

## 4. Chạy test

```powershell
cd backend/src/ai-leak-predictor
python -m pytest -v
```
