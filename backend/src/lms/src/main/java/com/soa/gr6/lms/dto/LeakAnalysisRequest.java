package com.soa.gr6.lms.dto;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonProperty;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;

import java.time.Instant;
import java.util.UUID;

/**
 * Tham số phân tích rò rỉ, theo hợp đồng snake_case của ai-leak-predictor. Mọi trường đều tùy chọn
 * (mặc định 30 ngày gần nhất, top 10). {@code direct_match_token_id} là canary token đọc được trên ảnh rò:
 * backend tra ra người đọc để AI cộng bằng chứng "khớp canary" và liệt kê họ đầu bảng, và lấy sách của token khi chưa chọn sách.
 * {@code page_number} và {@code captured_at} là điều admin biết về ảnh rò (trang nào, chụp lúc nào), đều tùy chọn
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record LeakAnalysisRequest(
        @JsonProperty("from") Instant from,
        @JsonProperty("to") Instant to,
        @JsonProperty("book_id") UUID bookId,
        @JsonProperty("top_k") @Min(1) @Max(100) Integer topK,
        @JsonProperty("direct_match_token_id") UUID directMatchTokenId,
        @JsonProperty("page_number") @Min(1) @Max(100_000) Integer pageNumber,
        @JsonProperty("captured_at") Instant capturedAt) {

    public LeakAnalysisRequest(Instant from, Instant to, UUID bookId, Integer topK, UUID directMatchTokenId) {
        this(from, to, bookId, topK, directMatchTokenId, null, null);
    }

    public LeakAnalysisRequest(Instant from, Instant to, UUID bookId, Integer topK) {
        this(from, to, bookId, topK, null, null, null);
    }

    public static LeakAnalysisRequest empty() {
        return new LeakAnalysisRequest(null, null, null, null, null, null, null);
    }
}
