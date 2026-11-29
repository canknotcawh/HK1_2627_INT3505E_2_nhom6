package com.soa.gr6.lms.dto;

import com.soa.gr6.lms.config.openapi.ApiExamples;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

public record EmailVerificationConfirmRequest(
        @Email @Size(max = 255) @Schema(example = ApiExamples.EMAIL) String email,
        @Pattern(regexp = "[0-9]{6}") @Schema(example = ApiExamples.VERIFICATION_CODE) String code,
        @Size(max = 128)
        @Schema(description = "Dùng thay cho email + code khi xác thực bằng token trong email")
        String token) {

    @AssertTrue(message = "provide either email and code, or token")
    @Schema(hidden = true)
    public boolean isValidCombination() {
        boolean hasToken = token != null && !token.isBlank();
        boolean hasCode = code != null && !code.isBlank();
        boolean hasEmail = email != null && !email.isBlank();
        return hasToken ? !hasCode && !hasEmail : hasCode && hasEmail;
    }
}
