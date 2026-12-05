package com.soa.gr6.lms.dto;

import java.util.UUID;

/** Báo cáo rò rỉ đã đọc từ form: reason là một trong các mã của {@link Reason}. */
public record ComplaintSubmission(String email, String fullName, Reason reason, UUID bookId, String sourceUrl,
                                  String description, byte[] image) {

    public enum Reason { FOUND_ONLINE, SOCIAL_SHARE, SOLD_COPY, WATERMARK_SEEN, OTHER }
}
