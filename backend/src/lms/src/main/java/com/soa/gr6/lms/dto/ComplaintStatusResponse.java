package com.soa.gr6.lms.dto;

import java.time.Instant;

/** Phần độc giả được thấy khi tra cứu khiếu nại bằng mã và email. */
public record ComplaintStatusResponse(String code, String status, String adminResponse, Instant createdAt,
                                      Instant resolvedAt) {
}
