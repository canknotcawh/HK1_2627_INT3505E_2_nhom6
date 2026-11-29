package com.soa.gr6.lms.dto;

import com.soa.gr6.lms.config.openapi.ApiExamples;
import io.swagger.v3.oas.annotations.media.Schema;

import jakarta.validation.constraints.NotNull;

import java.util.UUID;

public record CategoryMergeRequest(
        @NotNull @Schema(example = ApiExamples.CATEGORY_ID) UUID targetId) {
}
