ALTER TABLE book_preview_event DROP CONSTRAINT book_preview_event_event_type_check;
ALTER TABLE book_preview_event ADD CONSTRAINT book_preview_event_event_type_check
    CHECK (event_type IN ('OPEN', 'CLOSE', 'RELOAD', 'SUSPICIOUS'));
