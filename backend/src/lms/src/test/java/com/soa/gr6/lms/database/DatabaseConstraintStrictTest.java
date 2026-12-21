package com.soa.gr6.lms.database;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowable;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.UUID;

import javax.sql.DataSource;

import org.assertj.core.api.ThrowableAssert.ThrowingCallable;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;

/**
 * Kiểm tra nghiêm khắc tầng database trên PostgreSQL thật: migration, index, CHECK/UNIQUE/FK,
 * cascade/set-null và trigger phiên bản page matching.
 * Dùng database tạm riêng, tự xóa sau khi chạy; cần {@code LMS_TEST_DB_URL}.
 */
@EnabledIfEnvironmentVariable(named = "LMS_TEST_DB_URL", matches = ".+")
class DatabaseConstraintStrictTest {

    private static final String SCRATCH_DB = "lms_db_strict_check";
    private static final String TEST_DB_URL = System.getenv("LMS_TEST_DB_URL");

    private static DataSource dataSource;
    private static JdbcTemplate jdbc;

    private static String user() {
        String value = System.getenv("LMS_TEST_DB_USER");
        return value == null || value.isBlank() ? "lms" : value;
    }

    private static String password() {
        String value = System.getenv("LMS_TEST_DB_PASSWORD");
        return value == null || value.isBlank() ? "lms" : value;
    }

    private static String database(String name) {
        return TEST_DB_URL.substring(0, TEST_DB_URL.lastIndexOf('/')) + "/" + name;
    }

    private static void admin(String sql) throws Exception {
        try (Connection connection = DriverManager.getConnection(
                database("postgres"), user(), password());
             var statement = connection.createStatement()) {
            statement.execute(sql);
        }
    }

    @BeforeAll
    static void migrateScratchDatabase() throws Exception {
        admin("DROP DATABASE IF EXISTS " + SCRATCH_DB + " WITH (FORCE)");
        admin("CREATE DATABASE " + SCRATCH_DB);
        dataSource = new DriverManagerDataSource(database(SCRATCH_DB), user(), password());
        Flyway.configure()
                .dataSource(dataSource)
                .locations("classpath:db/migration")
                .cleanDisabled(true)
                .load()
                .migrate();
        jdbc = new JdbcTemplate(dataSource);
    }

    @AfterAll
    static void dropScratchDatabase() throws Exception {
        admin("DROP DATABASE IF EXISTS " + SCRATCH_DB + " WITH (FORCE)");
    }

    // ------------------------------------------------------------------ helpers

    private static UUID id() {
        return UUID.randomUUID();
    }

    private static String hex64() {
        return UUID.randomUUID().toString().replace("-", "")
                + UUID.randomUUID().toString().replace("-", "");
    }

    private static String email(String prefix) {
        return prefix + "-" + UUID.randomUUID() + "@strict.test";
    }

    private static long count(String sql, Object... args) {
        Long value = jdbc.queryForObject(sql, Long.class, args);
        return value == null ? 0 : value;
    }

    private static String sqlState(Throwable thrown) {
        Throwable cause = thrown;
        while (cause != null && !(cause instanceof SQLException)) {
            cause = cause.getCause();
        }
        return cause instanceof SQLException sql && sql.getSQLState() != null
                ? sql.getSQLState()
                : String.valueOf(thrown.getClass().getSimpleName());
    }

    private static void assertSqlState(ThrowingCallable action, String expectedState) {
        Throwable thrown = catchThrowable(action);
        assertThat(thrown).isNotNull();
        assertThat(sqlState(thrown)).isEqualTo(expectedState);
    }

    private static UUID insertUser(String email) {
        UUID userId = id();
        jdbc.update("INSERT INTO app_user (id, email, full_name) VALUES (?, ?, ?)",
                userId, email, "Strict User");
        return userId;
    }

    private static UUID insertBook() {
        UUID bookId = id();
        jdbc.update("""
                INSERT INTO book (id, title, status, total_copies, available_copies, created_at, updated_at)
                VALUES (?, ?, 'ACTIVE', 2, 2, now(), now())
                """, bookId, "Strict " + bookId);
        return bookId;
    }

    private static UUID insertLoan(UUID bookId, UUID userId) {
        UUID loanId = id();
        jdbc.update("""
                INSERT INTO loan (id, borrowed_at, due_at, renewed_count, status, book_id, user_id)
                VALUES (?, now(), now() + interval '14 days', 0, 'ACTIVE', ?, ?)
                """, loanId, bookId, userId);
        return loanId;
    }

