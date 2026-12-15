package com.soa.gr6.lms.service.imple;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.test.util.ReflectionTestUtils;

import com.soa.gr6.lms.domain.User;
import com.soa.gr6.lms.domain.enums.UserRole;
import com.soa.gr6.lms.domain.enums.UserStatus;
import com.soa.gr6.lms.dto.AdminUserResponse;
import com.soa.gr6.lms.exception.ApiException;
import com.soa.gr6.lms.exception.ErrorCode;
import com.soa.gr6.lms.exception.InvalidDomainStateException;
import com.soa.gr6.lms.repository.UserRepository;
import com.soa.gr6.lms.service.identity.RefreshSessionService;

/** Account-protection & parent-child admin hierarchy rules. */
class AdminUserProtectionRulesTest {
    private final UserRepository users = mock(UserRepository.class);
    private final RefreshSessionService sessions = mock(RefreshSessionService.class);
    private final AdminUserServiceImpl service = new AdminUserServiceImpl(users, sessions);

    private static User account(UserRole role, UserStatus status) {
        return account(UUID.randomUUID(), role, status, false, null);
    }

    private static User rootAdmin(UserStatus status) {
        return account(UUID.randomUUID(), UserRole.ADMIN, status, true, null);
    }

    private static User childAdmin(UUID promotedBy, UserStatus status) {
        return account(UUID.randomUUID(), UserRole.ADMIN, status, false, promotedBy);
    }

    private static User account(UUID id, UserRole role, UserStatus status, boolean root, UUID promotedBy) {
        User user = new User("sub-" + id, id + "@example.com", "User " + id.toString().substring(0, 6));
        ReflectionTestUtils.setField(user, "id", id);
        if (role == UserRole.ADMIN) {
            user.promoteToAdmin(promotedBy);
        }
        if (root) {
            user.markBootstrapAdminGranted();
        }
        if (status == UserStatus.SUSPENDED) {
            user.suspend();
        }
        return user;
    }

    /** Stubs lookup and admin lock/read lists for every account passed in. */
    private void registerAll(User... accounts) {
        List<User> admins = new ArrayList<>();
        for (User u : accounts) {
            when(users.findById(u.getId())).thenReturn(Optional.of(u));
            if (u.getRole() == UserRole.ADMIN) {
                admins.add(u);
            }
        }
        when(users.lockAllByRole(UserRole.ADMIN)).thenReturn(admins);
        when(users.findAllByRole(UserRole.ADMIN)).thenReturn(admins);
    }

    @Test
    void adminCannotSuspendThemselves() {
        UUID id = UUID.randomUUID();

        assertThatThrownBy(() -> service.suspendUser(id, id)).isInstanceOf(InvalidDomainStateException.class);
        verify(sessions, never()).revokeAll(any(UUID.class));
    }

    @Test
    void adminCannotDemoteThemselves() {
        UUID id = UUID.randomUUID();

        assertThatThrownBy(() -> service.demoteToUser(id, id)).isInstanceOf(InvalidDomainStateException.class);
    }

    @Test
    void lastActiveAdminCannotBeSuspended() {
        // Parent is suspended so target is the last active admin, while actor still passes hierarchy.
        User suspendedParent = rootAdmin(UserStatus.SUSPENDED);
        User onlyActiveAdmin = childAdmin(suspendedParent.getId(), UserStatus.ACTIVE);
        registerAll(suspendedParent, onlyActiveAdmin);

        assertThatThrownBy(() -> service.suspendUser(suspendedParent.getId(), onlyActiveAdmin.getId()))
                .isInstanceOf(InvalidDomainStateException.class);
        assertThat(onlyActiveAdmin.isActive()).isTrue();
        verify(sessions, never()).revokeAll(any(UUID.class));
    }

    @Test
    void lastActiveAdminCannotBeDemoted() {
        User suspendedParent = rootAdmin(UserStatus.SUSPENDED);
        User onlyActiveAdmin = childAdmin(suspendedParent.getId(), UserStatus.ACTIVE);
        registerAll(suspendedParent, onlyActiveAdmin);

        assertThatThrownBy(() -> service.demoteToUser(suspendedParent.getId(), onlyActiveAdmin.getId()))
                .isInstanceOf(InvalidDomainStateException.class);
        assertThat(onlyActiveAdmin.getRole()).isEqualTo(UserRole.ADMIN);
    }

