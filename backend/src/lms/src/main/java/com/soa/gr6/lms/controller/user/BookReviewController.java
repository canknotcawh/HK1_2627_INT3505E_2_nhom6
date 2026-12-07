package com.soa.gr6.lms.controller.user;

import com.soa.gr6.lms.dto.CreateReviewRequest;
import com.soa.gr6.lms.dto.ReviewEligibilityResponse;
import com.soa.gr6.lms.dto.ReviewRequest;
import com.soa.gr6.lms.dto.ReviewResponse;
import com.soa.gr6.lms.security.AuthenticatedUser;
import com.soa.gr6.lms.service.BookReviewService;
import jakarta.validation.Valid;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.web.PageableDefault;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.util.UUID;

/** Đánh giá của chính người đang đăng nhập; đọc đánh giá công khai của một sách ở {@code /public/books/{id}/reviews}. */
@RestController
@RequestMapping("/api/v1/users/me")
public class BookReviewController {

    private final BookReviewService bookReviewService;

    public BookReviewController(BookReviewService bookReviewService) {
        this.bookReviewService = bookReviewService;
    }

    @PostMapping("/reviews")
    @ResponseStatus(HttpStatus.CREATED)
    public ReviewResponse createReview(
            @AuthenticationPrincipal AuthenticatedUser principal,
            @Valid @RequestBody CreateReviewRequest request) {
        return bookReviewService.createReview(principal.id(), request.bookId(), request.toReviewRequest());
    }

    /** Có {@code bookId} thì trả đánh giá của tôi cho sách đó (0 hoặc 1 phần tử). */
    @GetMapping("/reviews")
    public Page<ReviewResponse> listMyReviews(
            @AuthenticationPrincipal AuthenticatedUser principal,
            @RequestParam(required = false) UUID bookId,
            @PageableDefault(size = 10, sort = "createdAt", direction = Sort.Direction.DESC) Pageable pageable) {
        if (bookId != null) {
            var mine = bookReviewService.getUserReviewForBook(principal.id(), bookId).stream().toList();
            return new PageImpl<>(mine, pageable, mine.size());
        }
        return bookReviewService.listUserReviews(principal.id(), pageable);
    }

    @PutMapping("/reviews/{reviewId}")
    public ReviewResponse updateReview(
            @AuthenticationPrincipal AuthenticatedUser principal,
            @PathVariable UUID reviewId,
            @Valid @RequestBody ReviewRequest request) {
        return bookReviewService.updateReview(principal.id(), reviewId, request);
    }

    @DeleteMapping("/reviews/{reviewId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void deleteReview(
            @AuthenticationPrincipal AuthenticatedUser principal,
            @PathVariable UUID reviewId) {
        bookReviewService.deleteReviewByUser(principal.id(), reviewId);
    }

    @GetMapping("/books/{bookId}/review-eligibility")
    public ReviewEligibilityResponse checkEligibility(
            @AuthenticationPrincipal AuthenticatedUser principal,
            @PathVariable UUID bookId) {
        return bookReviewService.checkEligibility(principal.id(), bookId);
    }
}
