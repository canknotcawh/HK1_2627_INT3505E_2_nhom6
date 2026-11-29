package com.soa.gr6.lms.dto;

import io.swagger.v3.oas.annotations.media.Schema;

import com.soa.gr6.lms.domain.enums.CanaryPurpose;
import jakarta.validation.constraints.NotNull;

public record ReadingAccessRequest(
        @NotNull @Schema(example = "READ") CanaryPurpose purpose) {
}