    @Test
    void suspendedAdminsDoNotCountAsActiveAdmins() {
        User suspendedParent = rootAdmin(UserStatus.SUSPENDED);
        User target = childAdmin(suspendedParent.getId(), UserStatus.ACTIVE);
        User suspendedPeer = account(UserRole.ADMIN, UserStatus.SUSPENDED);
        registerAll(suspendedParent, target, suspendedPeer);

        assertThatThrownBy(() -> service.suspendUser(suspendedParent.getId(), target.getId()))
                .isInstanceOf(InvalidDomainStateException.class);
        assertThat(target.isActive()).isTrue();
    }

    @Test
    void adminCanBeSuspendedWhenAnotherActiveAdminExists() {
        User root = rootAdmin(UserStatus.ACTIVE);
        User target = childAdmin(root.getId(), UserStatus.ACTIVE);
        registerAll(root, target);

        service.suspendUser(root.getId(), target.getId());

        assertThat(target.getStatus()).isEqualTo(UserStatus.SUSPENDED);
        verify(sessions).revokeAll(target.getId());
    }

    @Test
    void adminCanBeDemotedWhenAnotherActiveAdminExists() {
        User root = rootAdmin(UserStatus.ACTIVE);
        User target = childAdmin(root.getId(), UserStatus.ACTIVE);
        registerAll(root, target);

        service.demoteToUser(root.getId(), target.getId());

        assertThat(target.getRole()).isEqualTo(UserRole.USER);
        assertThat(target.getPromotedBy()).isNull();
    }

    @Test
    void regularUserCanAlwaysBeSuspendedAndLosesSessions() {
        User onlyAdmin = rootAdmin(UserStatus.ACTIVE);
        User regular = account(UserRole.USER, UserStatus.ACTIVE);
        when(users.findById(regular.getId())).thenReturn(Optional.of(regular));
        when(users.lockAllByRole(UserRole.ADMIN)).thenReturn(List.of(onlyAdmin));

        service.suspendUser(onlyAdmin.getId(), regular.getId());

        assertThat(regular.getStatus()).isEqualTo(UserStatus.SUSPENDED);
        verify(sessions).revokeAll(regular.getId());
    }

    @Test
    void suspendedRegularUserCanBeReactivated() {
        User suspended = account(UserRole.USER, UserStatus.SUSPENDED);
        registerAll(suspended);

        service.reactivateUser(UUID.randomUUID(), suspended.getId());

        assertThat(suspended.isActive()).isTrue();
    }

    @Test
    void userPromotedByRootRecordsPromotedByAndIsNotRoot() {
        User root = rootAdmin(UserStatus.ACTIVE);
        User regular = account(UserRole.USER, UserStatus.ACTIVE);
        registerAll(root, regular);

        AdminUserResponse response = service.promoteToAdmin(root.getId(), regular.getId());

        assertThat(regular.getRole()).isEqualTo(UserRole.ADMIN);
        assertThat(regular.getPromotedBy()).isEqualTo(root.getId());
        assertThat(regular.isRootAdmin()).isFalse();
        assertThat(response.promotedBy()).isEqualTo(root.getId());
        assertThat(response.rootAdmin()).isFalse();
        assertThat(response.canManage()).isTrue();
    }

    @Test
    void promotingExistingAdminLeavesPromotedByUnchanged() {
        User root = rootAdmin(UserStatus.ACTIVE);
        User adminA = childAdmin(root.getId(), UserStatus.ACTIVE);
        User adminB = childAdmin(adminA.getId(), UserStatus.ACTIVE);
        User peer = childAdmin(root.getId(), UserStatus.ACTIVE);
        registerAll(root, adminA, adminB, peer);

        AdminUserResponse response = service.promoteToAdmin(peer.getId(), adminB.getId());

        assertThat(adminB.getPromotedBy()).isEqualTo(adminA.getId());
        assertThat(response.promotedBy()).isEqualTo(adminA.getId());
        assertThat(response.canManage()).isFalse();
    }

