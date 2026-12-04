package com.soa.gr6.lms.service;

import com.soa.gr6.lms.dto.LeakInvestigationResponse;
import com.soa.gr6.lms.exception.ApiException;
import com.soa.gr6.lms.exception.ErrorCode;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.stereotype.Service;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import java.math.BigDecimal;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/** Lưu và đọc lại lịch sử điều tra rò rỉ (bảng leak_investigation) */
@Service
public class LeakInvestigationService {

    static final int PAGE_SIZE = 20;
    private static final JsonMapper JSON = JsonMapper.builder().build();

    private static final String SELECT = """
            SELECT i.id, i.created_at, i.admin_id, a.email AS admin_email, i.book_id, b.title AS book_title,
                   i.direct_match_token_id, i.window_from, i.window_to, i.model, i.candidate_count, i.suspect_count,
                   i.top_suspect_user_id, i.top_suspect_email, i.top_suspect_score, i.summary%s
            FROM leak_investigation i
            LEFT JOIN app_user a ON a.id = i.admin_id
            LEFT JOIN book b ON b.id = i.book_id
            """;

    private final JdbcTemplate jdbc;

    public LeakInvestigationService(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    /**
     * Ghi một lần phân tích thành công. Phạm vi (cửa sổ, sách) lấy từ phản hồi của AI vì đó là phạm vi đã dùng
     * thật, kể cả khi admin bỏ trống và AI tự lấy mặc định. Id không còn tồn tại (sách, token) được lưu là NULL
     */
    public UUID record(UUID adminId, UUID directMatchTokenId, String resultJson) {
        JsonNode result = JSON.readTree(resultJson);
        JsonNode window = result.path("window");
        JsonNode suspects = result.path("ranked_suspects");
        JsonNode top = suspects.path(0);
        UUID id = UUID.randomUUID();
        jdbc.update("""
                INSERT INTO leak_investigation (id, admin_id, book_id, direct_match_token_id, window_from, window_to,
                    model, candidate_count, suspect_count, top_suspect_user_id, top_suspect_email, top_suspect_score,
                    summary, result)
                VALUES (?, (SELECT id FROM app_user WHERE id = ?), (SELECT id FROM book WHERE id = ?),
                    (SELECT id FROM canary_token WHERE id = ?), ?, ?, ?, ?, ?, ?, ?, ?, ?, CAST(? AS jsonb))
                """,
                id, adminId, uuid(window.path("book_id")), directMatchTokenId,
                timestamp(window.path("from")), timestamp(window.path("to")),
                result.path("model").asString(""), result.path("total_candidates_evaluated").asInt(0), suspects.size(),
                uuid(top.path("user_id")), top.path("email").isString() ? top.path("email").asString() : null,
                top.path("deterministic_score").isNumber() ? top.path("deterministic_score").decimalValue() : null,
                result.path("summary").asString(""), resultJson);
        return id;
    }

    /** Các lần điều tra mới nhất trước, lọc theo sách nếu có */
    public Page<LeakInvestigationResponse> list(int page, UUID bookId) {
        if (page < 0) {
            throw new ApiException(ErrorCode.VALIDATION_FAILED);
        }
        String where = bookId == null ? "" : "WHERE i.book_id = ?\n";
        Object[] filter = bookId == null ? new Object[0] : new Object[] {bookId};
        Long total = jdbc.queryForObject("SELECT count(*) FROM leak_investigation i " + where, Long.class, filter);

        List<Object> args = new ArrayList<>(List.of(filter));
        args.add(PAGE_SIZE);
        args.add((long) page * PAGE_SIZE);
        List<LeakInvestigationResponse> rows = jdbc.query(SELECT.formatted("") + where
                + "ORDER BY i.created_at DESC, i.id LIMIT ? OFFSET ?", row(false), args.toArray());
        return new PageImpl<>(rows, PageRequest.of(page, PAGE_SIZE), total == null ? 0 : total);
    }

    public LeakInvestigationResponse get(UUID id) {
        return jdbc.query(SELECT.formatted(", i.result::text AS result") + "WHERE i.id = ?", row(true), id)
                .stream().findFirst()
                .orElseThrow(() -> new ApiException(ErrorCode.LEAK_INVESTIGATION_NOT_FOUND));
    }

    private static RowMapper<LeakInvestigationResponse> row(boolean withResult) {
        return (rs, n) -> new LeakInvestigationResponse(
                rs.getObject("id", UUID.class),
                instant(rs, "created_at"),
                rs.getObject("admin_id", UUID.class),
                rs.getString("admin_email"),
                rs.getObject("book_id", UUID.class),
                rs.getString("book_title"),
                rs.getObject("direct_match_token_id", UUID.class),
                instant(rs, "window_from"),
                instant(rs, "window_to"),
                rs.getString("model"),
                rs.getInt("candidate_count"),
                rs.getInt("suspect_count"),
                rs.getObject("top_suspect_user_id", UUID.class),
                rs.getString("top_suspect_email"),
                rs.getObject("top_suspect_score", BigDecimal.class),
                rs.getString("summary"),
                withResult ? JSON.readTree(rs.getString("result")) : null);
    }

    private static Instant instant(ResultSet rs, String column) throws SQLException {
        Timestamp value = rs.getTimestamp(column);
        return value == null ? null : value.toInstant();
    }

    private static UUID uuid(JsonNode node) {
        return node.isString() ? UUID.fromString(node.asString()) : null;
    }

    /** Pydantic ghi datetime kèm múi giờ ("Z" hoặc "+00:00"); thiếu thì phản hồi không hợp lệ để lưu. */
    private static Timestamp timestamp(JsonNode node) {
        if (!node.isString()) {
            throw new IllegalArgumentException("AI response has no analysis window");
        }
        return Timestamp.from(OffsetDateTime.parse(node.asString()).toInstant());
    }
}
