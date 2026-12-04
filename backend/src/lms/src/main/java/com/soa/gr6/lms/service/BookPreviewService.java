package com.soa.gr6.lms.service;

import com.soa.gr6.lms.dto.BookPreviewLogResponse;
import com.soa.gr6.lms.dto.BookPreviewAnalysisResponse;
import com.soa.gr6.lms.dto.BookPreviewSessionResponse;
import org.springframework.data.domain.Page;

import java.io.InputStream;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

public interface BookPreviewService {
    boolean hasPdf(UUID bookId);

    BookPreviewSessionResponse start(UUID bookId, UUID userId);

    /**
     * Phiên preview "nhẹ" cho bản đọc thử Google Books: không có trang PDF để vẽ, chỉ để có mã phiên
     * (nhúng vào QR trên lớp phủ) gắn với canary token. Trả về mã phiên 12 ký tự hex.
     */
    String startExternal(UUID bookId, UUID userId, UUID canaryTokenId, Instant expiresAt);

    void recordEvent(UUID bookId, String token, String event, String reason);

    byte[] page(UUID bookId, int pageNumber, String token);

    Page<BookPreviewLogResponse> logs(int page);

    Page<BookPreviewLogResponse> logs(int page, String query, Instant from, Instant to, Boolean hasCanary);

    List<BookPreviewLogResponse> logsByCanary(UUID tokenId);

    BookPreviewLogResponse lookup(String fingerprint);

    BookPreviewLogResponse lookupImage(InputStream png);

    BookPreviewAnalysisResponse analyzeImage(InputStream image, String referenceFingerprint, Integer referencePage);

    byte[] originalPage(String fingerprint, int pageNumber);
}
