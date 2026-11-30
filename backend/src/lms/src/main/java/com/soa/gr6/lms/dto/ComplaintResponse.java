package com.soa.gr6.lms.dto;

import com.soa.gr6.lms.domain.enums.ComplaintStatus;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

public record ComplaintResponse(
        UUID id,
        UUID userId,
        String userEmail,
        String userFullName,
        String subject,
        String description,
        ComplaintStatus status,
        String adminNote,
        UUID handledById,
        String handledByEmail,
        Instant handledAt,
        Instant createdAt,
        Instant updatedAt,
        List<AttachmentInfo> attachments
) {
    public record AttachmentInfo(
            UUID id,
            String originalName,
            String contentType,
            long fileSize,
            Instant createdAt
    ) {}
}

