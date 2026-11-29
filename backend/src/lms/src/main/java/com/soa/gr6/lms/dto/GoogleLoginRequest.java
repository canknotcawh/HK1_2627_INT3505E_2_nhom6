package com.soa.gr6.lms.dto;

import io.swagger.v3.oas.annotations.media.Schema;

import jakarta.validation.constraints.NotBlank;

public record GoogleLoginRequest(
        @NotBlank
        @Schema(example = "eyJhbGciOiJSUzI1NiIsImtpZCI6Imdvb2dsZS1rZXkifQ.eyJzdWIiOiIxMjM0NTY3ODkwIn0.signature")
        String idToken) {
}
