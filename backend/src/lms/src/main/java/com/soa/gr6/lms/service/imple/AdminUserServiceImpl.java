package com.soa.gr6.lms.service.imple;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.soa.gr6.lms.domain.User;
import com.soa.gr6.lms.domain.enums.UserRole;
import com.soa.gr6.lms.domain.enums.UserStatus;
import com.soa.gr6.lms.dto.AdminUserResponse;
import com.soa.gr6.lms.exception.ApiException;
import com.soa.gr6.lms.exception.ErrorCode;
import com.soa.gr6.lms.exception.InvalidDomainStateException;
import com.soa.gr6.lms.repository.UserRepository;
import com.soa.gr6.lms.service.AdminUserService;
import com.soa.gr6.lms.service.support.PageableSupport;
import com.soa.gr6.lms.service.identity.RefreshSessionService;

@Service
public class AdminUserServiceImpl implements AdminUserService {
    private static final Logger log = LoggerFactory.getLogger(AdminUserServiceImpl.class);
    static final int MAX_PAGE_SIZE = 100;

    private final UserRepository userRepository;
    private final RefreshSessionService refreshSessionService;

    public AdminUserServiceImpl(UserRepository userRepository, RefreshSessionService refreshSessionService) {
        this.userRepository = userRepository;
        this.refreshSessionService = refreshSessionService;
    }

    @Override
    @Transactional(readOnly = true)
    public Page<AdminUserResponse> searchUsers(
            String keyword, UserStatus status, UserRole role, Pageable pageable, UUID actorId) {
        Pageable clamped = PageableSupport.clamp(pageable, MAX_PAGE_SIZE);
        Page<User> page = userRepository.findAll(filter(keyword, status, role), clamped);
        Map<UUID, User> adminById = indexAdmins(userRepository.findAllByRole(UserRole.ADMIN));
        User actor = resolveActorOrNull(actorId, adminById);
        return page.map(target -> AdminUserResponse.from(target, canManageTarget(actor, actorId, target, adminById)));
    }

    @Override
    @Transactional(readOnly = true)
    public AdminUserResponse getUser(UUID actorId, UUID userId) {
        User target = findUser(userId);
        if (target.getRole() != UserRole.ADMIN) {
            return AdminUserResponse.from(target, !Objects.equals(actorId, targetId(target, userId)));
        }
        Map<UUID, User> adminById = indexAdmins(userRepository.findAllByRole(UserRole.ADMIN));
        User actor = resolveActorOrNull(actorId, adminById);
        return AdminUserResponse.from(target, canManageTarget(actor, actorId, target, adminById));
    }

    @Override
    @Transactional
    public AdminUserResponse suspendUser(UUID adminId, UUID userId) {
        requireNotSelf(adminId, userId, "CANNOT_SUSPEND_SELF", "admins cannot suspend their own account");
        List<User> admins = lockAdminAccounts();
        User target = findUser(userId);
        boolean canManage = true;
        if (target.getRole() == UserRole.ADMIN) {
            Map<UUID, User> adminById = indexAdmins(admins);
            User actor = resolveActorOrNull(adminId, adminById);
            if (!canManageTarget(actor, adminId, target, adminById)) {
                log.info("Admin hierarchy check action=suspend actorId={} targetId={} outcome=DENIED_HIERARCHY",
                        adminId, userId);
                throw new ApiException(ErrorCode.ADMIN_HIERARCHY_FORBIDDEN);
            }
            requireAnotherActiveAdmin(admins, target, "CANNOT_SUSPEND_LAST_ACTIVE_ADMIN",
                    "the last active admin account cannot be suspended");
            canManage = true;
        }
        target.suspend();
        refreshSessionService.revokeAll(userId);
        if (target.getRole() == UserRole.ADMIN) {
            log.info("Admin hierarchy check action=suspend actorId={} targetId={} outcome=ALLOWED", adminId, userId);
        }
        return AdminUserResponse.from(target, canManage);
    }

    @Override
    @Transactional
    public AdminUserResponse reactivateUser(UUID adminId, UUID userId) {
        List<User> admins = lockAdminAccounts();
        User target = findUser(userId);
        boolean canManage = !Objects.equals(adminId, targetId(target, userId));
        if (target.getRole() == UserRole.ADMIN) {
            Map<UUID, User> adminById = indexAdmins(admins);
            User actor = resolveActorOrNull(adminId, adminById);
            if (!canManageTarget(actor, adminId, target, adminById)) {
                log.info("Admin hierarchy check action=reactivate actorId={} targetId={} outcome=DENIED_HIERARCHY",
                        adminId, userId);
                throw new ApiException(ErrorCode.ADMIN_HIERARCHY_FORBIDDEN);
            }
            canManage = true;
        }
        target.reactivate();
        if (target.getRole() == UserRole.ADMIN) {
            log.info("Admin hierarchy check action=reactivate actorId={} targetId={} outcome=ALLOWED", adminId, userId);
        }
        return AdminUserResponse.from(target, canManage);
    }

    @Override
    @Transactional
    public AdminUserResponse promoteToAdmin(UUID adminId, UUID userId) {
        List<User> admins = lockAdminAccounts();
        User target = findUser(userId);
        if (target.getRole() != UserRole.ADMIN) {
            target.promoteToAdmin(adminId);
        }
        Map<UUID, User> adminById = indexAdmins(admins);
        if (target.getId() != null) {
            adminById.put(target.getId(), target);
        }
        User actor = resolveActorOrNull(adminId, adminById);
        return AdminUserResponse.from(target, canManageTarget(actor, adminId, target, adminById));
    }

