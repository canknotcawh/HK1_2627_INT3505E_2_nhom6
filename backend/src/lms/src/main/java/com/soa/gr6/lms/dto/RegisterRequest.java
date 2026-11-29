package com.soa.gr6.lms.dto;

import com.soa.gr6.lms.config.openapi.ApiExamples;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import com.soa.gr6.lms.validation.StrongPassword;

public record RegisterRequest(
        @NotBlank @Email @Schema(example = ApiExamples.EMAIL) String email,
        @NotBlank @Size(min = 8, max = 100) @StrongPassword @Schema(example = ApiExamples.PASSWORD) String password,
        @NotBlank @Size(max = 255) @Schema(example = ApiExamples.FULL_NAME) String fullName) {
}
