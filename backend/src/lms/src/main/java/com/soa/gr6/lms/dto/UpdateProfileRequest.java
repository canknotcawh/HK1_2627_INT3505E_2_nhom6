package com.soa.gr6.lms.dto;

import com.soa.gr6.lms.config.openapi.ApiExamples;
import io.swagger.v3.oas.annotations.media.Schema;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record UpdateProfileRequest(
        @NotBlank @Size(max = 255) @Schema(example = ApiExamples.FULL_NAME) String fullName) {
    public UpdateProfileRequest {
        if (fullName != null) {
            fullName = fullName.trim();
        }
    }
}
