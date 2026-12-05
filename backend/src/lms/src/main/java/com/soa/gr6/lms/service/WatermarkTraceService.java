package com.soa.gr6.lms.service;

import com.soa.gr6.lms.dto.WatermarkTraceResponse;
import com.soa.gr6.lms.dto.WatermarkTraceResponse.Candidate;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import java.sql.Timestamp;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;

/** Tra người đọc từ chữ watermark trên ảnh: AI đọc chữ, DB tìm canary token có email hoặc mã khớp. */
@Service
public class WatermarkTraceService {

    private static final JsonMapper JSON = JsonMapper.builder().build();
    private static final int MIN_PARTIAL_CODE = 3;
    private static final int MAX_CANDIDATES = 10;
    private static final String TOKEN_PREFIX = "cnr_";

    private final LeakPredictionService ai;
    private final JdbcTemplate jdbc;

    public WatermarkTraceService(LeakPredictionService ai, JdbcTemplate jdbc) {
        this.ai = ai;
        this.jdbc = jdbc;
    }

    public WatermarkTraceResponse trace(byte[] image, MediaType type, UUID adminId) {
        JsonNode json = JSON.readTree(ai.readWatermark(image, type, adminId));
        List<String> emails = strings(json.path("emails"));
        List<String> codes = strings(json.path("cnr_codes"));
        WatermarkTraceResponse.Read read = new WatermarkTraceResponse.Read(emails, codes, strings(json.path("datetimes")));
        return new WatermarkTraceResponse(read, candidates(emails, codes));
    }

    private List<Candidate> candidates(List<String> emails, List<String> codes) {
        List<String> usableCodes = codes.stream().filter(code -> code.length() >= MIN_PARTIAL_CODE).toList();
        if (emails.isEmpty() && usableCodes.isEmpty()) {
            return List.of();
        }
        List<Object> args = new ArrayList<>();
        StringBuilder where = new StringBuilder();
        if (!emails.isEmpty()) {
            where.append("lower(u.email) = ANY (?)");
            args.add(emails.toArray(String[]::new));
        }
        for (String code : usableCodes) {
            if (where.length() > 0) {
                where.append(" OR ");
            }
            // ILIKE vì AI hay đọc nhầm chữ hoa/thường; thoát ký tự đặc biệt của LIKE rồi so lại chính xác ở Java
            where.append("t.token_prefix ILIKE ? ESCAPE '\\'");
            args.add("%" + escapeLike(code) + "%");
        }
        List<Candidate> rows = jdbc.query("""
                SELECT t.id, t.token_prefix, u.email, u.full_name, t.book_id, b.title, t.issued_at
                FROM canary_token t
                JOIN app_user u ON u.id = t.user_id
                JOIN book b ON b.id = t.book_id
                WHERE %s
                ORDER BY t.issued_at DESC
                LIMIT 200
                """.formatted(where), (rs, n) -> {
            String suffix = rs.getString("token_prefix").substring(TOKEN_PREFIX.length());
            Timestamp issued = rs.getTimestamp("issued_at");
            return new Candidate(rs.getObject("id", UUID.class), "CNR-" + suffix, rs.getString("email"),
                    rs.getString("full_name"), rs.getObject("book_id", UUID.class), rs.getString("title"),
                    issued == null ? null : issued.toInstant(),
                    emails.contains(rs.getString("email").toLowerCase()), codeMatch(suffix, codes));
        }, args.toArray());
        return rows.stream()
                .sorted(Comparator.comparingInt(WatermarkTraceService::strength).reversed()
                        .thenComparing(Candidate::issuedAt, Comparator.nullsLast(Comparator.reverseOrder())))
                .limit(MAX_CANDIDATES).toList();
    }

    /** FULL khi trùng đúng cả mã (kể cả hoa/thường), PARTIAL khi mã đọc được là một đoạn của mã thật (ảnh bị cắt mép nên có thể chỉ thấy đầu, giữa hoặc đuôi). */
    static String codeMatch(String suffix, List<String> codes) {
        String result = "NONE";
        for (String code : codes) {
            if (suffix.equals(code)) {
                return "FULL";
            }
            if (code.length() >= MIN_PARTIAL_CODE && suffix.toLowerCase().contains(code.toLowerCase())) {
                result = "PARTIAL";
            }
        }
        return result;
    }

    private static int strength(Candidate c) {
        int score = c.emailMatch() ? 2 : 0;
        return score + switch (c.codeMatch()) {
            case "FULL" -> 3;
            case "PARTIAL" -> 2;
            default -> 0;
        };
    }

    private static String escapeLike(String value) {
        return value.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_");
    }

    private static List<String> strings(JsonNode node) {
        List<String> out = new ArrayList<>();
        if (node.isArray()) {
            node.forEach(item -> {
                if (item.isString() && !item.asString().isBlank()) {
                    out.add(item.asString().trim());
                }
            });
        }
        return out;
    }
}
