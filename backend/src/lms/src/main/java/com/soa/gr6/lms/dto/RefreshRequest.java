package com.soa.gr6.lms.dto;

import com.soa.gr6.lms.config.openapi.ApiExamples;
import io.swagger.v3.oas.annotations.media.Schema;

import jakarta.validation.constraints.NotBlank;

public record RefreshRequest(
        @NotBlank @Schema(example = ApiExamples.REFRESH_TOKEN) String refreshToken) {
}
