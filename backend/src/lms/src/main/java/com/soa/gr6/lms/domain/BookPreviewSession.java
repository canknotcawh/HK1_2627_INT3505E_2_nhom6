package com.soa.gr6.lms.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.PostLoad;
import jakarta.persistence.PostPersist;
import jakarta.persistence.Table;
import jakarta.persistence.Transient;
import lombok.Getter;
import org.springframework.data.domain.Persistable;

import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "book_preview_session")
@Getter
public class BookPreviewSession implements Persistable<String> {
    @Id
    @Column(length = 32, nullable = false)
    private String fingerprint;

    @Column(name = "token_hash", length = 64, nullable = false, unique = true)
    private String tokenHash;

    @Column(name = "book_id", nullable = false)
    private UUID bookId;

    @Column(name = "book_title", length = 500, nullable = false)
    private String bookTitle;

    @Column(name = "user_id")
    private UUID userId;

    @Column(name = "page_count", nullable = false)
    private int pageCount;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    @Column(name = "expires_at", nullable = false)
    private Instant expiresAt;

    @Column(name = "master_version", length = 64)
    private String masterVersion;

    @Column(name = "embedding_config", length = 160)
    private String embeddingConfig;

    @Column(name = "canary_token_id")
    private UUID canaryTokenId;

    public void linkCanary(UUID tokenId) {
        this.canaryTokenId = tokenId;
    }

    @Transient
    private boolean newSession = true;

    protected BookPreviewSession() {
    }

    public BookPreviewSession(String fingerprint, String tokenHash, Book book, UUID userId,
                              int pageCount, Instant createdAt, Instant expiresAt) {
        this(fingerprint, tokenHash, book, userId, pageCount, createdAt, expiresAt, null, null);
    }

    public BookPreviewSession(String fingerprint, String tokenHash, Book book, UUID userId, int pageCount,
                              Instant createdAt, Instant expiresAt, String masterVersion, String embeddingConfig) {
        this.fingerprint = fingerprint;
        this.tokenHash = tokenHash;
        this.bookId = book.getId();
        this.bookTitle = book.getTitle();
        this.userId = userId;
        this.pageCount = pageCount;
        this.createdAt = createdAt;
        this.expiresAt = expiresAt;
        this.masterVersion = masterVersion;
        this.embeddingConfig = embeddingConfig;
    }

    @Override
    public String getId() {
        return fingerprint;
    }

    @Override
    public boolean isNew() {
        return newSession;
    }

    @PostLoad
    @PostPersist
    private void markPersisted() {
        newSession = false;
    }
}
