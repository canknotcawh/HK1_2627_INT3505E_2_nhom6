package com.soa.gr6.lms.repository;

import com.soa.gr6.lms.domain.BookPreviewSession;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

public interface BookPreviewSessionRepository extends JpaRepository<BookPreviewSession, String> {
    Optional<BookPreviewSession> findByTokenHashAndBookId(String tokenHash, UUID bookId);

    Optional<BookPreviewSession> findByFingerprintAndCreatedAtGreaterThanEqual(String fingerprint, Instant cutoff);

    Page<BookPreviewSession> findByCreatedAtGreaterThanEqual(Instant cutoff, Pageable pageable);

    @Modifying
    @Query("delete from BookPreviewSession s where s.createdAt < :cutoff")
    void deleteOlderThan(Instant cutoff);
}