    private static UUID insertFile(UUID bookId, String kind, String status, UUID createdBy) {
        UUID fileId = id();
        jdbc.update("""
                INSERT INTO book_file
                    (id, book_id, kind, storage_key, original_name, content_type, size_bytes, sha256, status, created_by)
                VALUES (?, ?, ?, ?, 'strict.pdf', 'application/pdf', 1024, ?, ?, CAST(? AS uuid))
                """, fileId, bookId, kind, "strict/" + fileId + ".pdf", hex64(), status, createdBy);
        return fileId;
    }

    private static UUID insertToken(UUID bookId, UUID fileId, UUID userId, String tokenHash,
                                    String purpose, Instant issued, Instant expires, UUID loanId) {
        UUID tokenId = id();
        jdbc.update("""
                INSERT INTO canary_token
                    (id, token_hash, token_prefix, book_id, file_id, user_id, loan_id, purpose, issued_at, expires_at)
                VALUES (?, ?, ?, ?, CAST(? AS uuid), ?, CAST(? AS uuid), ?, ?, ?)
                """, tokenId, tokenHash, "p" + tokenId.toString().substring(0, 8),
                bookId, fileId, userId, loanId, purpose, Timestamp.from(issued), Timestamp.from(expires));
        return tokenId;
    }

    private static void insertReview(UUID reviewId, UUID bookId, UUID userId, int rating, String status) {
        jdbc.update("""
                INSERT INTO book_review (id, book_id, user_id, rating, comment, status, created_at, updated_at)
                VALUES (?, ?, ?, ?, 'strict review comment', ?, now(), now())
                """, reviewId, bookId, userId, rating, status);
    }

    private static void insertChallenge(UUID challengeId, UUID userId, String otpHash,
                                        String tokenHash, int failedAttempts) {
        jdbc.update("""
                INSERT INTO email_verification_challenge
                    (id, user_id, otp_hash, token_hash, expires_at, created_at, updated_at, last_sent_at, failed_attempts)
                VALUES (?, ?, ?, ?, now() + interval '10 minutes', now(), now(), now(), ?)
                """, challengeId, userId, otpHash, tokenHash, failedAttempts);
    }

    private static void insertPreviewSession(String fingerprint, String tokenHash, UUID bookId,
                                             int pageCount, String masterVersion) {
        jdbc.update("""
                INSERT INTO book_preview_session
                    (fingerprint, token_hash, book_id, book_title, page_count, created_at, expires_at, master_version)
                VALUES (?, ?, ?, 'Strict Preview', ?, now(), now() + interval '1 hour', ?)
                """, fingerprint, tokenHash, bookId, pageCount, masterVersion);
    }

    private static String insertPreviewSession(UUID bookId) {
        String fingerprint = UUID.randomUUID().toString().replace("-", "");
        insertPreviewSession(fingerprint, hex64(), bookId, 10, "a".repeat(64));
        return fingerprint;
    }

    private static void insertCanonical(UUID imageId, UUID documentId, int pageNumber, String version,
                                        int width, int height) {
        jdbc.update("""
                INSERT INTO book_preview_canonical
                    (image_id, document_id, page_number, storage_path, sha256, width, height, version)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?)
                """, imageId, documentId, pageNumber, "strict/" + imageId + ".png", hex64(), width, height, version);
    }

    private static UUID insertCanonical(UUID documentId, int pageNumber, String version) {
        UUID imageId = id();
        insertCanonical(imageId, documentId, pageNumber, version, 800, 1000);
        return imageId;
    }

    private static long currentRevision() {
        Long revision = jdbc.queryForObject(
                "SELECT revision FROM preview_catalog_revision WHERE singleton = true", Long.class);
        return revision == null ? 0 : revision;
    }

    // ------------------------------------------------------------------ tests

    @Test
    void flywayHistoryIsCompleteAndCriticalIndexesAndTriggerExist() {
        assertThat(count("SELECT count(*) FROM flyway_schema_history WHERE success = false")).isZero();
        assertThat(count("SELECT count(*) FROM flyway_schema_history WHERE success = true")).isEqualTo(29);
        assertThat(count("SELECT count(*) FROM flyway_schema_history WHERE type = 'SQL_BASELINE' AND version = '4'"))
                .isEqualTo(1);
        assertThat(jdbc.queryForObject(
                "SELECT max(version::int) FROM flyway_schema_history WHERE version ~ '^[0-9]+$'", Integer.class))
                .isEqualTo(32);

        assertThat(jdbc.queryForList("SELECT indexname FROM pg_indexes WHERE schemaname = 'public'", String.class))
                .contains("uq_app_user_email_lower", "uq_book_file_active_kind", "idx_book_author_author_id",
                        "idx_loan_user_status", "page_matching_page_search_idx",
                        "book_preview_canonical_version_page_idx", "idx_leak_investigation_book_created",
                        "idx_complaint_reporter_email");
        assertThat(count("SELECT count(*) FROM pg_trigger WHERE tgname = 'page_matching_revision'")).isEqualTo(1);
        assertThat(count("""
                SELECT count(*) FROM information_schema.columns
                WHERE table_schema = 'public' AND table_name = 'book'
                  AND column_name IN ('preview_url', 'reader_url')
                """)).isZero();
    }

