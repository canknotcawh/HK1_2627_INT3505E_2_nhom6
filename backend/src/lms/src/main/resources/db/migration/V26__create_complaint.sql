-- Khiếu nại của độc giả bị xử lý rò rỉ (tạm khóa tài khoản hoặc thu hồi token).
-- Người bị tạm khóa không đăng nhập được nên khiếu nại gửi công khai bằng email; user_id chỉ là ảnh chụp lúc gửi.
CREATE TABLE complaint (
    id UUID PRIMARY KEY,
    code VARCHAR(16) NOT NULL UNIQUE,
    user_id UUID REFERENCES app_user (id) ON DELETE SET NULL,
    email VARCHAR(255) NOT NULL,
    full_name VARCHAR(255) NOT NULL,
    kind VARCHAR(20) NOT NULL CHECK (kind IN ('SUSPENDED', 'TOKEN_REVOKED', 'OTHER')),
    message TEXT NOT NULL,
    status VARCHAR(20) NOT NULL DEFAULT 'PENDING' CHECK (status IN ('PENDING', 'APPROVED', 'REJECTED')),
    admin_response TEXT,
    resolved_by UUID REFERENCES app_user (id) ON DELETE SET NULL,
    resolved_at TIMESTAMPTZ,
    reactivated BOOLEAN NOT NULL DEFAULT FALSE,
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP
);

CREATE INDEX idx_complaint_status_created ON complaint (status, created_at DESC);
CREATE INDEX idx_complaint_email ON complaint (lower(email));
