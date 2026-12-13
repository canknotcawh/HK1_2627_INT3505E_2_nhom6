-- Rows become visible only after the corresponding artifacts are published.
ALTER TABLE page_matching_page
    ADD COLUMN renderer text,
    ADD COLUMN png_sha256 varchar(64),
    ADD COLUMN sift_sha256 varchar(64);

CREATE TABLE preview_v6_prepared (
    canonical_id uuid REFERENCES book_preview_canonical(image_id) ON DELETE CASCADE,
    config text NOT NULL,
    reference_sha varchar(64) NOT NULL,
    texture_sha varchar(64) NOT NULL,
    config_sha varchar(64) NOT NULL,
    PRIMARY KEY (canonical_id, config)
);

CREATE TABLE preview_source_match (
    scope text NOT NULL,
    image_sha varchar(64) NOT NULL,
    catalog_revision bigint NOT NULL,
    document_id varchar(64) NOT NULL,
    page_number integer NOT NULL,
    PRIMARY KEY (scope, image_sha),
    FOREIGN KEY (document_id, page_number) REFERENCES page_matching_page ON DELETE CASCADE
);

CREATE TABLE preview_catalog_revision (
    singleton boolean PRIMARY KEY CHECK (singleton),
    revision bigint NOT NULL
);
INSERT INTO preview_catalog_revision VALUES (true, 1);
CREATE FUNCTION advance_preview_catalog() RETURNS trigger LANGUAGE plpgsql AS $$
BEGIN
    UPDATE preview_catalog_revision SET revision = revision + 1;
    RETURN NULL;
END $$;
CREATE TRIGGER page_matching_revision AFTER INSERT OR UPDATE OR DELETE OR TRUNCATE ON page_matching_page
    FOR EACH STATEMENT EXECUTE FUNCTION advance_preview_catalog();
