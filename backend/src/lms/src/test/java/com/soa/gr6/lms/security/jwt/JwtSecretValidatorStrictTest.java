package com.soa.gr6.lms.security.jwt;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;
import org.springframework.mock.env.MockEnvironment;

class JwtSecretValidatorStrictTest {

    @Test
    void rejectsNullAndMultibyteSecretsShorterThan32Bytes() {
        MockEnvironment dev = new MockEnvironment();
        dev.setActiveProfiles("dev");

        assertThatThrownBy(() -> new JwtSecretValidator(null, dev).validate())
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("32 UTF-8 bytes");
        // 10 x 'ế' = 30 bytes; 11 x 'ế' = 33 bytes.
        assertThatThrownBy(() -> new JwtSecretValidator("ế".repeat(10), dev).validate())
                .isInstanceOf(IllegalStateException.class);
        assertThatCode(() -> new JwtSecretValidator("ế".repeat(11), dev).validate())
                .doesNotThrowAnyException();
    }

    @Test
    void acceptsExactly32ByteCustomSecretOutsideDevProfile() {
        MockEnvironment production = new MockEnvironment();
        production.setActiveProfiles("prod");

        assertThatCode(() -> new JwtSecretValidator("x".repeat(32), production).validate())
                .doesNotThrowAnyException();
    }
}
