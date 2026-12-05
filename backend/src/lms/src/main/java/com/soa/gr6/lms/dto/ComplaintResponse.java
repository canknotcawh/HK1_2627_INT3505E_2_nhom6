package com.soa.gr6.lms.dto;

import java.time.Instant;
import java.util.UUID;

/** Ảnh bằng chứng không nằm trong JSON: lấy riêng qua /admin/complaints/{id}/image. */
public record ComplaintResponse(
        UUID id,
        String code,
        UUID reporterUserId,
        String reporterEmail,
        String reporterName,
        String reason,
        UUID bookId,
        String bookTitle,
        String sourceUrl,
        String description,
        String status,
        String adminResponse,
        String resolvedByEmail,
        Instant resolvedAt,
        Instant createdAt) {
}
