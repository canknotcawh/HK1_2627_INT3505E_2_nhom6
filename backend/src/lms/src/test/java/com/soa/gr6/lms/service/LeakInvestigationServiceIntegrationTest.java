package com.soa.gr6.lms.service;

import com.soa.gr6.lms.exception.ApiException;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;

import java.math.BigDecimal;
import java.sql.Connection;
import java.sql.DriverManager;
import java.time.Instant;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Chạy SQL thật của lịch sử điều tra (INSERT kèm JSONB, phân trang, lọc sách) trên database tạm đã migrate
 * Cần {@code LMS_TEST_DB_URL} như {@code MigrationIntegrityTest}; không có thì test được skip
 */
@EnabledIfEnvironmentVariable(named = "LMS_TEST_DB_URL", matches = ".+")
class LeakInvestigationServiceIntegrationTest {

    private static final String SCRATCH_DB = "lms_leak_investigation_check";
    private static final String TEST_DB_URL = System.getenv("LMS_TEST_DB_URL");

    private static LeakInvestigationService service;
    private static JdbcTemplate jdbc;

    private static String env(String name, String fallback) {
        String value = System.getenv(name);
        return value == null || value.isBlank() ? fallback : value;
    }

    private static String database(String name) {
        return TEST_DB_URL.substring(0, TEST_DB_URL.lastIndexOf('/')) + "/" + name;
    }

    private static void admin(String sql) throws Exception {
        try (Connection connection = DriverManager.getConnection(database("postgres"),
                env("LMS_TEST_DB_USER", "lms"), env("LMS_TEST_DB_PASSWORD", "lms"));
             var statement = connection.createStatement()) {
            statement.execute(sql);
        }
    }

    @BeforeAll
    static void migrate() throws Exception {
        admin("DROP DATABASE IF EXISTS " + SCRATCH_DB);
        admin("CREATE DATABASE " + SCRATCH_DB);
        var dataSource = new DriverManagerDataSource(database(SCRATCH_DB),
                env("LMS_TEST_DB_USER", "lms"), env("LMS_TEST_DB_PASSWORD", "lms"));
        Flyway.configure().dataSource(dataSource).locations("classpath:db/migration").load().migrate();
        jdbc = new JdbcTemplate(dataSource);
        service = new LeakInvestigationService(jdbc);
    }

    @AfterAll
    static void drop() throws Exception {
        admin("DROP DATABASE IF EXISTS " + SCRATCH_DB);
    }

    private static String result(UUID bookId, String summary) {
        return """
                {"window":{"from":"2026-11-01T00:00:00Z","to":"2026-12-01T00:00:00Z","book_id":%s},
                 "total_candidates_evaluated":3,"model":"gemini-x","summary":"%s",
                 "ranked_suspects":[{"rank":1,"user_id":"%s","email":"r@lms.local","deterministic_score":41.7}]}
                """.formatted(bookId == null ? "null" : "\"" + bookId + "\"", summary, UUID.randomUUID());
    }

    @Test
    void savesAndReadsBackWithUnknownReferencesAsNull() {
        UUID id = service.record(UUID.randomUUID(), UUID.randomUUID(), result(UUID.randomUUID(), "Một"));

        var saved = service.get(id);

        // Admin, sách và token không có trong DB: lưu NULL thay vì vỡ khóa ngoại
        assertThat(saved.adminId()).isNull();
        assertThat(saved.bookId()).isNull();
        assertThat(saved.directMatchTokenId()).isNull();
        assertThat(saved.windowFrom()).isEqualTo(Instant.parse("2026-11-01T00:00:00Z"));
        assertThat(saved.candidateCount()).isEqualTo(3);
        assertThat(saved.suspectCount()).isEqualTo(1);
        assertThat(saved.topSuspectScore()).isEqualByComparingTo(new BigDecimal("41.7"));
        assertThat(saved.result().path("ranked_suspects").path(0).path("email").asString()).isEqualTo("r@lms.local");
    }

    @Test
    void listsNewestFirstAndFiltersByBook() {
        UUID bookId = UUID.randomUUID();
        jdbc.update("""
                INSERT INTO book (id, title, status, total_copies, available_copies, created_at, updated_at)
                VALUES (?, 'Sách thử', 'ACTIVE', 1, 1, now(), now())
                """, bookId);
        UUID older = service.record(null, null, result(bookId, "Cũ"));
        UUID newer = service.record(null, null, result(bookId, "Mới"));
        jdbc.update("UPDATE leak_investigation SET created_at = created_at - interval '1 hour' WHERE id = ?", older);

        var page = service.list(0, bookId);

        assertThat(page.getTotalElements()).isEqualTo(2);
        assertThat(page.getContent()).extracting("id").containsExactly(newer, older);
        assertThat(page.getContent().get(0).bookTitle()).isEqualTo("Sách thử");
        assertThat(page.getContent().get(0).result()).isNull();
        assertThat(service.list(0, UUID.randomUUID()).getTotalElements()).isZero();
    }

    @Test
    void unknownIdIsNotFound() {
        assertThatThrownBy(() -> service.get(UUID.randomUUID())).isInstanceOf(ApiException.class);
    }
}
