package com.soa.gr6.lms.dto;

import com.soa.gr6.lms.config.openapi.ApiExamples;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import com.soa.gr6.lms.validation.StrongPassword;

public record ChangePasswordRequest(
        @NotBlank @Schema(example = ApiExamples.PASSWORD) String currentPassword,
        @NotBlank @Size(min = 8, max = 100) @StrongPassword @Schema(example = ApiExamples.NEW_PASSWORD) String newPassword) {
}