    @Test
    void appUserDefaultsCaseInsensitiveEmailAndIdentityConstraints() {
        String mixed = "Strict.User." + UUID.randomUUID() + "@Example.Test";
        UUID userId = insertUser(mixed);
        var row = jdbc.queryForMap("""
                SELECT role, status, email_verified, bootstrap_admin_granted,
                       created_at, updated_at, keycloak_subject, google_subject
                FROM app_user WHERE id = ?
                """, userId);
        assertThat(row.get("role")).isEqualTo("USER");
        assertThat(row.get("status")).isEqualTo("ACTIVE");
        assertThat(row.get("email_verified")).isEqualTo(false);
        assertThat(row.get("bootstrap_admin_granted")).isEqualTo(false);
        assertThat(row.get("keycloak_subject")).isNull();
        assertThat(row.get("google_subject")).isNull();
        assertThat(row.get("created_at")).isNotNull();
        assertThat(row.get("updated_at")).isNotNull();

        assertSqlState(() -> insertUser(mixed), "23505");
        assertSqlState(() -> insertUser(mixed.toLowerCase()), "23505");
        assertSqlState(() -> insertUser(mixed.toUpperCase()), "23505");

        jdbc.update("UPDATE app_user SET keycloak_subject = ? WHERE id = ?", "kc-" + userId, userId);
        UUID other = insertUser(email("other"));
        assertSqlState(() -> jdbc.update("UPDATE app_user SET keycloak_subject = ? WHERE id = ?",
                "kc-" + userId, other), "23505");

        assertSqlState(() -> jdbc.update("""
                INSERT INTO app_user (id, email, full_name, role) VALUES (?, ?, 'Bad', 'ROOT')
                """, id(), email("bad-role")), "23514");
        assertSqlState(() -> jdbc.update("""
                INSERT INTO app_user (id, email, full_name, status) VALUES (?, ?, 'Bad', 'BANNED')
                """, id(), email("bad-status")), "23514");
    }

    @Test
    void bookAndLoanRejectInvalidStatusAndOrphanReferences() {
        assertSqlState(() -> jdbc.update("""
                INSERT INTO book (id, title, status, total_copies, available_copies, created_at, updated_at)
                VALUES (?, 'Bad', 'BANNED', 1, 1, now(), now())
                """, id()), "23514");

        UUID bookId = insertBook();
        UUID userId = insertUser(email("loan"));
        assertSqlState(() -> jdbc.update("""
                INSERT INTO loan (id, borrowed_at, due_at, renewed_count, status, book_id, user_id)
                VALUES (?, now(), now() + interval '1 day', 0, 'BANNED', ?, ?)
                """, id(), bookId, userId), "23514");
        assertSqlState(() -> insertLoan(id(), userId), "23503");
        assertSqlState(() -> insertLoan(bookId, id()), "23503");

        UUID loanId = insertLoan(bookId, userId);
        assertThat(count("SELECT count(*) FROM loan WHERE id = ?", loanId)).isEqualTo(1);
    }

    @Test
    void bookReviewUniquenessChecksAndCascades() {
        UUID bookId = insertBook();
        UUID userId = insertUser(email("review"));
        UUID reviewId = id();
        insertReview(reviewId, bookId, userId, 5, "VISIBLE");

        assertSqlState(() -> insertReview(id(), bookId, userId, 4, "VISIBLE"), "23505");
        assertSqlState(() -> insertReview(id(), bookId, insertUser(email("rating0")), 0, "VISIBLE"), "23514");
        assertSqlState(() -> insertReview(id(), bookId, insertUser(email("rating6")), 6, "VISIBLE"), "23514");
        assertSqlState(() -> insertReview(id(), bookId, insertUser(email("badstatus")), 5, "HIDDEN"), "23514");
        assertSqlState(() -> jdbc.update("DELETE FROM app_user WHERE id = ?", userId), "23503");

        jdbc.update("DELETE FROM book WHERE id = ?", bookId);
        assertThat(count("SELECT count(*) FROM book_review WHERE book_id = ?", bookId)).isZero();
    }

