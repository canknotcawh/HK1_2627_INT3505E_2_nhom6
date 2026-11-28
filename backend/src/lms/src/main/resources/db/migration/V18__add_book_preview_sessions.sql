CREATE TABLE book_preview_session (
    fingerprint VARCHAR(32) PRIMARY KEY,
    token_hash VARCHAR(64) NOT NULL UNIQUE,
    book_id UUID NOT NULL,
    book_title VARCHAR(500) NOT NULL,
    user_id UUID,
    page_count INTEGER NOT NULL CHECK (page_count > 0),
    created_at TIMESTAMPTZ NOT NULL,
    expires_at TIMESTAMPTZ NOT NULL
);

CREATE INDEX idx_book_preview_session_latest
    ON book_preview_session (created_at DESC, fingerprint DESC);
