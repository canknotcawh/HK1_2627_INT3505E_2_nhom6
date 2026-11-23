ALTER TABLE book_preview_session
    ADD COLUMN master_version VARCHAR(64) CHECK (master_version ~ '^[0-9a-f]{64}$'),
    ADD COLUMN embedding_config VARCHAR(160);

CREATE TABLE book_preview_canonical (
    image_id UUID PRIMARY KEY,
    document_id UUID NOT NULL,
    page_number INTEGER NOT NULL CHECK (page_number > 0),
    storage_path TEXT NOT NULL,
    sha256 CHAR(64) NOT NULL,
    width INTEGER NOT NULL CHECK (width > 0),
    height INTEGER NOT NULL CHECK (height > 0),
    version VARCHAR(100) NOT NULL,
    UNIQUE (document_id, page_number, version)
);

CREATE TABLE book_preview_distribution (
    distribution_id UUID PRIMARY KEY,
    canonical_image_id UUID NOT NULL REFERENCES book_preview_canonical (image_id),
    session_id VARCHAR(32) NOT NULL REFERENCES book_preview_session (fingerprint) ON DELETE CASCADE,
    page_number INTEGER NOT NULL CHECK (page_number > 0),
    algorithm_version VARCHAR(64) NOT NULL,
    embedding_config_version VARCHAR(160) NOT NULL,
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    UNIQUE (session_id, page_number)
);

CREATE TABLE book_preview_leak_analysis (
    analysis_id UUID PRIMARY KEY,
    suspect_image_path TEXT NOT NULL,
    matched_canonical_image_id UUID REFERENCES book_preview_canonical (image_id),
    qr_result JSONB NOT NULL,
    dwt_result JSONB NOT NULL,
    verification_status VARCHAR(16) NOT NULL CHECK (
        verification_status IN ('MATCH', 'QR_ONLY', 'DWT_ONLY', 'CONFLICT', 'NOT_DETECTED')
    ),
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP
);

CREATE INDEX idx_book_preview_analysis_created ON book_preview_leak_analysis (created_at);
