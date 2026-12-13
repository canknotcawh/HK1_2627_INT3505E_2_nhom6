package com.soa.gr6.lms.domain;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.UUID;

import org.junit.jupiter.api.Test;

import com.soa.gr6.lms.domain.enums.CanaryPurpose;
import com.soa.gr6.lms.domain.enums.CanaryRevokeReason;
import com.soa.gr6.lms.domain.enums.CanaryTokenStatus;

class CanaryTokenDomainTest {

    private static final Instant ISSUED = Instant.parse("2026-11-24T08:00:00Z");

    private static CanaryToken token(Instant expiresAt) {
        Book book = new Book("Clean Code");
        User user = new User("sub", "reader@lms.local", "Reader One");
        return new CanaryToken(
                UUID.randomUUID(), "a".repeat(64), "cnr_abcdefgh", book, null, user, null,
                CanaryPurpose.READ, ISSUED, expiresAt, "10.0.0.1", "b".repeat(64), "c".repeat(64));
    }

    @Test
    void freshTokenIsActiveAndKeepsItsPurpose() {
        CanaryToken token = token(ISSUED.plus(30, ChronoUnit.MINUTES));

        assertThat(token.status(ISSUED)).isEqualTo(CanaryTokenStatus.ACTIVE);
        assertThat(token.isRevoked()).isFalse();
        assertThat(token.getPurpose()).isEqualTo(CanaryPurpose.READ);
    }

    @Test
    void tokenExpiresAtTheExactExpiryInstant() {
        Instant expiresAt = ISSUED.plus(30, ChronoUnit.MINUTES);
        CanaryToken token = token(expiresAt);

        assertThat(token.isExpired(expiresAt.minusSeconds(1))).isFalse();
        assertThat(token.isExpired(expiresAt)).isTrue();
        assertThat(token.status(expiresAt)).isEqualTo(CanaryTokenStatus.EXPIRED);
    }

    @Test
    void revokeKeepsTheFirstMomentAndReasonAndWinsOverExpiry() {
        CanaryToken token = token(ISSUED.plus(30, ChronoUnit.MINUTES));
        Instant first = ISSUED.plus(5, ChronoUnit.MINUTES);
        UUID adminId = UUID.randomUUID();

        token.revoke(CanaryRevokeReason.ADMIN, adminId, first);
        token.revoke(CanaryRevokeReason.LOST, UUID.randomUUID(), first.plus(10, ChronoUnit.MINUTES));

        assertThat(token.getRevokedAt()).isEqualTo(first);
        assertThat(token.getRevokeReason()).isEqualTo(CanaryRevokeReason.ADMIN);
        assertThat(token.getRevokedBy()).isEqualTo(adminId);
        assertThat(token.status(first)).isEqualTo(CanaryTokenStatus.REVOKED);
        assertThat(token.status(ISSUED.plus(60, ChronoUnit.MINUTES))).isEqualTo(CanaryTokenStatus.REVOKED);
    }

    @Test
    void registerAccessCountsEveryReadAndTracksTheLastOne() {
        CanaryToken token = token(ISSUED.plus(30, ChronoUnit.MINUTES));

        token.registerAccess(ISSUED.plus(1, ChronoUnit.MINUTES));
        token.registerAccess(ISSUED.plus(2, ChronoUnit.MINUTES));

        assertThat(token.getAccessCount()).isEqualTo(2);
        assertThat(token.getLastSeenAt()).isEqualTo(ISSUED.plus(2, ChronoUnit.MINUTES));
    }
}
