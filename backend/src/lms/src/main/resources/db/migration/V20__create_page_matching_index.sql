CREATE TABLE page_matching_document (
    document_id varchar(64) PRIMARY KEY,
    display_name text NOT NULL
);

CREATE TABLE page_matching_page (
    document_id varchar(64) NOT NULL REFERENCES page_matching_document ON DELETE CASCADE,
    page_number integer NOT NULL CHECK (page_number > 0),
    canonical_w integer NOT NULL CHECK (canonical_w > 0),
    canonical_h integer NOT NULL CHECK (canonical_h > 0),
    block_size integer NOT NULL CHECK (block_size = 128),
    canonical_image_path text NOT NULL,
    page_text text NOT NULL,
    sift_feature_path text NOT NULL,
    search_vector tsvector NOT NULL,
    PRIMARY KEY (document_id, page_number)
);

CREATE INDEX page_matching_page_search_idx ON page_matching_page USING gin (search_vector);