    @Test
    void parentAndGrandparentAndRootCanManageDescendants() {
        User root = rootAdmin(UserStatus.ACTIVE);
        User adminA = childAdmin(root.getId(), UserStatus.ACTIVE);
        User adminB = childAdmin(adminA.getId(), UserStatus.ACTIVE);
        User adminC = childAdmin(adminB.getId(), UserStatus.ACTIVE);
        registerAll(root, adminA, adminB, adminC);

        // Parent B suspends and reactivates C
        service.suspendUser(adminB.getId(), adminC.getId());
        assertThat(adminC.isActive()).isFalse();
        service.reactivateUser(adminB.getId(), adminC.getId());
        assertThat(adminC.isActive()).isTrue();

        // Grandparent A demotes C
        service.demoteToUser(adminA.getId(), adminC.getId());
        assertThat(adminC.getRole()).isEqualTo(UserRole.USER);
        assertThat(adminC.getPromotedBy()).isNull();

        // Root manages B
        service.suspendUser(root.getId(), adminB.getId());
        assertThat(adminB.isActive()).isFalse();
        service.reactivateUser(root.getId(), adminB.getId());
        assertThat(adminB.isActive()).isTrue();
        service.demoteToUser(root.getId(), adminB.getId());
        assertThat(adminB.getRole()).isEqualTo(UserRole.USER);
    }

    @Test
    void childCannotManageParentOrRootAndPeersCannotManageEachOther() {
        User root = rootAdmin(UserStatus.ACTIVE);
        User adminA = childAdmin(root.getId(), UserStatus.ACTIVE);
        User adminB = childAdmin(adminA.getId(), UserStatus.ACTIVE);
        User adminD = childAdmin(root.getId(), UserStatus.SUSPENDED);
        registerAll(root, adminA, adminB, adminD);

        assertHierarchyForbidden(() -> service.demoteToUser(adminB.getId(), adminA.getId()));
        assertHierarchyForbidden(() -> service.suspendUser(adminB.getId(), adminA.getId()));
        assertHierarchyForbidden(() -> service.demoteToUser(adminA.getId(), root.getId()));
        assertHierarchyForbidden(() -> service.suspendUser(adminA.getId(), root.getId()));
        assertHierarchyForbidden(() -> service.demoteToUser(adminA.getId(), adminD.getId()));
        assertHierarchyForbidden(() -> service.reactivateUser(adminA.getId(), adminD.getId()));
    }

    @Test
    void rootCannotManageAnotherRoot() {
        User root1 = rootAdmin(UserStatus.ACTIVE);
        User root2 = rootAdmin(UserStatus.ACTIVE);
        User suspendedRoot = rootAdmin(UserStatus.SUSPENDED);
        registerAll(root1, root2, suspendedRoot);

        assertHierarchyForbidden(() -> service.demoteToUser(root1.getId(), root2.getId()));
        assertHierarchyForbidden(() -> service.suspendUser(root1.getId(), root2.getId()));
        assertHierarchyForbidden(() -> service.reactivateUser(root1.getId(), suspendedRoot.getId()));
    }

    @Test
    void demotingIntermediateAdminReparentsDirectChildrenAndBlocksReverseManagement() {
        User root = rootAdmin(UserStatus.ACTIVE);
        User adminA = childAdmin(root.getId(), UserStatus.ACTIVE);
        User adminB = childAdmin(adminA.getId(), UserStatus.ACTIVE);
        registerAll(root, adminA, adminB);

        service.demoteToUser(root.getId(), adminA.getId());

        assertThat(adminA.getRole()).isEqualTo(UserRole.USER);
        assertThat(adminA.getPromotedBy()).isNull();
        assertThat(adminB.getPromotedBy()).isEqualTo(root.getId());

        assertHierarchyForbidden(() -> service.demoteToUser(adminB.getId(), root.getId()));
    }

