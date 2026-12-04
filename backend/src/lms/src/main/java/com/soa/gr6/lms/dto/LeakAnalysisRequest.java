package com.soa.gr6.lms.dto;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonProperty;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;

import java.time.Instant;
import java.util.UUID;

/**
 * Tham số phân tích rò rỉ, giữ nguyên hợp đồng snake_case của ai-leak-predictor vì
 * endpoint admin chỉ là proxy. Mọi trường đều tùy chọn (mặc định 30 ngày gần nhất, top 10).
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record LeakAnalysisRequest(
        @JsonProperty("from") Instant from,
        @JsonProperty("to") Instant to,
        @JsonProperty("book_id") UUID bookId,
        @JsonProperty("top_k") @Min(1) @Max(100) Integer topK) {

    public static LeakAnalysisRequest empty() {
        return new LeakAnalysisRequest(null, null, null, null);
    }
}
