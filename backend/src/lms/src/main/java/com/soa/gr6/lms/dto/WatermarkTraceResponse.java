package com.soa.gr6.lms.dto;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

/**
 * Kết quả đọc watermark trên ảnh rò: chữ AI đọc được và các canary token khớp. Đây là gợi ý để người điều tra
 * kiểm chứng, không phải kết luận: chữ bị cắt dở hoặc đọc sai là chuyện thường gặp.
 */
public record WatermarkTraceResponse(Read read, List<Candidate> candidates) {

    public record Read(List<String> emails, List<String> cnrCodes, List<String> datetimes) {
    }

    /** emailMatch: email đọc được là của chủ token; codeMatch: FULL (đúng cả 6 ký tự), PARTIAL (khớp phần đầu), NONE. */
    public record Candidate(UUID tokenId, String code, String email, String fullName, UUID bookId, String bookTitle,
                            Instant issuedAt, boolean emailMatch, String codeMatch) {
    }
}
