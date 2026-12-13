package com.soa.gr6.lms.domain;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.util.UUID;

import org.junit.jupiter.api.Test;

import com.soa.gr6.lms.domain.enums.SecurityEventSeverity;
import com.soa.gr6.lms.domain.enums.SecurityEventType;

class SecurityEventLogDomainTest {

    private static SecurityEventLog event(String email) {
        return new SecurityEventLog(
                null, email, SecurityEventType.SCREENSHOT_ATTEMPT, SecurityEventSeverity.HIGH,
                "/books/1/read", UUID.randomUUID(), "Clean Code", "PrintScreen", "10.0.0.1", "Mozilla");
    }

    @Test
    void emailIsStoredAndFallsBackToAnonymousWhenBlank() {
        assertThat(event(null).getUserEmail()).isEqualTo("anonymous");
        assertThat(event("   ").getUserEmail()).isEqualTo("anonymous");

        SecurityEventLog log = event("reader@lms.local");
        assertThat(log.getUserEmail()).isEqualTo("reader@lms.local");
        assertThat(log.getEventType()).isEqualTo(SecurityEventType.SCREENSHOT_ATTEMPT);
        assertThat(log.getSeverity()).isEqualTo(SecurityEventSeverity.HIGH);
        assertThat(log.getBookTitle()).isEqualTo("Clean Code");
        assertThat(log.getDetails()).isEqualTo("PrintScreen");
    }

    @Test
    void creationTimeIsStampedAndNotOverwrittenOnPersist() {
        Instant fixed = Instant.parse("2026-11-24T08:00:00Z");
        SecurityEventLog log = event("reader@lms.local");
        log.setCreatedAt(fixed);

        log.onCreate();

        assertThat(log.getCreatedAt()).isEqualTo(fixed);

        SecurityEventLog stamped = event("reader@lms.local");
        stamped.setCreatedAt(null);
        stamped.onCreate();
        assertThat(stamped.getCreatedAt()).isNotNull();
    }
}
