CREATE TABLE preview_legacy_master (
    source_path text PRIMARY KEY,
    source_stamp text NOT NULL,
    master_sha varchar(64) NOT NULL,
    page_count integer NOT NULL CHECK (page_count > 0)
);

CREATE TABLE preview_v6_issue (
    fingerprint varchar(12) NOT NULL,
    canonical_id uuid NOT NULL REFERENCES book_preview_canonical(image_id) ON DELETE CASCADE,
    config text NOT NULL,
    PRIMARY KEY (fingerprint, canonical_id, config)
);
CREATE INDEX preview_v6_issue_canonical_idx ON preview_v6_issue(canonical_id);
