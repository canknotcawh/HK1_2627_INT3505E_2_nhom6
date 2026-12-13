-- One-time backfill for legacy root admin accounts after applying Flyway V32.
-- Do NOT put this inside a Flyway migration because Flyway SQL cannot read
-- the Spring runtime property `app.bootstrap-admin-emails`.
--
-- Usage:
--   1. Replace the placeholder email list below with the exact lowercased emails
--      configured in `app.bootstrap-admin-emails` (or `APP_BOOTSTRAP_ADMIN_EMAILS`).
--   2. Run once against the LMS PostgreSQL database inside a transaction.
--   3. Verify the updated rows before committing (or inspect the RETURNING output).

BEGIN;

UPDATE app_user
SET bootstrap_admin_granted = TRUE,
    promoted_by = NULL,
    updated_at = NOW()
WHERE role = 'ADMIN'
  AND lower(email) IN (
      -- 'root-admin@example.com'
  )
RETURNING id, email, role, status, bootstrap_admin_granted, promoted_by;

COMMIT;
