package com.soa.gr6.lms.domain;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.UUID;

import org.junit.jupiter.api.Test;

import com.soa.gr6.lms.domain.enums.BookFileKind;
import com.soa.gr6.lms.domain.enums.BookFileStatus;

class BookFileDomainTest {

    private static BookFile bookFile() {
        return new BookFile(
                UUID.randomUUID(), new Book("Clean Code"), BookFileKind.FULL,
                "books/1/original.pdf", "clean-code.pdf", "application/pdf", 2048L,
                "m".repeat(64), 464, UUID.randomUUID());
    }

    @Test
    void newFileIsActive() {
        BookFile file = bookFile();

        assertThat(file.isActive()).isTrue();
        assertThat(file.getStatus()).isEqualTo(BookFileStatus.ACTIVE);
        assertThat(file.getKind()).isEqualTo(BookFileKind.FULL);
        assertThat(file.getPageCount()).isEqualTo(464);
        assertThat(file.getCreatedAt()).isNotNull();
        assertThat(file.getArchivedAt()).isNull();
    }

    @Test
    void archiveOnlyStampsTheFirstMoment() {
        BookFile file = bookFile();

        file.archive();
        assertThat(file.isActive()).isFalse();
        assertThat(file.getStatus()).isEqualTo(BookFileStatus.ARCHIVED);
        assertThat(file.getArchivedAt()).isNotNull();

        java.time.Instant firstArchive = file.getArchivedAt();
        file.archive();
        assertThat(file.getArchivedAt()).isEqualTo(firstArchive);
    }
}
