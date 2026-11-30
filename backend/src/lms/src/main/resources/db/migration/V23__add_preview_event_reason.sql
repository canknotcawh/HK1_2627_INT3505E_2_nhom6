ALTER TABLE book_preview_event ADD COLUMN reason VARCHAR(32) NOT NULL DEFAULT '';
UPDATE book_preview_event SET reason = 'right-click' WHERE event_type = 'SUSPICIOUS';
ALTER TABLE book_preview_event DROP CONSTRAINT book_preview_event_session_id_event_type_key;
ALTER TABLE book_preview_event ADD UNIQUE (session_id, event_type, reason);
