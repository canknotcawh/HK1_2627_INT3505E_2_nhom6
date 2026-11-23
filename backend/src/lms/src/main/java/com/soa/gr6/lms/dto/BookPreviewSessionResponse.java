package com.soa.gr6.lms.dto;

import java.time.Instant;

public record BookPreviewSessionResponse(String token, int pageCount, Instant expiresAt, DwtLayout dwtLayout) {
    public record DwtLayout(int blockSize, int footerHeight) {}
}
