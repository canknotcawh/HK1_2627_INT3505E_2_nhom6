package com.soa.gr6.lms.dto;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.util.UUID;

/** Body của {@code POST /api/v1/users/me/reviews}: như {@link ReviewRequest}, thêm sách được đánh giá. */
public record CreateReviewRequest(
        @NotNull(message = "bookId is required")
        UUID bookId,

        @NotNull(message = "Rating is required")
        @Min(value = 1, message = "Rating must be at least 1")
        @Max(value = 5, message = "Rating must be at most 5")
        Integer rating,

        @Size(max = 1000, message = "Comment must not exceed 1000 characters")
        String comment) {

    public ReviewRequest toReviewRequest() {
        return new ReviewRequest(rating, comment);
    }
}
