package com.soa.gr6.lms.repository;

import com.soa.gr6.lms.domain.ComplaintAttachment;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.UUID;

public interface ComplaintAttachmentRepository extends JpaRepository<ComplaintAttachment, UUID> {}

