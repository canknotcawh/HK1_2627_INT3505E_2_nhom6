package com.soa.gr6.lms.service;

import com.soa.gr6.lms.exception.ApiException;
import com.soa.gr6.lms.exception.ErrorCode;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;

import java.math.BigDecimal;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class LeakInvestigationServiceTest {

    /** Ghi lại tham số của lệnh INSERT thay vì chạy SQL */
    private static final class RecordingJdbc extends JdbcTemplate {
        Object[] args;

        @Override
        public int update(String sql, Object... args) {
            this.args = args;
            return 1;
        }
    }

    private final RecordingJdbc jdbc = new RecordingJdbc();
    private final LeakInvestigationService service = new LeakInvestigationService(jdbc);

    @Test
    void storesScopeFromTheAiResponseAndATopSuspectSnapshot() {
        UUID admin = UUID.randomUUID();
        UUID token = UUID.randomUUID();
        UUID book = UUID.randomUUID();
        UUID reader = UUID.randomUUID();
        String json = """
                {"window":{"from":"2026-11-01T00:00:00Z","to":"2026-12-01T00:00:00+00:00","book_id":"%s"},
                 "total_candidates_evaluated":7,"model":"gemini-x","summary":"Tóm tắt",
                 "ranked_suspects":[{"rank":1,"user_id":"%s","email":"r@lms.local","deterministic_score":41.7},
                                    {"rank":2,"user_id":"%s","email":"s@lms.local","deterministic_score":3.0}]}
                """.formatted(book, reader, UUID.randomUUID());

        UUID id = service.record(admin, token, json);

        assertThat(jdbc.args).containsExactly(id, admin, book, token,
                Timestamp.from(Instant.parse("2026-11-01T00:00:00Z")),
                Timestamp.from(Instant.parse("2026-12-01T00:00:00Z")),
                "gemini-x", 7, 2, reader, "r@lms.local", new BigDecimal("41.7"), "Tóm tắt", json);
    }

    @Test
    void emptyRankingAndNoBookAreStoredAsNulls() {
        String json = """
                {"window":{"from":"2026-11-01T00:00:00Z","to":"2026-12-01T00:00:00Z","book_id":null},
                 "total_candidates_evaluated":0,"model":"none","summary":"Không có","ranked_suspects":[]}
                """;

        service.record(null, null, json);

        assertThat(jdbc.args[2]).isNull();
        assertThat(jdbc.args[8]).isEqualTo(0);
        assertThat(jdbc.args[9]).isNull();
        assertThat(jdbc.args[10]).isNull();
        assertThat(jdbc.args[11]).isNull();
    }

    @Test
    void responseWithoutWindowIsRejected() {
        assertThatThrownBy(() -> service.record(null, null, "{\"summary\":\"x\"}"))
                .isInstanceOf(IllegalArgumentException.class);
        assertThat(jdbc.args).isNull();
    }

    @Test
    void negativePageIsAValidationError() {
        assertThatThrownBy(() -> service.list(-1, null))
                .isInstanceOfSatisfying(ApiException.class, e ->
                        assertThat(e.getErrorCode()).isEqualTo(ErrorCode.VALIDATION_FAILED));
    }
}
