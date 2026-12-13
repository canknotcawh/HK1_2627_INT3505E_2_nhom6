package com.soa.gr6.lms.service.imple;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

import com.soa.gr6.lms.domain.User;
import com.soa.gr6.lms.domain.enums.UserRole;
import com.soa.gr6.lms.domain.enums.UserStatus;
import com.soa.gr6.lms.exception.ApiException;
import com.soa.gr6.lms.exception.ErrorCode;
import com.soa.gr6.lms.exception.InvalidDomainStateException;
import com.soa.gr6.lms.repository.UserRepository;
import com.soa.gr6.lms.service.identity.RefreshSessionService;

class AdminUserServiceImplTest {
    private final UserRepository userRepository = mock(UserRepository.class);
    private final RefreshSessionService refreshSessionService = mock(RefreshSessionService.class);
    private final AdminUserServiceImpl service = new AdminUserServiceImpl(userRepository, refreshSessionService);

    private final UUID adminId = UUID.randomUUID();
    private final UUID userId = UUID.randomUUID();
    private final User user = new User("sub-1", "a@b.com", "A B");

    @Test
    void suspendThenReactivate() {
        ReflectionTestUtils.setField(user, "id", userId);
        when(userRepository.findById(userId)).thenReturn(Optional.of(user));

        assertThat(service.suspendUser(adminId, userId).status()).isEqualTo(UserStatus.SUSPENDED);
        verify(refreshSessionService).revokeAll(userId);
        assertThat(service.reactivateUser(adminId, userId).status()).isEqualTo(UserStatus.ACTIVE);
    }

    @Test
    void promoteThenDemote() {
        User actor = new User("sub-2", "other-admin@b.com", "Other Admin");
        ReflectionTestUtils.setField(actor, "id", adminId);
        ReflectionTestUtils.setField(user, "id", userId);
        actor.promoteToAdmin();
        actor.markBootstrapAdminGranted();
        when(userRepository.findById(userId)).thenReturn(Optional.of(user));
        when(userRepository.lockAllByRole(UserRole.ADMIN)).thenReturn(List.of(user, actor));

        var promoted = service.promoteToAdmin(adminId, userId);
        assertThat(promoted.role()).isEqualTo(UserRole.ADMIN);
        assertThat(promoted.promotedBy()).isEqualTo(adminId);
        assertThat(promoted.canManage()).isTrue();
        assertThat(service.demoteToUser(adminId, userId).role()).isEqualTo(UserRole.USER);
    }

    @Test
    void adminCannotSuspendOrDemoteSelf() {
        assertThatThrownBy(() -> service.suspendUser(adminId, adminId))
                .isInstanceOf(InvalidDomainStateException.class)
                .hasMessageContaining("suspend");
        assertThatThrownBy(() -> service.demoteToUser(adminId, adminId))
                .isInstanceOf(InvalidDomainStateException.class)
                .hasMessageContaining("demote");
    }

    @Test
    void unknownUserIsNotFound() {
        when(userRepository.findById(userId)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.getUser(adminId, userId))
                .isInstanceOfSatisfying(ApiException.class,
                        e -> assertThat(e.getErrorCode()).isEqualTo(ErrorCode.USER_NOT_FOUND));
    }
}