    @Test
    void suspendingIntermediateAdminPreservesChainAndChildRights() {
        User root = rootAdmin(UserStatus.ACTIVE);
        User adminA = childAdmin(root.getId(), UserStatus.ACTIVE);
        User adminB = childAdmin(adminA.getId(), UserStatus.ACTIVE);
        User adminC = childAdmin(adminB.getId(), UserStatus.ACTIVE);
        registerAll(root, adminA, adminB, adminC);

        // Suspending intermediate B does not alter B.promotedBy or C.promotedBy
        service.suspendUser(root.getId(), adminB.getId());
        assertThat(adminB.getStatus()).isEqualTo(UserStatus.SUSPENDED);
        assertThat(adminB.getPromotedBy()).isEqualTo(adminA.getId());
        assertThat(adminC.getPromotedBy()).isEqualTo(adminB.getId());

        // Ancestor A still manages C through suspended B
        assertThat(service.getUser(adminA.getId(), adminC.getId()).canManage()).isTrue();
        service.demoteToUser(adminA.getId(), adminC.getId());
        assertThat(adminC.getRole()).isEqualTo(UserRole.USER);
    }

    @Test
    void cycleInPromotedByTerminatesWithoutHanging() {
        User actor = childAdmin(null, UserStatus.ACTIVE);
        UUID xId = UUID.randomUUID();
        UUID yId = UUID.randomUUID();
        User x = account(xId, UserRole.ADMIN, UserStatus.ACTIVE, false, yId);
        User y = account(yId, UserRole.ADMIN, UserStatus.ACTIVE, false, xId);
        registerAll(actor, x, y);

        assertHierarchyForbidden(() -> service.demoteToUser(actor.getId(), xId));
        assertThat(service.getUser(actor.getId(), xId).canManage()).isFalse();
    }

    @Test
    @SuppressWarnings("unchecked")
    void canManageReflectsHierarchyAcrossSearchAndDetail() {
        User root1 = rootAdmin(UserStatus.ACTIVE);
        User root2 = rootAdmin(UserStatus.ACTIVE);
        User adminA = childAdmin(root1.getId(), UserStatus.ACTIVE);
        User adminB = childAdmin(adminA.getId(), UserStatus.SUSPENDED);
        User adminC = childAdmin(adminB.getId(), UserStatus.ACTIVE);
        User peerD = childAdmin(root1.getId(), UserStatus.ACTIVE);
        User regular = account(UserRole.USER, UserStatus.ACTIVE);
        registerAll(root1, root2, adminA, adminB, adminC, peerD, regular);

        List<User> all = List.of(root1, root2, adminA, adminB, adminC, peerD, regular);
        when(users.findAll(any(Specification.class), any(Pageable.class)))
                .thenReturn(new PageImpl<>(all, PageRequest.of(0, 20), all.size()));

        // Root1 view: cannot manage self or root2; can manage non-root admins and regular users.
        var rootView = service.searchUsers(null, null, null, PageRequest.of(0, 20), root1.getId())
                .getContent();
        assertThat(findDto(rootView, root1.getId()).canManage()).isFalse();
        assertThat(findDto(rootView, root2.getId()).canManage()).isFalse();
        assertThat(findDto(rootView, root2.getId()).rootAdmin()).isTrue();
        assertThat(findDto(rootView, adminA.getId()).canManage()).isTrue();
        assertThat(findDto(rootView, regular.getId()).canManage()).isTrue();

        // AdminA view: can manage C (through suspended B) and regular, cannot manage root1, self, or peerD.
        assertThat(service.getUser(adminA.getId(), root1.getId()).canManage()).isFalse();
        assertThat(service.getUser(adminA.getId(), adminA.getId()).canManage()).isFalse();
        assertThat(service.getUser(adminA.getId(), peerD.getId()).canManage()).isFalse();
        assertThat(service.getUser(adminA.getId(), adminB.getId()).canManage()).isTrue();
        assertThat(service.getUser(adminA.getId(), adminC.getId()).canManage()).isTrue();
        assertThat(service.getUser(adminA.getId(), regular.getId()).canManage()).isTrue();
    }

    private static AdminUserResponse findDto(List<AdminUserResponse> list, UUID id) {
        return list.stream().filter(item -> item.id().equals(id)).findFirst().orElseThrow();
    }

    private static void assertHierarchyForbidden(org.assertj.core.api.ThrowableAssert.ThrowingCallable call) {
        assertThatThrownBy(call).isInstanceOfSatisfying(ApiException.class,
                ex -> assertThat(ex.getErrorCode()).isEqualTo(ErrorCode.ADMIN_HIERARCHY_FORBIDDEN));
    }
}
