package com.soa.gr6.lms.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowable;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.Year;
import java.time.temporal.ChronoUnit;

import com.soa.gr6.lms.domain.enums.LoanStatus;
import com.soa.gr6.lms.domain.enums.ReviewStatus;
import com.soa.gr6.lms.exception.DomainException;
import com.soa.gr6.lms.exception.InvalidDomainStateException;
import com.soa.gr6.lms.exception.LoanRenewalException;
import com.soa.gr6.lms.exception.LoanStateException;
import org.assertj.core.api.ThrowableAssert.ThrowingCallable;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

class DomainBoundaryStrictTest {

    private static void assertCode(ThrowingCallable call, Class<? extends DomainException> type, String code) {
        Throwable thrown = catchThrowable(call);
        assertThat(thrown).isInstanceOf(type);
        assertThat(((DomainException) thrown).getCode()).isEqualTo(code);
    }

    private static Book book(int total, int available) {
        Book book = new Book("Strict Book");
        book.updateCopyCounts(total, available);
        return book;
    }

    private static User user() {
        return new User("sub-1", "strict@example.test", "Strict User");
    }

    private static Loan loan(int total, int available, Instant dueAt) {
        return new Loan(book(total, available), user(), dueAt);
    }

    // ------------------------------------------------------------------ Loan

    @Test
    void loanConstructorRejectsNullFieldsAndPastDueDateWithoutTouchingBook() {
        Book book = book(1, 1);
        Instant future = Instant.now().plus(1, ChronoUnit.HOURS);

        assertCode(() -> new Loan(null, user(), future), InvalidDomainStateException.class, "LOAN_FIELDS_REQUIRED");
        assertCode(() -> new Loan(book, null, future), InvalidDomainStateException.class, "LOAN_FIELDS_REQUIRED");
        assertCode(() -> new Loan(book, user(), null), InvalidDomainStateException.class, "LOAN_FIELDS_REQUIRED");
        assertCode(() -> new Loan(book, user(), Instant.now().minusSeconds(1)),
                InvalidDomainStateException.class, "DUE_DATE_INVALID");
        assertThat(book.getAvailableCopies()).isEqualTo(1);
        assertThat(book.getBorrowCount()).isZero();
    }

    @Test
    void returningWithNullDateOrTwiceDoesNotChangeBookTwice() {
        Book book = book(1, 1);
        Loan loan = new Loan(book, user(), Instant.now().plus(1, ChronoUnit.DAYS));
        assertThat(book.getAvailableCopies()).isZero();

        assertCode(() -> loan.returnBook(null), InvalidDomainStateException.class, "RETURN_DATE_REQUIRED");
        assertThat(loan.getStatus()).isEqualTo(LoanStatus.ACTIVE);
        assertThat(book.getAvailableCopies()).isZero();

        Instant returnedAt = Instant.now();
        loan.returnBook(returnedAt);
        assertCode(() -> loan.returnBook(Instant.now()), LoanStateException.class, "LOAN_ALREADY_CLOSED");
        assertThat(loan.getStatus()).isEqualTo(LoanStatus.RETURNED);
        assertThat(loan.getReturnedAt()).isEqualTo(returnedAt);
        assertThat(book.getAvailableCopies()).isEqualTo(1);
    }

    @Test
    void rejectReturnRequestAtExactDueDateIsActiveAndOneNanosecondAfterIsOverdue() {
        Instant dueAt = Instant.now().plus(2, ChronoUnit.HOURS);
        Loan atDue = loan(1, 1, dueAt);
        atDue.requestReturn();
        atDue.rejectReturnRequest(dueAt);
        assertThat(atDue.getStatus()).isEqualTo(LoanStatus.ACTIVE);

        Loan afterDue = loan(1, 1, dueAt);
        afterDue.requestReturn();
        afterDue.rejectReturnRequest(dueAt.plusNanos(1));
        assertThat(afterDue.getStatus()).isEqualTo(LoanStatus.OVERDUE);
    }

