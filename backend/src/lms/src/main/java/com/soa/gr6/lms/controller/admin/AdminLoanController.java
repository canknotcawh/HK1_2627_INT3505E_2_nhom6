package com.soa.gr6.lms.controller.admin;

import com.soa.gr6.lms.domain.enums.LoanStatus;
import com.soa.gr6.lms.dto.LoanResponse;
import com.soa.gr6.lms.exception.ApiException;
import com.soa.gr6.lms.exception.ErrorCode;
import com.soa.gr6.lms.service.LoanService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.web.PageableDefault;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/admin")
public class AdminLoanController {

    private final LoanService loanService;

    public AdminLoanController(LoanService loanService) {
        this.loanService = loanService;
    }

    @GetMapping("/loans")
    public Page<LoanResponse> listLoans(
            @RequestParam(required = false) LoanStatus status,
            @PageableDefault(size = 20, sort = "borrowedAt") Pageable pageable) {
        return loanService.listLoans(status, pageable);
    }

    @GetMapping("/loans/{loanId}")
    public LoanResponse getLoan(@PathVariable UUID loanId) {
        return loanService.getLoan(loanId);
    }

    @GetMapping("/users/{userId}/loans")
    public Page<LoanResponse> listUserLoans(
            @PathVariable UUID userId,
            @RequestParam(required = false) LoanStatus status,
            @PageableDefault(size = 20, sort = "borrowedAt") Pageable pageable) {
        return loanService.listUserLoans(userId, status, pageable);
    }

    /**
     * Chuyển trạng thái khoản mượn. {@code RETURNED}: xác nhận đã nhận sách (khoản mượn đang LOST thì là tìm
     * lại được sách); {@code LOST}: báo mất. Trạng thái khác do hệ thống tự chuyển nên trả {@code 400}.
     */
    @PatchMapping("/loans/{loanId}")
    public LoanResponse updateStatus(@PathVariable UUID loanId, @Valid @RequestBody LoanStatusRequest request) {
        return switch (request.status()) {
            case RETURNED -> LoanStatus.LOST.name().equals(loanService.getLoan(loanId).status())
                    ? loanService.recoverLostLoan(loanId)
                    : loanService.returnBook(loanId);
            case LOST -> loanService.markLost(loanId);
            default -> throw new ApiException(ErrorCode.VALIDATION_FAILED);
        };
    }

    /** Từ chối yêu cầu trả sách: khoản mượn quay về ACTIVE, hoặc OVERDUE nếu đã quá hạn. */
    @DeleteMapping("/loans/{loanId}/return-request")
    public LoanResponse rejectReturnRequest(@PathVariable UUID loanId) {
        return loanService.rejectReturnRequest(loanId);
    }

    /** Quét một lượt: mọi khoản mượn ACTIVE đã quá hạn chuyển sang OVERDUE. */
    @PostMapping("/loans/overdue-scans")
    public Map<String, Integer> scanOverdue() {
        return Map.of("updated", loanService.markOverdueLoans());
    }

    public record LoanStatusRequest(@NotNull LoanStatus status) {
    }
}
