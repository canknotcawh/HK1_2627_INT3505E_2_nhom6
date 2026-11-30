package com.soa.gr6.lms.repository;

import com.soa.gr6.lms.domain.Complaint;
import com.soa.gr6.lms.domain.enums.ComplaintStatus;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.UUID;

public interface ComplaintRepository extends JpaRepository<Complaint, UUID> {

    @Query("""
            SELECT c FROM Complaint c
            WHERE (:status IS NULL OR c.status = :status)
            ORDER BY c.createdAt DESC
            """)
    Page<Complaint> findAllByStatus(@Param("status") ComplaintStatus status, Pageable pageable);

    Page<Complaint> findByUser_IdOrderByCreatedAtDesc(UUID userId, Pageable pageable);
}