    @Test
    void markOverdueRequiresDateStrictlyAfterDueAndActiveLoan() {
        Instant dueAt = Instant.now().plus(1, ChronoUnit.HOURS);
        Loan loan = loan(1, 1, dueAt);

        assertCode(() -> loan.markOverdue(dueAt), InvalidDomainStateException.class, "OVERDUE_DATE_INVALID");
        loan.markOverdue(dueAt.plusNanos(1));
        assertThat(loan.getStatus()).isEqualTo(LoanStatus.OVERDUE);

        Loan pending = loan(1, 1, dueAt);
        pending.requestReturn();
        assertCode(() -> pending.markOverdue(dueAt.plusSeconds(1)), LoanStateException.class, "LOAN_NOT_ACTIVE");
    }

    @Test
    void renewRejectsEarlierDateAndNonActiveLoansWithoutChangingState() {
        Instant dueAt = Instant.now().plus(1, ChronoUnit.DAYS);
        Loan loan = loan(1, 1, dueAt);

        assertCode(() -> loan.renew(dueAt.minusSeconds(1)), InvalidDomainStateException.class, "NEW_DUE_DATE_INVALID");
        assertThat(loan.getRenewedCount()).isZero();
        assertThat(loan.getDueAt()).isEqualTo(dueAt);

        Loan overdue = loan(1, 1, dueAt);
        overdue.markOverdue(dueAt.plusSeconds(1));
        assertCode(() -> overdue.renew(dueAt.plus(2, ChronoUnit.DAYS)), LoanRenewalException.class, "LOAN_NOT_RENEWABLE");

        Loan pending = loan(1, 1, dueAt);
        pending.requestReturn();
        assertCode(() -> pending.renew(dueAt.plus(2, ChronoUnit.DAYS)), LoanRenewalException.class, "LOAN_NOT_RENEWABLE");

        Loan returned = loan(1, 1, dueAt);
        returned.returnBook(Instant.now());
        assertCode(() -> returned.renew(dueAt.plus(2, ChronoUnit.DAYS)), LoanRenewalException.class, "LOAN_NOT_RENEWABLE");

        Loan lost = loan(1, 1, dueAt);
        lost.markLost();
        assertCode(() -> lost.renew(dueAt.plus(2, ChronoUnit.DAYS)), LoanRenewalException.class, "LOAN_NOT_RENEWABLE");
    }

    @Test
    void lostFlowDoesNotWriteOffTwiceAndAcceptsPendingLoanLoss() {
        Book book = book(2, 2);
        Loan loan = new Loan(book, user(), Instant.now().plus(1, ChronoUnit.DAYS));
        assertThat(book.getAvailableCopies()).isEqualTo(1);

        loan.markLost();
        assertThat(loan.getStatus()).isEqualTo(LoanStatus.LOST);
        assertThat(book.getTotalCopies()).isEqualTo(1);
        assertCode(loan::markLost, LoanStateException.class, "LOAN_ALREADY_CLOSED");
        assertThat(book.getTotalCopies()).isEqualTo(1);

        assertCode(() -> loan.recoverLost(null), InvalidDomainStateException.class, "RETURN_DATE_REQUIRED");
        assertThat(loan.getStatus()).isEqualTo(LoanStatus.LOST);
        assertThat(book.getTotalCopies()).isEqualTo(1);

        Instant returnedAt = Instant.now();
        loan.recoverLost(returnedAt);
        assertThat(loan.getStatus()).isEqualTo(LoanStatus.RETURNED);
        assertThat(book.getTotalCopies()).isEqualTo(2);
        assertThat(book.getAvailableCopies()).isEqualTo(2);

        Loan pendingThenLost = loan(1, 1, Instant.now().plus(1, ChronoUnit.DAYS));
        pendingThenLost.requestReturn();
        pendingThenLost.markLost();
        assertThat(pendingThenLost.getStatus()).isEqualTo(LoanStatus.LOST);
    }

    // ------------------------------------------------------------------ Book

