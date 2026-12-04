-- Lịch sử điều tra rò rỉ: mỗi lần admin chạy xếp hạng nghi vấn lưu lại phạm vi, người chạy và nguyên kết quả
-- của ai-leak-predictor, để xem lại sau mà không phải gọi Gemini lần nữa.
-- Các cột top_suspect_* là ảnh chụp lúc chạy (người dùng có thể đổi email về sau).
CREATE TABLE leak_investigation (
    id UUID PRIMARY KEY,
    admin_id UUID REFERENCES app_user (id) ON DELETE SET NULL,
    book_id UUID REFERENCES book (id) ON DELETE SET NULL,
    direct_match_token_id UUID REFERENCES canary_token (id) ON DELETE SET NULL,
    window_from TIMESTAMPTZ NOT NULL,
    window_to TIMESTAMPTZ NOT NULL,
    model VARCHAR(100) NOT NULL,
    candidate_count INTEGER NOT NULL CHECK (candidate_count >= 0),
    suspect_count INTEGER NOT NULL CHECK (suspect_count >= 0),
    top_suspect_user_id UUID,
    top_suspect_email VARCHAR(255),
    top_suspect_score NUMERIC(5, 1),
    summary TEXT NOT NULL,
    result JSONB NOT NULL,
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP
);

CREATE INDEX idx_leak_investigation_created ON leak_investigation (created_at DESC);
CREATE INDEX idx_leak_investigation_book_created ON leak_investigation (book_id, created_at DESC);
