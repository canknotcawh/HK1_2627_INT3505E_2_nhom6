package com.soa.gr6.lms.dto;

import java.time.Instant;

/** Báo cáo của chính độc giả; unread: đã có kết quả mà độc giả chưa mở xem. */
public record MyComplaintResponse(String code, String reason, String bookTitle, String status, String adminResponse,
                                  Instant createdAt, Instant resolvedAt, boolean unread) {
}
