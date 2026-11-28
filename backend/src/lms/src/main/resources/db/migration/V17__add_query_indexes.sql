-- Secondary indexes for queries the application actually runs.
--
-- book_author's only index is the composite PK (book_id, author_id), which
-- cannot serve lookups by author_id alone - search-by-author-name joins
-- book_author ON author_id and had to seq-scan the whole table.
-- loan had no index besides its PK; every per-user and overdue query scanned it.

CREATE INDEX IF NOT EXISTS idx_book_author_author_id ON book_author (author_id);

CREATE INDEX IF NOT EXISTS idx_loan_user_status ON loan (user_id, status);
CREATE INDEX IF NOT EXISTS idx_loan_status_due_at ON loan (status, due_at);
CREATE INDEX IF NOT EXISTS idx_loan_borrowed_at ON loan (borrowed_at);
CREATE INDEX IF NOT EXISTS idx_loan_returned_at ON loan (returned_at);
