package com.soa.gr6.lms.dto;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

public record BookPreviewLogResponse(String fingerprint, UUID bookId, String bookTitle, UUID userId,
                                     String readerName, Instant createdAt, Instant expiresAt, List<Integer> pageNumbers,
                                     Double confidencePercent, UUID canaryTokenId, String canaryCode) {
    public BookPreviewLogResponse(String fingerprint, UUID bookId, String bookTitle, UUID userId,
                                  String readerName, Instant createdAt, Instant expiresAt,
                                  List<Integer> pageNumbers, Double confidencePercent, UUID canaryTokenId) {
        this(fingerprint, bookId, bookTitle, userId, readerName, createdAt, expiresAt, pageNumbers, confidencePercent,
                canaryTokenId, null);
    }

    public BookPreviewLogResponse(String fingerprint, UUID bookId, String bookTitle, UUID userId,
                                  String readerName, Instant createdAt, Instant expiresAt,
                                  List<Integer> pageNumbers, Double confidencePercent) {
        this(fingerprint, bookId, bookTitle, userId, readerName, createdAt, expiresAt, pageNumbers, confidencePercent, null);
    }
}