    @Test
    void metadataUpdateIsAtomicWhenAnyFieldIsInvalid() {
        Book book = new Book("Original");
        book.updateMetadata("9780132350884", "Original", "Sub", "Desc", "en", 2008, 464, "cover");
        book.updateGgId("gg1234567890");

        assertCode(() -> book.updateMetadata("9780132350884", "Changed", "New Sub", "New Desc", "vi",
                Year.now().getValue(), -1, "new-cover"), InvalidDomainStateException.class, "NEGATIVE_PAGECOUNT");
        assertCode(() -> book.updateMetadata("bad-isbn", "Changed", null, null, null, null, null, null),
                InvalidDomainStateException.class, "ISBN13_INVALID");

        assertThat(book.getTitle()).isEqualTo("Original");
        assertThat(book.getSubtitle()).isEqualTo("Sub");
        assertThat(book.getDescription()).isEqualTo("Desc");
        assertThat(book.getLanguage()).isEqualTo("en");
        assertThat(book.getPublishedYear()).isEqualTo(2008);
        assertThat(book.getPageCount()).isEqualTo(464);
        assertThat(book.getCoverImageUrl()).isEqualTo("cover");
        assertThat(book.getGgId()).isEqualTo("gg1234567890");
    }

    @Test
    void isbnLanguageYearPageCountAndGgIdBoundaries() {
        Book book = new Book("Bounds");
        book.updateMetadata(null, "Bounds", null, null, "   ", null, 0, null);
        assertThat(book.getIsbn13()).isNull();
        assertThat(book.getLanguage()).isNull();
        assertThat(book.getPageCount()).isZero();

        book.updateMetadata("9780132350884", "Bounds", null, null, "vi-VN-1234", Year.now().getValue() + 1, null, null);
        assertThat(book.getLanguage()).isEqualTo("vi-VN-1234");
        assertThat(book.getPublishedYear()).isEqualTo(Year.now().getValue() + 1);

        for (String badIsbn : new String[]{"978013235088", "97801323508844", "978013235088X", "９７８０１３２３５０８８４"}) {
            assertCode(() -> book.updateMetadata(badIsbn, "Bounds", null, null, null, null, null, null),
                    InvalidDomainStateException.class, "ISBN13_INVALID");
        }

        book.updateGgId("123456789012");
        assertThat(book.getGgId()).isEqualTo("123456789012");
        assertCode(() -> book.updateGgId("12345678901"), InvalidDomainStateException.class, "GG_ID_INVALID");
        assertCode(() -> book.updateGgId("1234567890123"), InvalidDomainStateException.class, "GG_ID_INVALID");
    }

    @Test
    void ratingBoundariesAreStrictAndInvalidUpdatesKeepPreviousValues() {
        Book book = book(2, 2);
        book.updateRating(BigDecimal.ZERO, 0);
        assertThat(book.getRatingAvg()).isEqualByComparingTo("0");
        book.updateRating(new BigDecimal("5.00"), 3);
        assertThat(book.getRatingAvg()).isEqualByComparingTo("5");

        assertCode(() -> book.updateRating(new BigDecimal("-0.001"), 1), InvalidDomainStateException.class, "RATING_INVALID");
        assertCode(() -> book.updateRating(new BigDecimal("5.001"), 1), InvalidDomainStateException.class, "RATING_INVALID");
        assertCode(() -> book.updateRating(null, 1), InvalidDomainStateException.class, "RATING_INVALID");
        assertCode(() -> book.updateRating(new BigDecimal("4.5"), -1), InvalidDomainStateException.class, "RATING_INVALID");
        assertThat(book.getRatingAvg()).isEqualByComparingTo("5");
        assertThat(book.getRatingCount()).isEqualTo(3);
    }

    // ------------------------------------------------------------------ BookReview

