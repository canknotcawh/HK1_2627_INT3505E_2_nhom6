package com.soa.gr6.lms.controller.admin;

import java.util.UUID;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.web.PageableDefault;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.soa.gr6.lms.domain.enums.UserRole;
import com.soa.gr6.lms.domain.enums.UserStatus;
import com.soa.gr6.lms.dto.AdminUserResponse;
import com.soa.gr6.lms.exception.ApiException;
import com.soa.gr6.lms.exception.ErrorCode;
import com.soa.gr6.lms.security.AuthenticatedUser;
import com.soa.gr6.lms.service.AdminUserService;

@RestController
@RequestMapping("/api/v1/admin/users")
public class AdminUserController {
    private final AdminUserService adminUserService;

    public AdminUserController(AdminUserService adminUserService) {
        this.adminUserService = adminUserService;
    }

    @GetMapping
    public Page<AdminUserResponse> searchUsers(
            @AuthenticationPrincipal AuthenticatedUser admin,
            @RequestParam(required = false) String q,
            @RequestParam(required = false) UserStatus status,
            @RequestParam(required = false) UserRole role,
            @PageableDefault(size = 20, sort = "createdAt") Pageable pageable) {
        return adminUserService.searchUsers(q, status, role, pageable, admin.id());
    }

    @GetMapping("/{userId}")
    public AdminUserResponse getUser(@AuthenticationPrincipal AuthenticatedUser admin, @PathVariable UUID userId) {
        return adminUserService.getUser(admin.id(), userId);
    }

    /**
     * Cập nhật một phần: {@code status} (ACTIVE | SUSPENDED) để khóa/mở khóa, {@code role} (USER | ADMIN) để
     * hạ/nâng quyền. Gửi ít nhất một trường; có cả hai thì đổi trạng thái trước rồi đổi vai trò.
     */
    @PatchMapping("/{userId}")
    public AdminUserResponse update(@AuthenticationPrincipal AuthenticatedUser admin, @PathVariable UUID userId,
                                    @RequestBody AdminUserPatchRequest request) {
        if (request == null || (request.status() == null && request.role() == null)) {
            throw new ApiException(ErrorCode.VALIDATION_FAILED);
        }
        AdminUserResponse result = null;
        if (request.status() != null) {
            result = request.status() == UserStatus.SUSPENDED
                    ? adminUserService.suspendUser(admin.id(), userId)
                    : adminUserService.reactivateUser(admin.id(), userId);
        }
        if (request.role() != null) {
            result = request.role() == UserRole.ADMIN
                    ? adminUserService.promoteToAdmin(admin.id(), userId)
                    : adminUserService.demoteToUser(admin.id(), userId);
        }
        return result;
    }

    public record AdminUserPatchRequest(UserStatus status, UserRole role) {
    }
}