    @Test
    void bookFileActiveKindUniquenessSizeStorageKeyAndCascade() {
        UUID bookId = insertBook();
        UUID creator = insertUser(email("file"));
        UUID preview = insertFile(bookId, "PREVIEW", "ACTIVE", creator);

        assertSqlState(() -> insertFile(bookId, "PREVIEW", "ACTIVE", creator), "23505");
        insertFile(bookId, "FULL", "ACTIVE", creator);
        insertFile(bookId, "PREVIEW", "ARCHIVED", creator);

        jdbc.update("UPDATE book_file SET status = 'ARCHIVED' WHERE id = ?", preview);
        UUID activePreview = insertFile(bookId, "PREVIEW", "ACTIVE", creator);

        assertSqlState(() -> jdbc.update("""
                INSERT INTO book_file
                    (id, book_id, kind, storage_key, original_name, content_type, size_bytes, sha256)
                VALUES (?, ?, 'PREVIEW', ?, 'a', 'application/pdf', 0, ?)
                """, id(), bookId, "zero-" + id(), hex64()), "23514");
        assertSqlState(() -> insertFile(bookId, "AUDIO", "ACTIVE", creator), "23514");
        assertSqlState(() -> insertFile(bookId, "FULL", "DELETED", creator), "23514");

        String storageKey = jdbc.queryForObject(
                "SELECT storage_key FROM book_file WHERE id = ?", String.class, activePreview);
        assertSqlState(() -> jdbc.update("""
                INSERT INTO book_file
                    (id, book_id, kind, storage_key, original_name, content_type, size_bytes, sha256, status)
                VALUES (?, ?, 'FULL', ?, 'dup.pdf', 'application/pdf', 1024, ?, 'ARCHIVED')
                """, id(), bookId, storageKey, hex64()), "23505");

        jdbc.update("DELETE FROM book WHERE id = ?", bookId);
        assertThat(count("SELECT count(*) FROM book_file WHERE book_id = ?", bookId)).isZero();
    }

    @Test
    void emailVerificationHashLengthAttemptsUniquenessAndCascade() {
        UUID userId = insertUser(email("verify"));
        String tokenHash = hex64();
        UUID challengeId = id();
        insertChallenge(challengeId, userId, hex64(), tokenHash, 0);

        assertSqlState(() -> insertChallenge(id(), userId, hex64(), hex64(), 0), "23505");
        UUID other = insertUser(email("verify-other"));
        assertSqlState(() -> insertChallenge(id(), other, hex64(), tokenHash, 0), "23505");
        assertSqlState(() -> insertChallenge(id(), other, "a".repeat(63), hex64(), 0), "23514");
        assertSqlState(() -> insertChallenge(id(), other, hex64(), "b".repeat(63), 0), "23514");
        assertSqlState(() -> insertChallenge(id(), other, hex64(), hex64(), -1), "23514");

        jdbc.update("DELETE FROM app_user WHERE id = ?", userId);
        assertThat(count("SELECT count(*) FROM email_verification_challenge WHERE id = ?", challengeId)).isZero();
    }

    @Test
    void passwordResetTokenAndRefreshSessionCascadeOnUserDelete() {
        UUID userId = insertUser(email("reset"));
        UUID other = insertUser(email("reset-other"));
        String resetHash = hex64();
        jdbc.update("""
                INSERT INTO password_reset_token (id, user_id, token_hash, expires_at, created_at)
                VALUES (?, ?, ?, now() + interval '1 hour', now())
                """, id(), userId, resetHash);
        assertSqlState(() -> jdbc.update("""
                INSERT INTO password_reset_token (id, user_id, token_hash, expires_at, created_at)
                VALUES (?, ?, ?, now() + interval '1 hour', now())
                """, id(), other, resetHash), "23505");
        jdbc.update("""
                INSERT INTO auth_refresh_session
                    (id, user_id, family_id, token_hash, expires_at, created_at)
                VALUES (?, ?, ?, ?, now() + interval '7 days', now())
                """, id(), userId, id(), hex64());

        jdbc.update("DELETE FROM app_user WHERE id = ?", userId);

        assertThat(count("SELECT count(*) FROM password_reset_token WHERE user_id = ?", userId)).isZero();
        assertThat(count("SELECT count(*) FROM auth_refresh_session WHERE user_id = ?", userId)).isZero();
    }

