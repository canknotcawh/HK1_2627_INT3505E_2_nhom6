package com.soa.gr6.lms.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/** CONFIRMED: đã xác nhận có rò rỉ (hoặc đã chuyển sang điều tra); DISMISSED: không đủ cơ sở. Độc giả nhận phản hồi. */
public record ComplaintResolveRequest(@NotNull Decision decision, @NotBlank @Size(max = 2000) String response) {

    public enum Decision { CONFIRMED, DISMISSED }
}
