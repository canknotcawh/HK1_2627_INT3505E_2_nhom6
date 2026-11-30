package com.soa.gr6.lms.dto;

import java.time.Instant;

public record BookPreviewSessionResponse(String token, int pageCount, Instant expiresAt, DwtLayout dwtLayout,
                                         String fingerprint, String canaryCode, String watermarkText) {
    public BookPreviewSessionResponse(String token, int pageCount, Instant expiresAt, DwtLayout dwtLayout) {
        this(token, pageCount, expiresAt, dwtLayout, null, null, null);
    }
    public record DwtLayout(int blockSize, int footerHeight) {}
}
