package com.soa.gr6.lms.domain;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.UUID;

import org.junit.jupiter.api.Test;

class AuthChallengeDomainTest {

    private static final Instant NOW = Instant.parse("2026-11-24T08:00:00Z");

    private static User user() {
        return new User("sub", "reader@lms.local", "Reader One");
    }

    @Test
    void passwordResetTokenIsSingleUseAndExpires() {
        PasswordResetToken token =
                new PasswordResetToken(UUID.randomUUID(), user(), "e".repeat(64), NOW.plus(15, ChronoUnit.MINUTES));

        assertThat(token.isUsableAt(NOW)).isTrue();
        token.consume(NOW);

        assertThat(token.getConsumedAt()).isEqualTo(NOW);
        assertThat(token.isUsableAt(NOW.plus(1, ChronoUnit.MINUTES))).isFalse();

        PasswordResetToken expired =
                new PasswordResetToken(UUID.randomUUID(), user(), "e".repeat(64), NOW.plus(15, ChronoUnit.MINUTES));
        assertThat(expired.isUsableAt(NOW.plus(15, ChronoUnit.MINUTES))).isFalse();
    }

    @Test
    void emailChallengeStartsUsableAndConsumeClosesIt() {
        EmailVerificationChallenge challenge = new EmailVerificationChallenge(
                UUID.randomUUID(), user(), "f".repeat(64), "g".repeat(64), NOW.plus(10, ChronoUnit.MINUTES), NOW);

        assertThat(challenge.isUsableAt(NOW)).isTrue();
        assertThat(challenge.getFailedAttempts()).isZero();
        assertThat(challenge.getCreatedAt()).isEqualTo(NOW);
        assertThat(challenge.getLastSentAt()).isEqualTo(NOW);

        challenge.consume(NOW.plus(2, ChronoUnit.MINUTES));

        assertThat(challenge.getConsumedAt()).isEqualTo(NOW.plus(2, ChronoUnit.MINUTES));
        assertThat(challenge.getUpdatedAt()).isEqualTo(NOW.plus(2, ChronoUnit.MINUTES));
        assertThat(challenge.isUsableAt(NOW.plus(2, ChronoUnit.MINUTES))).isFalse();
    }

    @Test
    void failedAttemptsAreCountedAndTouchTheUpdateTime() {
        EmailVerificationChallenge challenge = new EmailVerificationChallenge(
                UUID.randomUUID(), user(), "f".repeat(64), "g".repeat(64), NOW.plus(10, ChronoUnit.MINUTES), NOW);

        challenge.recordFailedAttempt(NOW.plus(1, ChronoUnit.MINUTES));
        challenge.recordFailedAttempt(NOW.plus(2, ChronoUnit.MINUTES));

        assertThat(challenge.getFailedAttempts()).isEqualTo(2);
        assertThat(challenge.getUpdatedAt()).isEqualTo(NOW.plus(2, ChronoUnit.MINUTES));
        // A wrong OTP does not burn the challenge while it is still valid.
        assertThat(challenge.isUsableAt(NOW.plus(2, ChronoUnit.MINUTES))).isTrue();
    }

    @Test
    void replaceChallengeResetsAttemptsAndReopensTheChallenge() {
        EmailVerificationChallenge challenge = new EmailVerificationChallenge(
                UUID.randomUUID(), user(), "f".repeat(64), "g".repeat(64), NOW.plus(10, ChronoUnit.MINUTES), NOW);
        challenge.recordFailedAttempt(NOW);
        challenge.consume(NOW);

        Instant resentAt = NOW.plus(3, ChronoUnit.MINUTES);
        Instant newExpiry = resentAt.plus(10, ChronoUnit.MINUTES);
        challenge.replaceChallenge("h".repeat(64), "i".repeat(64), newExpiry, resentAt);

        assertThat(challenge.getOtpHash()).isEqualTo("h".repeat(64));
        assertThat(challenge.getTokenHash()).isEqualTo("i".repeat(64));
        assertThat(challenge.getExpiresAt()).isEqualTo(newExpiry);
        assertThat(challenge.getLastSentAt()).isEqualTo(resentAt);
        assertThat(challenge.getFailedAttempts()).isZero();
        assertThat(challenge.getConsumedAt()).isNull();
        assertThat(challenge.isUsableAt(resentAt)).isTrue();
    }
}
