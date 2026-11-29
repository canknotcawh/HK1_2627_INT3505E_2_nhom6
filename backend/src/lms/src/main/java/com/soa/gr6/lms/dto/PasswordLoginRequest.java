package com.soa.gr6.lms.dto;

import com.soa.gr6.lms.config.openapi.ApiExamples;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;

public record PasswordLoginRequest(
        @NotBlank @Email @Schema(example = ApiExamples.EMAIL) String email,
        @NotBlank @Schema(example = ApiExamples.PASSWORD) String password) {
}
