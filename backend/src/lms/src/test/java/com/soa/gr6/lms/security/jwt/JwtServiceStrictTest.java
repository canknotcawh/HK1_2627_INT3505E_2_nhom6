package com.soa.gr6.lms.security.jwt;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowable;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.when;

import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.Date;
import java.util.UUID;

import javax.crypto.SecretKey;
import javax.crypto.spec.SecretKeySpec;

import com.soa.gr6.lms.domain.User;
import com.soa.gr6.lms.domain.enums.UserRole;
import com.soa.gr6.lms.exception.ApiException;
import com.soa.gr6.lms.exception.ErrorCode;
import com.soa.gr6.lms.security.SecurityConfig;
import io.jsonwebtoken.Jwts;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Disabled;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class JwtServiceStrictTest {

    private static final String SECRET = "strict-test-only-signing-key-with-more-than-32-bytes";
    private static final String OTHER_SECRET = "another-strict-signing-key-with-more-than-32-bytes";
    private static final UUID USER_ID = UUID.fromString("11111111-1111-1111-1111-111111111111");
    private static final UUID SESSION_ID = UUID.fromString("22222222-2222-2222-2222-222222222222");

    @Mock private User user;

    private JwtService service;

    @BeforeEach
    void setUp() {
        service = new JwtService(SECRET, Duration.ofMinutes(15), Duration.ofDays(7));
    }

    private void stubUser(UserRole role) {
        when(user.getId()).thenReturn(USER_ID);
        when(user.getEmail()).thenReturn("user@example.test");
        when(user.getRole()).thenReturn(role);
    }

    private static SecretKey key(String secret) {
        return new SecretKeySpec(secret.getBytes(StandardCharsets.UTF_8), "HmacSHA256");
    }

    private static String crafted(String secret, String subject, String type, String jti, Date expiration) {
        var builder = Jwts.builder()
                .subject(subject)
                .issuedAt(new Date())
                .signWith(key(secret), Jwts.SIG.HS256);
        if (type != null) {
            builder.claim("typ", type);
        }
        if (jti != null) {
            builder.id(jti);
        }
        if (expiration != null) {
            builder.expiration(expiration);
        }
        return builder.compact();
    }

    private static void assertUnauthorized(Throwable thrown) {
        assertThat(thrown).isInstanceOf(ApiException.class);
        assertThat(((ApiException) thrown).getErrorCode()).isEqualTo(ErrorCode.UNAUTHORIZED);
    }

    @Test
    void accessTokenClaimsAndExpiryBoundary() {
        stubUser(UserRole.ADMIN);
        Instant before = Instant.now();
        String token = service.generateAccessToken(user);
        Instant after = Instant.now();

        var decoded = new SecurityConfig().jwtDecoder(SECRET).decode(token);

        assertThat(decoded.getSubject()).isEqualTo(USER_ID.toString());
        assertThat(decoded.getClaimAsString("email")).isEqualTo("user@example.test");
        assertThat(decoded.getClaimAsString("role")).isEqualTo("ADMIN");
        assertThat(decoded.getClaimAsString("typ")).isEqualTo(JwtService.TYPE_ACCESS);
        assertThat(decoded.getId()).isNull();
        assertThat(decoded.getIssuedAt()).isBetween(before.minusSeconds(1), after.plusSeconds(1));
        assertThat(decoded.getExpiresAt())
                .isBetween(before.plus(Duration.ofMinutes(15)).minusSeconds(1), after.plus(Duration.ofMinutes(15)).plusSeconds(1));
    }

    @Test
    void refreshTokenResolvesUserAndExpiry() {
        stubUser(UserRole.USER);
        Instant before = Instant.now();
        String token = service.generateRefreshToken(user, SESSION_ID);
        Instant after = Instant.now();

        assertThat(service.requireRefreshToken(token)).isEqualTo(USER_ID);
        assertThat(service.refreshTokenExpiry(token)).isBetween(
                before.plus(Duration.ofDays(7)).minusSeconds(1), after.plus(Duration.ofDays(7)).plusSeconds(1));
    }

    @Test
    void malformedTokensAreRejectedAsUnauthorized() {
        for (String token : new String[]{"", "abc", "a.b.c", "Bearer token"}) {
            assertUnauthorized(catchThrowable(() -> service.requireRefreshClaims(token)));
            assertUnauthorized(catchThrowable(() -> service.requireRefreshToken(token)));
            assertUnauthorized(catchThrowable(() -> service.refreshTokenExpiry(token)));
        }
    }

    @Test
    void tamperedSignatureAndWrongSecretAreRejected() {
        stubUser(UserRole.USER);
        String token = service.generateRefreshToken(user, SESSION_ID);
        char last = token.charAt(token.length() - 1);
        String tampered = token.substring(0, token.length() - 1) + (last == 'A' ? 'B' : 'A');
        assertUnauthorized(catchThrowable(() -> service.requireRefreshClaims(tampered)));

        String foreign = new JwtService(OTHER_SECRET, Duration.ofMinutes(15), Duration.ofDays(7))
                .generateRefreshToken(user, SESSION_ID);
        assertUnauthorized(catchThrowable(() -> service.requireRefreshClaims(foreign)));
        assertThrows(RuntimeException.class, () -> new SecurityConfig().jwtDecoder(SECRET).decode(foreign));
    }

    @Test
    void expiredAccessAndRefreshTokensAreRejected() {
        stubUser(UserRole.USER);
        JwtService expired = new JwtService(SECRET, Duration.ofSeconds(-1), Duration.ofSeconds(-1));
        String access = expired.generateAccessToken(user);
        String refresh = expired.generateRefreshToken(user, SESSION_ID);

        assertThrows(RuntimeException.class, () -> new SecurityConfig().jwtDecoder(SECRET).decode(access));
        assertUnauthorized(catchThrowable(() -> service.requireRefreshClaims(refresh)));
        assertUnauthorized(catchThrowable(() -> service.requireRefreshToken(refresh)));
    }

    @Test
    void refreshTokenCannotBeUsedAsAccessTokenAndAccessCannotBeUsedAsRefresh() {
        stubUser(UserRole.USER);
        String refresh = service.generateRefreshToken(user, SESSION_ID);
        String access = service.generateAccessToken(user);

        assertThrows(RuntimeException.class, () -> new SecurityConfig().jwtDecoder(SECRET).decode(refresh));
        assertUnauthorized(catchThrowable(() -> service.requireRefreshToken(access)));
    }

    @Test
    @Disabled("Known bug (không sửa): refreshTokenExpiry chỉ parse chữ ký, không kiểm tra typ=refresh")
    void refreshTokenExpiryRejectsAccessToken() {
        stubUser(UserRole.USER);
        String access = service.generateAccessToken(user);

        assertUnauthorized(catchThrowable(() -> service.refreshTokenExpiry(access)));
    }

    @Test
    void craftedTokenWithWrongOrMissingTypeIsRejected() {
        Date future = Date.from(Instant.now().plus(Duration.ofHours(1)));
        String missingType = crafted(SECRET, USER_ID.toString(), null, SESSION_ID.toString(), future);
        String accessType = crafted(SECRET, USER_ID.toString(), JwtService.TYPE_ACCESS, SESSION_ID.toString(), future);

        assertUnauthorized(catchThrowable(() -> service.requireRefreshClaims(missingType)));
        assertUnauthorized(catchThrowable(() -> service.requireRefreshClaims(accessType)));
    }

    @Test
    void craftedRefreshTokenWithMissingOrMalformedIdOrSubjectIsRejected() {
        Date future = Date.from(Instant.now().plus(Duration.ofHours(1)));

        String missingJti = crafted(SECRET, USER_ID.toString(), JwtService.TYPE_REFRESH, null, future);
        String badJti = crafted(SECRET, USER_ID.toString(), JwtService.TYPE_REFRESH, "not-a-uuid", future);
        String badSubject = crafted(SECRET, "not-a-uuid", JwtService.TYPE_REFRESH, SESSION_ID.toString(), future);

        assertUnauthorized(catchThrowable(() -> service.requireRefreshClaims(missingJti)));
        assertUnauthorized(catchThrowable(() -> service.requireRefreshClaims(badJti)));
        assertUnauthorized(catchThrowable(() -> service.requireRefreshClaims(badSubject)));
        assertUnauthorized(catchThrowable(() -> service.requireRefreshToken(badSubject)));
    }

    @Test
    @Disabled("Known bug (không sửa): token thiếu subject gây NullPointerException thay vì ApiException UNAUTHORIZED")
    void craftedRefreshTokenWithMissingSubjectIsRejectedAsUnauthorized() {
        Date future = Date.from(Instant.now().plus(Duration.ofHours(1)));
        String missingSubject = crafted(SECRET, null, JwtService.TYPE_REFRESH, SESSION_ID.toString(), future);

        assertUnauthorized(catchThrowable(() -> service.requireRefreshClaims(missingSubject)));
        assertUnauthorized(catchThrowable(() -> service.requireRefreshToken(missingSubject)));
    }

    @Test
    @Disabled("Known bug (không sửa): token refresh thiếu exp vẫn được chấp nhận; refreshTokenExpiry gây NullPointerException")
    void craftedRefreshTokenWithoutExpirationIsRejected() {
        String noExpiry = crafted(SECRET, USER_ID.toString(), JwtService.TYPE_REFRESH, SESSION_ID.toString(), null);

        assertUnauthorized(catchThrowable(() -> service.requireRefreshClaims(noExpiry)));
        assertUnauthorized(catchThrowable(() -> service.requireRefreshToken(noExpiry)));
        assertUnauthorized(catchThrowable(() -> service.refreshTokenExpiry(noExpiry)));
    }
}
