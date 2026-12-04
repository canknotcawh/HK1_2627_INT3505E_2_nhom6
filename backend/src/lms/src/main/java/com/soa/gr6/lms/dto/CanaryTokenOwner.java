package com.soa.gr6.lms.dto;

import java.util.UUID;

/** Người đọc và cuốn sách của một canary token; phẳng để dùng trong constructor expression của JPQL. */
public record CanaryTokenOwner(UUID userId, UUID bookId) {
}
