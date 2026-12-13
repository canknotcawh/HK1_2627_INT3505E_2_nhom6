package com.soa.gr6.lms.domain;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.UUID;

import org.junit.jupiter.api.Test;

class RefreshSessionDomainTest {

    private static final Instant NOW = Instant.parse("2026-11-24T08:00:00Z");

    private static RefreshSession session(Instant expiresAt) {
        User user = new User("sub", "reader@lms.local", "Reader One");
        return new RefreshSession(UUID.randomUUID(), user, UUID.randomUUID(), "d".repeat(64), expiresAt);
    }

    @Test
    void usableBeforeExpiryAndNotAtTheExactExpiryInstant() {
        RefreshSession session = session(NOW.plus(7, ChronoUnit.DAYS));

        assertThat(session.isUsableAt(NOW)).isTrue();
        assertThat(session.isUsableAt(NOW.plus(7, ChronoUnit.DAYS))).isFalse();
        assertThat(session.getCreatedAt()).isNotNull();
    }

    @Test
    void revokeRecordsFirstMomentAndSuccessorOnlyOnce() {
        RefreshSession session = session(NOW.plus(7, ChronoUnit.DAYS));
        UUID successor = UUID.randomUUID();
        Instant firstRevoke = NOW.plus(1, ChronoUnit.MINUTES);

        session.revoke(firstRevoke, successor);
        session.revoke(firstRevoke.plus(5, ChronoUnit.MINUTES), UUID.randomUUID());

        assertThat(session.isUsableAt(firstRevoke)).isFalse();
        assertThat(session.getRevokedAt()).isEqualTo(firstRevoke);
        assertThat(session.getReplacedById()).isEqualTo(successor);
    }
}
