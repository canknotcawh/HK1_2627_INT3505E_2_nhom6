package com.soa.gr6.lms.service.imple;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import com.soa.gr6.lms.domain.Book;
import com.soa.gr6.lms.domain.User;
import com.soa.gr6.lms.exception.BookUnavailableException;
import com.soa.gr6.lms.exception.DomainException;
import com.soa.gr6.lms.repository.BookRepository;
import com.soa.gr6.lms.repository.UserRepository;
import com.soa.gr6.lms.service.LoanService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;

/**
 * Hai người đọc mượn bản cuối cùng của cùng một sách ở cùng thời điểm, qua LoanServiceImpl.
 * Chỉ đúng một lượt mượn được commit; sách còn 0 bản khả dụng và không có loan thứ hai.
 */
@EnabledIfEnvironmentVariable(named = "LMS_IT", matches = "true")
@SpringBootTest
class LoanServiceConcurrencyStrictTest {

    @Autowired
    private LoanService loanService;

    @Autowired
    private BookRepository bookRepository;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private JdbcTemplate jdbc;

    private record Attempt(UUID userId, UUID loanId, Throwable error) {
        boolean succeeded() {
            return error == null;
        }
    }

    private Callable<Attempt> attemptFor(UUID userId, UUID bookId, CountDownLatch ready, CountDownLatch start) {
        return () -> {
            ready.countDown();
            if (!start.await(5, TimeUnit.SECONDS)) {
                throw new IllegalStateException("start latch timeout");
            }
            try {
                var response = loanService.borrowBook(userId, bookId);
                return new Attempt(userId, response.id(), null);
            } catch (Throwable error) {
                return new Attempt(userId, null, error);
            }
        };
    }

    @Test
    void twoUsersBorrowingLastCopySimultaneouslyOnlyOneSucceeds() throws Exception {
        ExecutorService pool = Executors.newFixedThreadPool(2);
        List<UUID> userIds = new ArrayList<>();
        UUID bookId = null;
        try {
            Book book = new Book("Strict Last Copy");
            book.updateCopyCounts(1, 1);
            bookId = bookRepository.saveAndFlush(book).getId();

            UUID firstUser = userRepository.saveAndFlush(new User(
                    "strict-loan-sub-" + UUID.randomUUID(),
                    "strict-loan-" + UUID.randomUUID() + "@lms.local",
                    "Strict Borrower One")).getId();
            UUID secondUser = userRepository.saveAndFlush(new User(
                    "strict-loan-sub-" + UUID.randomUUID(),
                    "strict-loan-" + UUID.randomUUID() + "@lms.local",
                    "Strict Borrower Two")).getId();
            userIds.add(firstUser);
            userIds.add(secondUser);

            CountDownLatch ready = new CountDownLatch(2);
            CountDownLatch start = new CountDownLatch(1);
            Future<Attempt> first = pool.submit(attemptFor(firstUser, bookId, ready, start));
            Future<Attempt> second = pool.submit(attemptFor(secondUser, bookId, ready, start));
            assertThat(ready.await(5, TimeUnit.SECONDS)).isTrue();
            start.countDown();

            Attempt one = first.get(10, TimeUnit.SECONDS);
            Attempt two = second.get(10, TimeUnit.SECONDS);
            List<Attempt> attempts = List.of(one, two);

            assertThat(attempts.stream().filter(Attempt::succeeded).toList()).hasSize(1);
            Attempt winner = attempts.stream().filter(Attempt::succeeded).findFirst().orElseThrow();
            Attempt loser = attempts.stream().filter(a -> !a.succeeded()).findFirst().orElseThrow();
            assertThat(loser.error()).isInstanceOf(BookUnavailableException.class);
            assertThat(((DomainException) loser.error()).getCode()).isEqualTo("NO_COPIES_AVAILABLE");
            assertThat(winner.loanId()).isNotNull();

            assertThat(jdbc.queryForObject(
                    "SELECT total_copies FROM book WHERE id = ?", Integer.class, bookId)).isEqualTo(1);
            assertThat(jdbc.queryForObject(
                    "SELECT available_copies FROM book WHERE id = ?", Integer.class, bookId)).isZero();
            assertThat(jdbc.queryForObject(
                    "SELECT count(*) FROM loan WHERE book_id = ?", Long.class, bookId)).isEqualTo(1);
            assertThat(jdbc.queryForObject(
                    "SELECT user_id FROM loan WHERE book_id = ?", UUID.class, bookId))
                    .isEqualTo(winner.userId());
            assertThat(jdbc.queryForObject(
                    "SELECT count(*) FROM loan WHERE user_id = ?", Long.class, loser.userId())).isZero();
        } finally {
            pool.shutdownNow();
            if (bookId != null) {
                jdbc.update("DELETE FROM loan WHERE book_id = ?", bookId);
                jdbc.update("DELETE FROM book WHERE id = ?", bookId);
            }
            for (UUID userId : userIds) {
                jdbc.update("DELETE FROM app_user WHERE id = ?", userId);
            }
        }
    }
}