    @Test
    void canaryTokenExpiryPurposeHashUniquenessNullableFileAndCascades() {
        UUID userId = insertUser(email("token"));
        UUID bookId = insertBook();
        UUID fileId = insertFile(bookId, "FULL", "ACTIVE", userId);
        Instant issued = Instant.now().minus(1, ChronoUnit.MINUTES);
        Instant expires = issued.plus(15, ChronoUnit.MINUTES);
        String hash = hex64();
        UUID tokenId = insertToken(bookId, fileId, userId, hash, "READ", issued, expires, null);

        assertSqlState(() -> insertToken(bookId, fileId, userId, hash, "READ", issued, expires, null), "23505");
        assertSqlState(() -> insertToken(bookId, fileId, userId, hex64(), "LIVE", issued, expires, null), "23514");
        assertSqlState(() -> insertToken(bookId, fileId, userId, hex64(), "READ", issued, issued, null), "23514");

        UUID noFileToken = insertToken(bookId, null, userId, hex64(), "PREVIEW", issued, expires, null);
        assertThat(count("SELECT count(*) FROM canary_token WHERE id = ?", noFileToken)).isEqualTo(1);

        UUID loanId = insertLoan(bookId, userId);
        UUID loanToken = insertToken(bookId, fileId, userId, hex64(), "READ", issued, expires, loanId);
        jdbc.update("DELETE FROM loan WHERE id = ?", loanId);
        assertThat(jdbc.queryForObject(
                "SELECT loan_id FROM canary_token WHERE id = ?", UUID.class, loanToken)).isNull();

        jdbc.update("DELETE FROM app_user WHERE id = ?", userId);
        assertThat(count("SELECT count(*) FROM canary_token WHERE id = ?", tokenId)).isZero();
    }

    @Test
    void canaryAccessOutcomeCheckAndTokenSetNull() {
        UUID userId = insertUser(email("access"));
        UUID bookId = insertBook();
        UUID fileId = insertFile(bookId, "FULL", "ACTIVE", userId);
        Instant issued = Instant.now().minus(1, ChronoUnit.MINUTES);
        UUID tokenId = insertToken(bookId, fileId, userId, hex64(), "READ",
                issued, issued.plus(15, ChronoUnit.MINUTES), null);
        String marker = "req-" + id();

        assertSqlState(() -> jdbc.update("""
                INSERT INTO canary_access (token_id, accessed_at, outcome, request_id)
                VALUES (?, now(), 'BROKEN', ?)
                """, tokenId, "bad-" + marker), "23514");
        jdbc.update("""
                INSERT INTO canary_access (token_id, accessed_at, outcome, request_id)
                VALUES (?, now(), 'OK', ?)
                """, tokenId, marker);

        jdbc.update("DELETE FROM canary_token WHERE id = ?", tokenId);

        assertThat(count("SELECT count(*) FROM canary_access WHERE request_id = ?", marker)).isEqualTo(1);
        assertThat(jdbc.queryForObject(
                "SELECT token_id FROM canary_access WHERE request_id = ?", UUID.class, marker)).isNull();
    }

    @Test
    void securityEventLogChecksSeverityAndKeepsAuditRowWhenUserDeleted() {
        UUID userId = insertUser(email("security"));
        assertSqlState(() -> jdbc.update("""
                INSERT INTO security_event_log (id, user_id, event_type, severity, created_at)
                VALUES (?, ?, 'UNKNOWN_EVENT', 'LOW', now())
                """, id(), userId), "23514");
        assertSqlState(() -> jdbc.update("""
                INSERT INTO security_event_log (id, user_id, event_type, severity, created_at)
                VALUES (?, ?, 'PRINT_ATTEMPT', 'EXTREME', now())
                """, id(), userId), "23514");

        UUID logId = id();
        jdbc.update("""
                INSERT INTO security_event_log (id, user_id, event_type, severity, created_at)
                VALUES (?, ?, 'PRINT_ATTEMPT', 'HIGH', now())
                """, logId, userId);
        jdbc.update("DELETE FROM app_user WHERE id = ?", userId);

        assertThat(count("SELECT count(*) FROM security_event_log WHERE id = ?", logId)).isEqualTo(1);
        assertThat(jdbc.queryForObject(
                "SELECT user_id FROM security_event_log WHERE id = ?", UUID.class, logId)).isNull();
    }

