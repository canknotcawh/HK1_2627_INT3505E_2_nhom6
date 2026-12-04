package com.soa.gr6.lms.service.identity;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.util.Optional;

import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;

import com.soa.gr6.lms.exception.ApiException;
import com.soa.gr6.lms.exception.ErrorCode;
import com.soa.gr6.lms.repository.PasswordResetTokenRepository;

/**
 * F-02: token đặt lại mật khẩu không hợp lệ phải trả cùng mã lỗi với mã/liên kết xác thực email
 * (400 {@code EMAIL_VERIFICATION_INVALID}), không phải 401 {@code UNAUTHORIZED}.
 */
class PasswordManagementServiceTest {

    private final PasswordResetTokenRepository resetTokens = mock(PasswordResetTokenRepository.class);

    // Chỉ resetTokens được dùng trên nhánh token không tồn tại.
    private final PasswordManagementService service = new PasswordManagementService(
            null, resetTokens, null, null, null, "no-reply@lms.local", "http://localhost:5173");

    @Test
    void unknownResetTokenUsesTheEmailVerificationErrorCode() {
        when(resetTokens.findByHashForUpdate(anyString())).thenReturn(Optional.empty());

        ApiException error = assertThrows(ApiException.class,
                () -> service.confirmReset("bogus-token", "Password123!"));

        assertThat(error.getErrorCode()).isEqualTo(ErrorCode.EMAIL_VERIFICATION_INVALID);
        assertThat(error.getErrorCode().getStatus()).isEqualTo(HttpStatus.BAD_REQUEST);
    }
}
