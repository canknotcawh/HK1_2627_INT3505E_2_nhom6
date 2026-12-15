ALTER TABLE app_user
    ADD COLUMN promoted_by UUID NULL REFERENCES app_user(id) ON DELETE SET NULL;

CREATE INDEX idx_app_user_promoted_by
    ON app_user(promoted_by)
    WHERE promoted_by IS NOT NULL;