    @Test
    void previewSessionRejectsInvalidPageCountMasterVersionAndDuplicateTokenHash() {
        UUID bookId = insertBook();
        String existing = insertPreviewSession(bookId);
        String existingTokenHash = jdbc.queryForObject(
                "SELECT token_hash FROM book_preview_session WHERE fingerprint = ?", String.class, existing);

        assertSqlState(() -> insertPreviewSession(
                UUID.randomUUID().toString().replace("-", ""), hex64(), bookId, 0, "a".repeat(64)), "23514");
        assertSqlState(() -> insertPreviewSession(
                UUID.randomUUID().toString().replace("-", ""), hex64(), bookId, 10, "A".repeat(64)), "23514");
        assertSqlState(() -> insertPreviewSession(
                UUID.randomUUID().toString().replace("-", ""), existingTokenHash, bookId, 10, "a".repeat(64)),
                "23505");
    }

    @Test
    void previewCanonicalDistributionUniquenessAndCascade() {
        UUID bookId = insertBook();
        String fingerprint = insertPreviewSession(bookId);
        UUID documentId = id();

        assertSqlState(() -> insertCanonical(id(), documentId, 1, "bad", 0, 100), "23514");
        UUID canonicalId = insertCanonical(documentId, 1, "v1");
        assertSqlState(() -> insertCanonical(id(), documentId, 1, "v1", 800, 1000), "23505");
        insertCanonical(documentId, 1, "v2");

        UUID distributionId = id();
        jdbc.update("""
                INSERT INTO book_preview_distribution
                    (distribution_id, canonical_image_id, session_id, page_number, algorithm_version, embedding_config_version)
                VALUES (?, ?, ?, 1, 'alg', 'cfg')
                """, distributionId, canonicalId, fingerprint);
        assertSqlState(() -> jdbc.update("""
                INSERT INTO book_preview_distribution
                    (distribution_id, canonical_image_id, session_id, page_number, algorithm_version, embedding_config_version)
                VALUES (?, ?, ?, 1, 'alg', 'cfg')
                """, id(), canonicalId, fingerprint), "23505");
        assertSqlState(() -> jdbc.update("DELETE FROM book_preview_canonical WHERE image_id = ?", canonicalId), "23503");

        jdbc.update("DELETE FROM book_preview_session WHERE fingerprint = ?", fingerprint);
        assertThat(count("SELECT count(*) FROM book_preview_distribution WHERE session_id = ?", fingerprint)).isZero();
        jdbc.update("DELETE FROM book_preview_canonical WHERE image_id = ?", canonicalId);
    }

    @Test
    void previewEventReasonUniquenessAndCascade() {
        String fingerprint = insertPreviewSession(insertBook());
        jdbc.update("""
                INSERT INTO book_preview_event (session_id, event_type, reason) VALUES (?, 'OPEN', '')
                """, fingerprint);
        assertSqlState(() -> jdbc.update("""
                INSERT INTO book_preview_event (session_id, event_type, reason) VALUES (?, 'OPEN', '')
                """, fingerprint), "23505");
        jdbc.update("""
                INSERT INTO book_preview_event (session_id, event_type, reason) VALUES (?, 'SUSPICIOUS', 'right-click')
                """, fingerprint);
        jdbc.update("""
                INSERT INTO book_preview_event (session_id, event_type, reason) VALUES (?, 'SUSPICIOUS', 'print')
                """, fingerprint);
        assertSqlState(() -> jdbc.update("""
                INSERT INTO book_preview_event (session_id, event_type, reason) VALUES (?, 'KEYPRESS', '')
                """, fingerprint), "23514");

        jdbc.update("DELETE FROM book_preview_session WHERE fingerprint = ?", fingerprint);
        assertThat(count("SELECT count(*) FROM book_preview_event WHERE session_id = ?", fingerprint)).isZero();
    }

