package com.soa.gr6.lms.domain;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

class BookPreviewSessionTest {

    private static final Instant CREATED = Instant.parse("2026-11-24T08:00:00Z");

    private static Book book() {
        Book book = new Book("Clean Architecture");
        ReflectionTestUtils.setField(book, "id", UUID.randomUUID());
        return book;
    }

    @Test
    void newSessionCopiesBookIdentityAndStartsUnsaved() {
        Book book = book();
        UUID userId = UUID.randomUUID();
        BookPreviewSession session = new BookPreviewSession(
                "fp-1", "j".repeat(64), book, userId, 120, CREATED, CREATED.plus(15, ChronoUnit.MINUTES));

        assertThat(session.getId()).isEqualTo("fp-1");
        assertThat(session.isNew()).isTrue();
        assertThat(session.getBookId()).isEqualTo(book.getId());
        assertThat(session.getBookTitle()).isEqualTo("Clean Architecture");
        assertThat(session.getUserId()).isEqualTo(userId);
        assertThat(session.getPageCount()).isEqualTo(120);
        assertThat(session.getMasterVersion()).isNull();
        assertThat(session.getEmbeddingConfig()).isNull();
    }

    @Test
    void extendedConstructorStoresV6MetadataAndCanaryLink() {
        Book book = book();
        BookPreviewSession session = new BookPreviewSession(
                "fp-2", "k".repeat(64), book, null, 10, CREATED, CREATED.plus(15, ChronoUnit.MINUTES),
                "v6-2026-11", "spread-4/rep-3");

        UUID tokenId = UUID.randomUUID();
        session.linkCanary(tokenId);

        assertThat(session.getUserId()).isNull();
        assertThat(session.getMasterVersion()).isEqualTo("v6-2026-11");
        assertThat(session.getEmbeddingConfig()).isEqualTo("spread-4/rep-3");
        assertThat(session.getCanaryTokenId()).isEqualTo(tokenId);
    }
}
