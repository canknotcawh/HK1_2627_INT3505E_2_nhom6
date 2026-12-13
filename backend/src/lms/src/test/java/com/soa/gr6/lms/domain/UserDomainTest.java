package com.soa.gr6.lms.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

import com.soa.gr6.lms.domain.enums.UserRole;
import com.soa.gr6.lms.domain.enums.UserStatus;
import com.soa.gr6.lms.exception.InvalidDomainStateException;

class UserDomainTest {

    @Test
    void newUserIsActiveUser() {
        User user = new User("sub", "a@b.com", "A B");
        assertThat(user.isActive()).isTrue();
        assertThat(user.getRole()).isEqualTo(UserRole.USER);
        assertThat(user.getCreatedAt()).isNotNull();
    }

    @Test
    void lifecycleTransitions() {
        User user = new User("sub", "a@b.com", "A B");
        user.suspend();
        assertThat(user.getStatus()).isEqualTo(UserStatus.SUSPENDED);
        assertThat(user.isActive()).isFalse();
        assertThat(user.getStatus().canBorrow()).isFalse();
        user.reactivate();
        assertThat(user.isActive()).isTrue();
        user.promoteToAdmin();
        assertThat(user.getRole()).isEqualTo(UserRole.ADMIN);
        user.demoteToUser();
        assertThat(user.getRole()).isEqualTo(UserRole.USER);
    }

    @Test
    void demotedRootLosesRootFlagAndDoesNotRegainItWhenRePromoted() {
        User user = new User("sub", "root@b.com", "Root User");
        UUID promoterId = UUID.randomUUID();
        user.promoteToAdmin();
        user.markBootstrapAdminGranted();
        assertThat(user.isRootAdmin()).isTrue();

        user.demoteToUser();
        assertThat(user.getRole()).isEqualTo(UserRole.USER);
        assertThat(user.isRootAdmin()).isFalse();
        assertThat(user.getPromotedBy()).isNull();

        user.promoteToAdmin(promoterId);
        assertThat(user.getRole()).isEqualTo(UserRole.ADMIN);
        assertThat(user.isRootAdmin()).isFalse();
        assertThat(user.getPromotedBy()).isEqualTo(promoterId);
    }

    @Test
    void profileAndEmailUpdates() {
        User user = new User("sub", "a@b.com", "A B");
        user.updateProfile("New Name");
        user.changeEmail("n@b.com");
        assertThat(user.getFullName()).isEqualTo("New Name");
        assertThat(user.getEmail()).isEqualTo("n@b.com");
        assertThatThrownBy(() -> user.updateProfile(" ")).isInstanceOf(InvalidDomainStateException.class);
        assertThatThrownBy(() -> user.changeEmail(null)).isInstanceOf(InvalidDomainStateException.class);
        assertThatThrownBy(() -> new User(null, "a@b.com", "n")).isInstanceOf(InvalidDomainStateException.class);
    }

    @Test
    void managedProfileNameIsNotOverwrittenByGoogleSync() {
        User user = new User("sub", "a@b.com", "Google Name");
        user.updateProfile("Chosen Name");
        user.syncGoogleProfile("Later Google Name");
        assertThat(user.getFullName()).isEqualTo("Chosen Name");
        assertThat(user.isProfileNameManaged()).isTrue();
    }

    @Test
    void passwordSignupHasNoGoogleIdentity() {
        User user = User.withPassword("a@b.com", "A B", "hashed");
        assertThat(user.hasPassword()).isTrue();
        assertThat(user.getGoogleSubject()).isNull();
        assertThat(user.isActive()).isTrue();
    }

    @Test
    void googleSignupHasNoPassword() {
        User user = new User("sub", "a@b.com", "A B");
        assertThat(user.hasPassword()).isFalse();
    }

    private static User legacyKeycloakAccount() {
        User user = new User("sub", "old@b.com", "Old Account");
        // A migrated account keeps only the old Keycloak id: no Google subject, no password.
        ReflectionTestUtils.setField(user, "keycloakSubject", "kc-legacy-1");
        ReflectionTestUtils.setField(user, "googleSubject", null);
        ReflectionTestUtils.setField(user, "passwordHash", null);
        return user;
    }

    @Test
    void unlinkedLegacyAccountCanBeLinkedToGoogle() {
        User user = legacyKeycloakAccount();
        assertThat(user.isUnlinkedLegacyKeycloakAccount()).isTrue();

        user.linkGoogleIdentity("google-sub-1");

        assertThat(user.getGoogleSubject()).isEqualTo("google-sub-1");
        assertThat(user.isUnlinkedLegacyKeycloakAccount()).isFalse();
    }

    @Test
    void accountThatIsNotAnUnlinkedLegacyAccountCannotBeLinked() {
        User withGoogle = new User("google-sub-1", "a@b.com", "A B");
        assertThat(withGoogle.isUnlinkedLegacyKeycloakAccount()).isFalse();
        assertThatThrownBy(() -> withGoogle.linkGoogleIdentity("google-sub-2"))
                .isInstanceOf(InvalidDomainStateException.class);

        User withPassword = User.withPassword("a@b.com", "A B", "hashed");
        assertThatThrownBy(() -> withPassword.linkGoogleIdentity("google-sub-2"))
                .isInstanceOf(InvalidDomainStateException.class);
    }

    @Test
    void aLegacyAccountCanOnlyBeLinkedOnce() {
        User user = legacyKeycloakAccount();
        user.linkGoogleIdentity("google-sub-1");

        assertThatThrownBy(() -> user.linkGoogleIdentity("google-sub-2"))
                .isInstanceOf(InvalidDomainStateException.class);
        assertThat(user.getGoogleSubject()).isEqualTo("google-sub-1");
    }

    @Test
    void linkingRejectsABlankGoogleSubject() {
        User user = legacyKeycloakAccount();

        assertThatThrownBy(() -> user.linkGoogleIdentity("   "))
                .isInstanceOf(InvalidDomainStateException.class);
        assertThat(user.isUnlinkedLegacyKeycloakAccount()).isTrue();
    }

    @Test
    void passwordResetIsAllowedUntilOneMinuteHasPassed() {
        User user = new User("sub", "a@b.com", "A B");
        Instant requestedAt = Instant.parse("2026-11-24T08:00:00Z");

        assertThat(user.canRequestPasswordReset(requestedAt)).isTrue();

        user.markPasswordResetRequested(requestedAt);
        assertThat(user.getPasswordResetRequestedAt()).isEqualTo(requestedAt);
        assertThat(user.canRequestPasswordReset(requestedAt)).isFalse();
        assertThat(user.canRequestPasswordReset(requestedAt.plus(59, ChronoUnit.SECONDS))).isFalse();
        // Exactly 60 seconds is still inside the cooldown.
        assertThat(user.canRequestPasswordReset(requestedAt.plus(60, ChronoUnit.SECONDS))).isFalse();
        assertThat(user.canRequestPasswordReset(requestedAt.plus(61, ChronoUnit.SECONDS))).isTrue();
    }

    @Test
    void passwordSignupRejectsBlankFields() {
        assertThatThrownBy(() -> User.withPassword(null, "A", "hash")).isInstanceOf(InvalidDomainStateException.class);
        assertThatThrownBy(() -> User.withPassword("a@b.com", " ", "hash")).isInstanceOf(InvalidDomainStateException.class);
        assertThatThrownBy(() -> User.withPassword("a@b.com", "A", null)).isInstanceOf(InvalidDomainStateException.class);
    }
}