    @Test
    void pageMatchingChecksAndRevisionTriggerCountsOncePerStatement() {
        String documentId = "strict-" + id();
        long before = currentRevision();

        jdbc.update("INSERT INTO page_matching_document (document_id, display_name) VALUES (?, 'Strict')", documentId);
        assertThat(currentRevision()).isEqualTo(before);

        jdbc.update("""
                INSERT INTO page_matching_page
                    (document_id, page_number, canonical_w, canonical_h, block_size,
                     canonical_image_path, page_text, sift_feature_path, search_vector)
                VALUES
                    (?, 1, 800, 1000, 128, 'a.png', 'one', 'a.npz', to_tsvector('simple', 'one')),
                    (?, 2, 800, 1000, 128, 'b.png', 'two', 'b.npz', to_tsvector('simple', 'two'))
                """, documentId, documentId);
        assertThat(currentRevision()).isEqualTo(before + 1);

        jdbc.update("UPDATE page_matching_page SET page_text = page_text || '!' WHERE document_id = ?", documentId);
        assertThat(currentRevision()).isEqualTo(before + 2);

        assertSqlState(() -> jdbc.update("""
                INSERT INTO page_matching_page
                    (document_id, page_number, canonical_w, canonical_h, block_size,
                     canonical_image_path, page_text, sift_feature_path, search_vector)
                VALUES (?, 3, 800, 1000, 64, 'c.png', 'bad', 'c.npz', to_tsvector('simple', 'bad'))
                """, documentId), "23514");
        assertSqlState(() -> jdbc.update("""
                INSERT INTO page_matching_page
                    (document_id, page_number, canonical_w, canonical_h, block_size,
                     canonical_image_path, page_text, sift_feature_path, search_vector)
                VALUES (?, 0, 800, 1000, 128, 'c.png', 'bad', 'c.npz', to_tsvector('simple', 'bad'))
                """, documentId), "23514");
        assertThat(currentRevision()).isEqualTo(before + 2);

        jdbc.update("TRUNCATE page_matching_page CASCADE");
        assertThat(currentRevision()).isEqualTo(before + 3);
        assertThat(count("SELECT count(*) FROM page_matching_page WHERE document_id = ?", documentId)).isZero();
        jdbc.update("DELETE FROM page_matching_document WHERE document_id = ?", documentId);

        assertSqlState(() -> jdbc.update(
                "INSERT INTO preview_catalog_revision (singleton, revision) VALUES (false, 1)"), "23514");
    }

    @Test
    void previewDerivedTablesCascadeWithCanonicalAndPage() {
        UUID canonicalId = insertCanonical(id(), 1, "v1");
        jdbc.update("""
                INSERT INTO preview_v6_prepared (canonical_id, config, reference_sha, texture_sha, config_sha)
                VALUES (?, 'cfg', ?, ?, ?)
                """, canonicalId, hex64(), hex64(), hex64());
        jdbc.update("""
                INSERT INTO preview_v6_issue (fingerprint, canonical_id, config) VALUES (?, ?, 'cfg')
                """, UUID.randomUUID().toString().replace("-", "").substring(0, 12), canonicalId);

        jdbc.update("DELETE FROM book_preview_canonical WHERE image_id = ?", canonicalId);
        assertThat(count("SELECT count(*) FROM preview_v6_prepared WHERE canonical_id = ?", canonicalId)).isZero();
        assertThat(count("SELECT count(*) FROM preview_v6_issue WHERE canonical_id = ?", canonicalId)).isZero();

        String documentId = "src-" + id();
        jdbc.update("INSERT INTO page_matching_document (document_id, display_name) VALUES (?, 'Source')", documentId);
        jdbc.update("""
                INSERT INTO page_matching_page
                    (document_id, page_number, canonical_w, canonical_h, block_size,
                     canonical_image_path, page_text, sift_feature_path, search_vector)
                VALUES (?, 1, 800, 1000, 128, 's.png', 'src', 's.npz', to_tsvector('simple', 'src'))
                """, documentId);
        jdbc.update("""
                INSERT INTO preview_source_match (scope, image_sha, catalog_revision, document_id, page_number)
                VALUES ('global', ?, 1, ?, 1)
                """, hex64(), documentId);
        jdbc.update("DELETE FROM page_matching_page WHERE document_id = ?", documentId);
        assertThat(count("SELECT count(*) FROM preview_source_match WHERE document_id = ?", documentId)).isZero();
        jdbc.update("DELETE FROM page_matching_document WHERE document_id = ?", documentId);
    }

