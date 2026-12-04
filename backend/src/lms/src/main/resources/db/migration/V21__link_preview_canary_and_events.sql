ALTER TABLE book_preview_session ADD COLUMN canary_token_id UUID;

CREATE TABLE book_preview_event (
    id BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    session_id VARCHAR(32) NOT NULL REFERENCES book_preview_session(fingerprint) ON DELETE CASCADE,
    event_type VARCHAR(10) NOT NULL CHECK (event_type IN ('OPEN', 'CLOSE', 'RELOAD')),
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    UNIQUE (session_id, event_type)
);
