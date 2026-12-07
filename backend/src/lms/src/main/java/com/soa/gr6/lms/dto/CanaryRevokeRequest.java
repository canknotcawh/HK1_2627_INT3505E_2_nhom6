package com.soa.gr6.lms.dto;

import com.soa.gr6.lms.domain.enums.CanaryRevokeReason;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;

/**
 * Body của {@code PATCH /api/v1/admin/canary-tokens/{tokenId}}. Chỉ hỗ trợ chuyển sang {@code REVOKED};
 * lý do mặc định là ADMIN khi admin thu hồi từ giao diện.
 */
public record CanaryRevokeRequest(
        @NotNull @Pattern(regexp = "REVOKED", message = "status must be REVOKED") String status,
        CanaryRevokeReason reason) {

    public CanaryRevokeReason reasonOrDefault() {
        return reason == null ? CanaryRevokeReason.ADMIN : reason;
    }
}