    @Test
    void leakInvestigationConstraintsAndSetNullOnDeletedReferences() {
        UUID admin = insertUser(email("investigator"));
        UUID bookId = insertBook();
        UUID fileId = insertFile(bookId, "FULL", "ACTIVE", admin);
        Instant issued = Instant.now().minus(1, ChronoUnit.MINUTES);
        UUID tokenId = insertToken(bookId, fileId, admin, hex64(), "READ",
                issued, issued.plus(15, ChronoUnit.MINUTES), null);
        UUID investigationId = id();

        assertSqlState(() -> jdbc.update("""
                INSERT INTO leak_investigation
                    (id, admin_id, book_id, direct_match_token_id, window_from, window_to, model,
                     candidate_count, suspect_count, summary, result)
                VALUES (?, ?, ?, ?, now(), now(), 'gemini', -1, 0, 'bad', '{}'::jsonb)
                """, id(), admin, bookId, tokenId), "23514");
        assertSqlState(() -> jdbc.update("""
                INSERT INTO leak_investigation
                    (id, admin_id, book_id, direct_match_token_id, window_from, window_to, model,
                     candidate_count, suspect_count, summary, result)
                VALUES (?, ?, ?, ?, now(), now(), 'gemini', 0, -1, 'bad', '{}'::jsonb)
                """, id(), admin, bookId, tokenId), "23514");

        jdbc.update("""
                INSERT INTO leak_investigation
                    (id, admin_id, book_id, direct_match_token_id, window_from, window_to, model,
                     candidate_count, suspect_count, summary, result)
                VALUES (?, ?, ?, ?, now() - interval '1 day', now(), 'gemini', 3, 1, 'strict', ?::jsonb)
                """, investigationId, admin, bookId, tokenId, "{\"ranked_suspects\":[]}");

        jdbc.update("DELETE FROM canary_token WHERE id = ?", tokenId);
        jdbc.update("DELETE FROM book WHERE id = ?", bookId);
        jdbc.update("DELETE FROM app_user WHERE id = ?", admin);

        var saved = jdbc.queryForMap("""
                SELECT admin_id, book_id, direct_match_token_id, summary, result::text AS result
                FROM leak_investigation WHERE id = ?
                """, investigationId);
        assertThat(saved.get("admin_id")).isNull();
        assertThat(saved.get("book_id")).isNull();
        assertThat(saved.get("direct_match_token_id")).isNull();
        assertThat(saved.get("summary")).isEqualTo("strict");
        assertThat(saved.get("result").toString()).contains("ranked_suspects");
    }

    @Test
    void complaintChecksUniqueCodeAndSetNullReferences() {
        UUID reporter = insertUser(email("reporter"));
        UUID resolver = insertUser(email("resolver"));
        UUID bookId = insertBook();
        UUID complaintId = id();
        String code = "C" + UUID.randomUUID().toString().replace("-", "").substring(0, 10);
        byte[] image = new byte[]{1, 2, 3};

        jdbc.update("""
                INSERT INTO complaint
                    (id, code, reporter_user_id, reporter_email, reporter_name, reason, book_id,
                     source_url, description, image, image_type, status, resolved_by)
                VALUES (?, ?, ?, 'reporter@strict.test', 'Strict Reporter', 'FOUND_ONLINE', ?, 'https://example.test',
                        'strict complaint', ?, 'image/png', 'PENDING', ?)
                """, complaintId, code, reporter, bookId, image, resolver);

        assertSqlState(() -> jdbc.update("""
                INSERT INTO complaint
                    (id, code, reporter_user_id, reporter_email, reporter_name, reason, source_url,
                     description, image, image_type)
                VALUES (?, ?, ?, 'x@strict.test', 'X', 'FOUND_ONLINE', NULL, NULL, ?, 'image/png')
                """, id(), code, reporter, image), "23505");
        assertSqlState(() -> jdbc.update("""
                INSERT INTO complaint
                    (id, code, reporter_user_id, reporter_email, reporter_name, reason,
                     image, image_type, status)
                VALUES (?, ?, ?, 'x@strict.test', 'X', 'SPAM', ?, 'image/png', 'DONE')
                """, id(), "R" + UUID.randomUUID().toString().replace("-", "").substring(0, 10), reporter, image), "23514");
        assertSqlState(() -> jdbc.update("""
                INSERT INTO complaint
                    (id, code, reporter_user_id, reporter_email, reporter_name, reason,
                     image, image_type, status)
                VALUES (?, ?, ?, 'x@strict.test', 'X', 'FOUND_ONLINE', ?, 'image/png', 'DONE')
                """, id(), "S" + UUID.randomUUID().toString().replace("-", "").substring(0, 10), reporter, image), "23514");

        jdbc.update("DELETE FROM app_user WHERE id = ?", reporter);
        jdbc.update("DELETE FROM app_user WHERE id = ?", resolver);
        jdbc.update("DELETE FROM book WHERE id = ?", bookId);

        var saved = jdbc.queryForMap("""
                SELECT reporter_user_id, book_id, resolved_by, image, status
                FROM complaint WHERE id = ?
                """, complaintId);
        assertThat(saved.get("reporter_user_id")).isNull();
        assertThat(saved.get("book_id")).isNull();
        assertThat(saved.get("resolved_by")).isNull();
        assertThat(saved.get("image")).isEqualTo(image);
        assertThat(saved.get("status")).isEqualTo("PENDING");
    }

}
