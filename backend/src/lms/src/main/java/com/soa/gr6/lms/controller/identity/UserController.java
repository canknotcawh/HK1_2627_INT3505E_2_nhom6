package com.soa.gr6.lms.controller.identity;

import java.util.UUID;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.web.PageableDefault;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import com.soa.gr6.lms.domain.enums.LoanStatus;
import com.soa.gr6.lms.dto.LoanResponse;
import com.soa.gr6.lms.dto.UserResponse;
import com.soa.gr6.lms.dto.UpdateProfileRequest;
import com.soa.gr6.lms.dto.ChangePasswordRequest;
import com.soa.gr6.lms.dto.MessageResponse;
import com.soa.gr6.lms.exception.LoanNotFoundException;
import com.soa.gr6.lms.security.AuthenticatedUser;
import com.soa.gr6.lms.service.LoanService;
import com.soa.gr6.lms.service.identity.UserService;
import com.soa.gr6.lms.service.identity.PasswordManagementService;

@RestController
@RequestMapping("/api/v1/users")
public class UserController {

    private final UserService userService;
    private final LoanService loanService;
    private final PasswordManagementService passwordManagementService;

    public UserController(UserService userService, LoanService loanService, PasswordManagementService passwordManagementService) {
        this.userService = userService;
        this.loanService = loanService;
        this.passwordManagementService = passwordManagementService;
    }

    @GetMapping("/me")
    public UserResponse me(@AuthenticationPrincipal AuthenticatedUser principal) {
        return userService.getCurrentUser(principal.id());
    }

    @PatchMapping("/me")
    public UserResponse updateProfile(@AuthenticationPrincipal AuthenticatedUser principal,
                                      @Valid @RequestBody UpdateProfileRequest request) {
        return userService.updateFullName(principal.id(), request.fullName());
    }

    @PutMapping("/me/password")
    public MessageResponse changePassword(@AuthenticationPrincipal AuthenticatedUser principal,
                                          @Valid @RequestBody ChangePasswordRequest request) {
        passwordManagementService.changePassword(principal.id(), request.currentPassword(), request.newPassword());
        return new MessageResponse("Password changed. Other sessions have been signed out.");
    }

    @GetMapping("/me/loans")
    public Page<LoanResponse> listMyLoans(
            @AuthenticationPrincipal AuthenticatedUser principal,
            @RequestParam(required = false) LoanStatus status,
            @PageableDefault(size = 20, sort = "borrowedAt") Pageable pageable) {
        return loanService.listUserLoans(principal.id(), status, pageable);
    }

    @PostMapping("/me/loans")
    @ResponseStatus(HttpStatus.CREATED)
    public LoanResponse borrow(
            @AuthenticationPrincipal AuthenticatedUser principal, @Valid @RequestBody BorrowRequest request) {
        return loanService.borrowBook(principal.id(), request.bookId());
    }

    /** Gửi yêu cầu trả sách (loan chuyển sang PENDING_RETURN, chờ admin xác nhận). Gọi lại không đổi gì thêm. */
    @PutMapping("/me/loans/{loanId}/return-request")
    public LoanResponse requestReturn(@AuthenticationPrincipal AuthenticatedUser principal, @PathVariable UUID loanId) {
        requireOwnLoan(principal, loanId);
        return loanService.requestReturn(loanId);
    }

    /** Mỗi lần gia hạn là một bản ghi gia hạn mới; trả về khoản mượn với hạn trả mới. */
    @PostMapping("/me/loans/{loanId}/renewals")
    @ResponseStatus(HttpStatus.CREATED)
    public LoanResponse renew(@AuthenticationPrincipal AuthenticatedUser principal, @PathVariable UUID loanId) {
        requireOwnLoan(principal, loanId);
        return loanService.renewLoan(loanId);
    }

    private void requireOwnLoan(AuthenticatedUser principal, UUID loanId) {
        if (!loanService.getLoan(loanId).userId().equals(principal.id())) {
            throw new LoanNotFoundException(loanId);
        }
    }

    public record BorrowRequest(@NotNull UUID bookId) {
    }
}