    @Override
    @Transactional
    public AdminUserResponse demoteToUser(UUID adminId, UUID userId) {
        requireNotSelf(adminId, userId, "CANNOT_DEMOTE_SELF", "admins cannot demote their own account");
        List<User> admins = lockAdminAccounts();
        User target = findUser(userId);
        if (target.getRole() == UserRole.ADMIN) {
            Map<UUID, User> adminById = indexAdmins(admins);
            User actor = resolveActorOrNull(adminId, adminById);
            if (!canManageTarget(actor, adminId, target, adminById)) {
                log.info("Admin hierarchy check action=demote actorId={} targetId={} outcome=DENIED_HIERARCHY",
                        adminId, userId);
                throw new ApiException(ErrorCode.ADMIN_HIERARCHY_FORBIDDEN);
            }
            requireAnotherActiveAdmin(admins, target, "CANNOT_DEMOTE_LAST_ACTIVE_ADMIN",
                    "the last active admin account cannot be demoted");
            reparentDirectChildren(admins, targetId(target, userId), target.getPromotedBy());
            target.demoteToUser();
            log.info("Admin hierarchy check action=demote actorId={} targetId={} outcome=ALLOWED", adminId, userId);
        } else {
            target.demoteToUser();
        }
        return AdminUserResponse.from(target, true);
    }

    private User findUser(UUID userId) {
        return userRepository.findById(userId).orElseThrow(() -> new ApiException(ErrorCode.USER_NOT_FOUND));
    }

    private List<User> lockAdminAccounts() {
        return userRepository.lockAllByRole(UserRole.ADMIN);
    }

    private User resolveActorOrNull(UUID actorId, Map<UUID, User> adminById) {
        if (actorId == null) {
            return null;
        }
        User found = adminById.get(actorId);
        if (found != null) {
            return found;
        }
        return userRepository.findById(actorId).orElse(null);
    }

    private static Map<UUID, User> indexAdmins(List<User> admins) {
        Map<UUID, User> byId = new HashMap<>();
        for (User admin : admins) {
            if (admin.getId() != null) {
                byId.put(admin.getId(), admin);
            }
        }
        return byId;
    }

    private static UUID targetId(User target, UUID fallbackId) {
        return target.getId() != null ? target.getId() : fallbackId;
    }

    private static boolean canManageTarget(User actor, UUID actorId, User target, Map<UUID, User> adminById) {
        if (actorId != null && Objects.equals(actorId, target.getId())) {
            return false;
        }
        if (target.getRole() != UserRole.ADMIN) {
            return true;
        }
        if (target.isRootAdmin()) {
            return false;
        }
        if (actor != null && actor.isRootAdmin()) {
            return true;
        }
        return isAncestor(actorId, target, adminById);
    }

    private static boolean isAncestor(UUID actorId, User target, Map<UUID, User> adminById) {
        if (actorId == null) {
            return false;
        }
        Set<UUID> visited = new HashSet<>();
        UUID cursor = target.getPromotedBy();
        while (cursor != null && visited.add(cursor)) {
            if (cursor.equals(actorId)) {
                return true;
            }
            User parent = adminById.get(cursor);
            if (parent == null) {
                return false;
            }
            cursor = parent.getPromotedBy();
        }
        return false;
    }

    private static void reparentDirectChildren(List<User> admins, UUID demotedId, UUID newParentId) {
        if (demotedId == null) {
            return;
        }
        for (User admin : admins) {
            if (!Objects.equals(admin.getId(), demotedId) && Objects.equals(admin.getPromotedBy(), demotedId)) {
                admin.assignPromotedBy(newParentId);
            }
        }
    }

    private static void requireAnotherActiveAdmin(
            List<User> admins, User target, String code, String message) {
        boolean targetIsActiveAdmin = target.getRole() == UserRole.ADMIN && target.isActive();
        long activeAdminCount = admins.stream().filter(User::isActive).count();
        if (targetIsActiveAdmin && activeAdminCount <= 1) {
            throw new InvalidDomainStateException(code, message);
        }
    }

    private static void requireNotSelf(UUID adminId, UUID userId, String code, String message) {
        if (adminId.equals(userId)) {
            throw new InvalidDomainStateException(code, message);
        }
    }

    private static Specification<User> filter(String keyword, UserStatus status, UserRole role) {
        return (root, query, cb) -> {
            List<jakarta.persistence.criteria.Predicate> predicates = new ArrayList<>();
            if (status != null) {
                predicates.add(cb.equal(root.get("status"), status));
            }
            if (role != null) {
                predicates.add(cb.equal(root.get("role"), role));
            }
            if (keyword != null && !keyword.isBlank()) {
                String pattern = "%" + keyword.trim().toLowerCase(Locale.ROOT) + "%";
                predicates.add(cb.or(
                        cb.like(cb.lower(root.get("email")), pattern),
                        cb.like(cb.lower(root.get("fullName")), pattern)));
            }
            return cb.and(predicates.toArray(new jakarta.persistence.criteria.Predicate[0]));
        };
    }
}