    @Test
    void reviewCommentLengthBoundariesTrimAndWhitespaceHandling() {
        Book book = book(1, 1);
        User user = user();

        assertThat(new BookReview(book, user, 1, "  1234567890  ").getComment()).isEqualTo("1234567890");
        assertThat(new BookReview(book, user, 5, "a".repeat(1000)).getComment()).hasSize(1000);
        assertThat(new BookReview(book, user, 3, "   ").getComment()).isNull();

        assertCode(() -> new BookReview(book, user, 3, "  123456789  "),
                InvalidDomainStateException.class, "COMMENT_LENGTH_INVALID");
        assertCode(() -> new BookReview(null, user, 3, "valid comment"),
                InvalidDomainStateException.class, "REVIEW_TARGET_REQUIRED");
        assertCode(() -> new BookReview(book, null, 3, "valid comment"),
                InvalidDomainStateException.class, "REVIEW_TARGET_REQUIRED");
    }

    @Test
    void reviewFailedUpdatesLeaveStateUntouchedAndRestoreAllowsEditingAgain() {
        BookReview review = new BookReview(book(1, 1), user(), 4, "Initial comment text");

        assertCode(() -> review.update(0, "Updated comment text"), InvalidDomainStateException.class, "RATING_OUT_OF_RANGE");
        assertCode(() -> review.update(5, "too short"), InvalidDomainStateException.class, "COMMENT_LENGTH_INVALID");
        assertThat(review.getRating()).isEqualTo(4);
        assertThat(review.getComment()).isEqualTo("Initial comment text");

        review.hideByAdmin();
        assertThat(review.getStatus()).isEqualTo(ReviewStatus.HIDDEN_BY_ADMIN);
        assertCode(() -> review.update(5, "Updated comment text"), InvalidDomainStateException.class, "REVIEW_INACTIVE");
        review.restore();
        review.update(5, "Updated comment text");
        assertThat(review.getRating()).isEqualTo(5);
        assertThat(review.getComment()).isEqualTo("Updated comment text");

        review.deleteByUser();
        assertThat(review.getStatus()).isEqualTo(ReviewStatus.DELETED);
        review.restore();
        assertThat(review.getStatus()).isEqualTo(ReviewStatus.VISIBLE);
    }

    // ------------------------------------------------------------------ User

    @Test
    void passwordResetRequestCooldownIsStrictAtSixtySeconds() {
        User user = user();
        assertThat(user.canRequestPasswordReset(Instant.now())).isTrue();

        Instant requestedAt = Instant.parse("2026-11-29T10:00:00Z");
        user.markPasswordResetRequested(requestedAt);
        assertThat(user.canRequestPasswordReset(requestedAt.plusSeconds(59))).isFalse();
        assertThat(user.canRequestPasswordReset(requestedAt.plusSeconds(60))).isFalse();
        assertThat(user.canRequestPasswordReset(requestedAt.plusSeconds(60).plusNanos(1))).isTrue();
    }

    @Test
    void googleIdentityLinkingOnlyWorksOnceForUnlinkedLegacyAccount() {
        User legacy = new User();
        ReflectionTestUtils.setField(legacy, "keycloakSubject", "legacy-sub");
        assertThat(legacy.isUnlinkedLegacyKeycloakAccount()).isTrue();

        legacy.linkGoogleIdentity("google-sub");
        assertThat(legacy.getGoogleSubject()).isEqualTo("google-sub");
        assertThat(legacy.isUnlinkedLegacyKeycloakAccount()).isFalse();
        assertCode(() -> legacy.linkGoogleIdentity("other-google-sub"),
                InvalidDomainStateException.class, "INVALID_IDENTITY_LINK");

        User passwordUser = User.withPassword("p@example.test", "Password User", "hash");
        assertCode(() -> passwordUser.linkGoogleIdentity("google-sub"),
                InvalidDomainStateException.class, "INVALID_IDENTITY_LINK");
        User googleUser = new User("google-sub", "g@example.test", "Google User");
        assertCode(() -> googleUser.linkGoogleIdentity("another-sub"),
                InvalidDomainStateException.class, "INVALID_IDENTITY_LINK");
        User plain = user();
        assertCode(() -> plain.linkGoogleIdentity("google-sub"),
                InvalidDomainStateException.class, "INVALID_IDENTITY_LINK");
    }
}
