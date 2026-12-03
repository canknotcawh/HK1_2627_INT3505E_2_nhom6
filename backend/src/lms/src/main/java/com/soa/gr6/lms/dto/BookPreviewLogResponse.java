package com.soa.gr6.lms.dto;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

public record BookPreviewLogResponse(String fingerprint, UUID bookId, String bookTitle, UUID userId,
                                     String readerName, Instant createdAt, Instant expiresAt, List<Integer> pageNumbers,
                                     Double confidencePercent, UUID canaryTokenId) {
    public BookPreviewLogResponse(String fingerprint, UUID bookId, String bookTitle, UUID userId,
                                  String readerName, Instant createdAt, Instant expiresAt,
                                  List<Integer> pageNumbers, Double confidencePercent) {
        this(fingerprint, bookId, bookTitle, userId, readerName, createdAt, expiresAt, pageNumbers, confidencePercent, null);
    }
}
