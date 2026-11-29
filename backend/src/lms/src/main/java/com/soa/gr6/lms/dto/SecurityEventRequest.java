package com.soa.gr6.lms.dto;

import com.soa.gr6.lms.domain.enums.SecurityEventSeverity;
import com.soa.gr6.lms.config.openapi.ApiExamples;
import com.soa.gr6.lms.domain.enums.SecurityEventType;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.util.UUID;

public record SecurityEventRequest(
        @NotNull(message = "Event type is required")
        @Schema(example = "SCREENSHOT_ATTEMPT")
        SecurityEventType eventType,

        @NotNull(message = "Severity is required")
        @Schema(example = "HIGH")
        SecurityEventSeverity severity,

        @Size(max = 1000, message = "Page URL must not exceed 1000 characters")
        @Schema(example = ApiExamples.SECURITY_PAGE_URL)
        String pageUrl,

        @Schema(example = ApiExamples.BOOK_ID)
        UUID bookId,

        @Size(max = 500, message = "Book title must not exceed 500 characters")
        @Schema(example = ApiExamples.BOOK_TITLE)
        String bookTitle,

        @Size(max = 2000, message = "Details must not exceed 2000 characters")
        @Schema(example = "Phat hien hanh vi chup man hinh khi dang doc sach.")
        String details
) {
}

