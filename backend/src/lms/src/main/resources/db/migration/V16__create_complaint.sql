-- Bảng lưu khiếu nại của người dùng khi phát hiện leak dữ liệu
CREATE TABLE IF NOT EXISTS complaint (
    id              UUID PRIMARY KEY,
    user_id         UUID NOT NULL,
    user_email      VARCHAR(255) NOT NULL,
    subject         VARCHAR(500) NOT NULL,
    description     TEXT NOT NULL,
    status          VARCHAR(30) NOT NULL DEFAULT 'PENDING',
    admin_note      TEXT,
    handled_by_id   UUID,
    handled_at      TIMESTAMPTZ,
    created_at      TIMESTAMPTZ NOT NULL,
    updated_at      TIMESTAMPTZ NOT NULL,
    CONSTRAINT fk_complaint_user FOREIGN KEY (user_id) REFERENCES app_user (id) ON DELETE CASCADE,
    CONSTRAINT fk_complaint_handler FOREIGN KEY (handled_by_id) REFERENCES app_user (id) ON DELETE SET NULL,
    CONSTRAINT ck_complaint_status CHECK (status IN ('PENDING', 'IN_PROGRESS', 'RESOLVED', 'REJECTED'))
);

CREATE INDEX IF NOT EXISTS idx_complaint_user ON complaint (user_id, created_at DESC);
CREATE INDEX IF NOT EXISTS idx_complaint_status ON complaint (status, created_at DESC);

-- Bảng lưu ảnh đính kèm của khiếu nại (1 khiếu nại có thể có nhiều ảnh)
CREATE TABLE IF NOT EXISTS complaint_attachment (
    id              UUID PRIMARY KEY,
    complaint_id    UUID NOT NULL,
    original_name   VARCHAR(500) NOT NULL,
    storage_key     VARCHAR(1000) NOT NULL,
    content_type    VARCHAR(100) NOT NULL,
    file_size       BIGINT NOT NULL,
    created_at      TIMESTAMPTZ NOT NULL,
    CONSTRAINT fk_attachment_complaint FOREIGN KEY (complaint_id) REFERENCES complaint (id) ON DELETE CASCADE
);

CREATE INDEX IF NOT EXISTS idx_attachment_complaint ON complaint_attachment (complaint_id);

