package com.soa.gr6.lms.repository;

import com.soa.gr6.lms.domain.BookPreviewSession;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface BookPreviewSessionRepository extends JpaRepository<BookPreviewSession, String> {
    Optional<BookPreviewSession> findByTokenHashAndBookId(String tokenHash, UUID bookId);

    Optional<BookPreviewSession> findByFingerprintAndCreatedAtGreaterThanEqual(String fingerprint, Instant cutoff);

    Page<BookPreviewSession> findByCreatedAtGreaterThanEqual(Instant cutoff, Pageable pageable);

    List<BookPreviewSession> findByCanaryTokenIdAndCreatedAtGreaterThanEqualOrderByCreatedAtDesc(UUID canaryTokenId,
                                                                                                 Instant cutoff);

    /**
     * canary: 0 = tất cả, 1 = chỉ phiên có canary, 2 = chỉ phiên không có canary.
     * pattern: rỗng nghĩa là không lọc theo từ khóa, ngược lại là chuỗi '%từ khóa%' viết thường.
     */
    @Query("""
            select s from BookPreviewSession s
            where s.createdAt >= :from and s.createdAt <= :to
              and (:canary = 0 or (:canary = 1 and s.canaryTokenId is not null)
                   or (:canary = 2 and s.canaryTokenId is null))
              and (:pattern = '' or lower(s.fingerprint) like :pattern or lower(s.bookTitle) like :pattern
                   or s.userId in (select u.id from User u
                                   where lower(u.fullName) like :pattern or lower(u.email) like :pattern)
                   or s.canaryTokenId in (select t.id from CanaryToken t where lower(t.tokenPrefix) like :pattern))
            """)
    Page<BookPreviewSession> search(@Param("from") Instant from, @Param("to") Instant to,
                                    @Param("canary") int canary, @Param("pattern") String pattern, Pageable pageable);

    @Modifying
    @Query("delete from BookPreviewSession s where s.createdAt < :cutoff")
    void deleteOlderThan(Instant cutoff);
}
