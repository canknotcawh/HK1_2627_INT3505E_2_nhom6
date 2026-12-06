package com.soa.gr6.lms.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/**
 * Body của {@code PATCH /api/v1/admin/complaints/{id}}. CONFIRMED: đã xác nhận có rò rỉ (hoặc đã chuyển sang
 * điều tra); DISMISSED: không đủ cơ sở. Độc giả nhận phản hồi {@code adminResponse}.
 */
public record ComplaintResolveRequest(@NotNull Decision status, @NotBlank @Size(max = 2000) String adminResponse) {

    public enum Decision { CONFIRMED, DISMISSED }
}
