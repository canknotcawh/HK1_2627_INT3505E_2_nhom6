package com.soa.gr6.lms.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/** Quyết định của admin; reactivate chỉ có tác dụng khi chấp thuận và tài khoản đang bị tạm khóa. */
public record ComplaintResolveRequest(
        @NotNull Decision decision,
        @NotBlank @Size(max = 2000) String response,
        boolean reactivate) {

    public enum Decision { APPROVED, REJECTED }
}
