package com.soa.gr6.lms.dto;

import java.time.Instant;
import java.util.UUID;

public record ComplaintResponse(
        UUID id,
        String code,
        UUID userId,
        String email,
        String fullName,
        String kind,
        String message,
        String status,
        String adminResponse,
        String resolvedByEmail,
        Instant resolvedAt,
        boolean reactivated,
        boolean accountSuspended,
        Instant createdAt) {
}
