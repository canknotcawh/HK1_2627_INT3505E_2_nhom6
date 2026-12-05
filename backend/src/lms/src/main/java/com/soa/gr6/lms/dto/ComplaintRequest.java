package com.soa.gr6.lms.dto;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/** Khiếu nại gửi công khai: người bị tạm khóa không đăng nhập được nên định danh bằng email. */
public record ComplaintRequest(
        @NotBlank @Email @Size(max = 255) String email,
        @NotBlank @Size(max = 255) String fullName,
        @NotNull Kind kind,
        @NotBlank @Size(min = 20, max = 2000) String message) {

    public enum Kind { SUSPENDED, TOKEN_REVOKED, OTHER }
}
