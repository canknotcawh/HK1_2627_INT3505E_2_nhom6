package com.soa.gr6.lms.dto;

import com.soa.gr6.lms.config.openapi.ApiExamples;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

public record ReviewRequest(
        @NotNull(message = "Rating is required")
        @Min(value = 1, message = "Rating must be at least 1")
        @Max(value = 5, message = "Rating must be at most 5")
        @Schema(example = ApiExamples.REVIEW_RATING)
        Integer rating,

        @Size(max = 1000, message = "Comment must not exceed 1000 characters")
        @Schema(example = ApiExamples.REVIEW_COMMENT)
        String comment) {
}

