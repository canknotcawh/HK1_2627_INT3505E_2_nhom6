package com.soa.gr6.lms.dto;

import com.fasterxml.jackson.annotation.JsonInclude;
import tools.jackson.databind.JsonNode;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

/**
 * Một lần điều tra rò rỉ đã lưu. Danh sách không kèm {@code result}; xem chi tiết thì {@code result} là nguyên
 * JSON ai-leak-predictor đã trả (snake_case), cùng dạng với phản hồi của POST /analyze
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record LeakInvestigationResponse(
        UUID id,
        Instant createdAt,
        UUID adminId,
        String adminEmail,
        UUID bookId,
        String bookTitle,
        UUID directMatchTokenId,
        Instant windowFrom,
        Instant windowTo,
        String model,
        int candidateCount,
        int suspectCount,
        UUID topSuspectUserId,
        String topSuspectEmail,
        BigDecimal topSuspectScore,
        String summary,
        JsonNode result) {
}
