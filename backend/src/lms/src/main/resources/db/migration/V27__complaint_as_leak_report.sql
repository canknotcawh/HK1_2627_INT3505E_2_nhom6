-- Khiếu nại là báo cáo của độc giả "nội dung sách này có vẻ đã bị rò rỉ ra ngoài", kèm ảnh bằng chứng và lý do chọn sẵn
-- (lý do là mã cố định để sau này xử lý tự động theo từng loại). Bảng V26 mô tả khiếu nại kiểu kháng cáo nên làm lại.
DROP TABLE complaint;

CREATE TABLE complaint (
    id UUID PRIMARY KEY,
    code VARCHAR(16) NOT NULL UNIQUE,
    reporter_user_id UUID REFERENCES app_user (id) ON DELETE SET NULL,
    reporter_email VARCHAR(255) NOT NULL,
    reporter_name VARCHAR(255) NOT NULL,
    reason VARCHAR(30) NOT NULL CHECK (reason IN ('FOUND_ONLINE', 'SOCIAL_SHARE', 'SOLD_COPY', 'WATERMARK_SEEN', 'OTHER')),
    book_id UUID REFERENCES book (id) ON DELETE SET NULL,
    source_url VARCHAR(500),
    description TEXT,
    image BYTEA NOT NULL,
    image_type VARCHAR(20) NOT NULL,
    status VARCHAR(20) NOT NULL DEFAULT 'PENDING' CHECK (status IN ('PENDING', 'CONFIRMED', 'DISMISSED')),
    admin_response TEXT,
    resolved_by UUID REFERENCES app_user (id) ON DELETE SET NULL,
    resolved_at TIMESTAMPTZ,
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP
);

CREATE INDEX idx_complaint_status_created ON complaint (status, created_at DESC);
CREATE INDEX idx_complaint_reporter_email ON complaint (lower(reporter_email));
CREATE INDEX idx_complaint_book ON complaint (book_id);
