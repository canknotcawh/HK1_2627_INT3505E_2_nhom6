package com.soa.gr6.lms.dto;

import com.soa.gr6.lms.domain.enums.ComplaintStatus;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

public record ComplaintUpdateRequest(
        @NotNull ComplaintStatus status,
        @Size(max = 5000) String adminNote
) {}

