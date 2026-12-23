package com.soa.gr6.lms.service.support;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import org.junit.jupiter.api.Test;

class RateLimiterStrictTest {

    private static final Instant START = Instant.parse("2026-11-24T00:00:00Z");

    private static final class MutableClock extends Clock {
        private Instant instant;

        private MutableClock(Instant instant) {
            this.instant = instant;
        }

        void advance(Duration duration) {
            instant = instant.plus(duration);
        }

        @Override
        public ZoneId getZone() {
            return ZoneOffset.UTC;
        }

        @Override
        public Clock withZone(ZoneId zone) {
            return this;
        }

        @Override
        public Instant instant() {
            return instant;
        }
    }

    @Test
    void rejectsNonPositiveLimitsWithoutConsumingAWindowSlot() {
        RateLimiter limiter = new RateLimiter(new MutableClock(START));

        assertThat(limiter.tryAcquire("k", 0, Duration.ofMinutes(1))).isFalse();
        assertThat(limiter.tryAcquire("k", -5, Duration.ofMinutes(1))).isFalse();
        assertThat(limiter.tryAcquire("k", 1, Duration.ofMinutes(1))).isTrue();
        assertThat(limiter.tryAcquire("k", 1, Duration.ofMinutes(1))).isFalse();
    }

    @Test
    void subSecondZeroAndNegativeWindowsAllUseOneSecondBuckets() {
        MutableClock clock = new MutableClock(START);
        RateLimiter limiter = new RateLimiter(clock);

        assertThat(limiter.tryAcquire("half", 1, Duration.ofMillis(500))).isTrue();
        clock.advance(Duration.ofMillis(600));
        assertThat(limiter.tryAcquire("half", 1, Duration.ofMillis(500))).isFalse();
        clock.advance(Duration.ofMillis(500));
        assertThat(limiter.tryAcquire("half", 1, Duration.ofMillis(500))).isTrue();

        MutableClock clock2 = new MutableClock(START);
        RateLimiter limiter2 = new RateLimiter(clock2);
        assertThat(limiter2.tryAcquire("zero", 1, Duration.ZERO)).isTrue();
        clock2.advance(Duration.ofMillis(999));
        assertThat(limiter2.tryAcquire("zero", 1, Duration.ZERO)).isFalse();
        clock2.advance(Duration.ofMillis(1));
        assertThat(limiter2.tryAcquire("zero", 1, Duration.ZERO)).isTrue();

        MutableClock clock3 = new MutableClock(START);
        RateLimiter limiter3 = new RateLimiter(clock3);
        assertThat(limiter3.tryAcquire("negative", 1, Duration.ofSeconds(-5))).isTrue();
        clock3.advance(Duration.ofMillis(500));
        assertThat(limiter3.tryAcquire("negative", 1, Duration.ofSeconds(-5))).isFalse();
    }

    @Test
    void fixedWindowResetsAtExactSixtySecondBoundary() {
        MutableClock clock = new MutableClock(START);
        RateLimiter limiter = new RateLimiter(clock);

        assertThat(limiter.tryAcquire("k", 1, Duration.ofMinutes(1))).isTrue();
        clock.advance(Duration.ofSeconds(59));
        assertThat(limiter.tryAcquire("k", 1, Duration.ofMinutes(1))).isFalse();
        clock.advance(Duration.ofSeconds(1)); // exactly 60s -> next fixed window
        assertThat(limiter.tryAcquire("k", 1, Duration.ofMinutes(1))).isTrue();
    }

    @Test
    void concurrentAcquiresNeverExceedTheLimit() throws Exception {
        RateLimiter limiter = new RateLimiter(new MutableClock(START));
        int threads = 24;
        ExecutorService pool = Executors.newFixedThreadPool(threads);
        CountDownLatch ready = new CountDownLatch(threads);
        CountDownLatch start = new CountDownLatch(1);
        try {
            List<Future<Boolean>> results = new ArrayList<>();
            for (int i = 0; i < threads; i++) {
                results.add(pool.submit(() -> {
                    ready.countDown();
                    start.await(5, TimeUnit.SECONDS);
                    return limiter.tryAcquire("shared", 5, Duration.ofMinutes(1));
                }));
            }
            assertThat(ready.await(5, TimeUnit.SECONDS)).isTrue();
            start.countDown();
            int allowed = 0;
            for (Future<Boolean> result : results) {
                if (result.get(5, TimeUnit.SECONDS)) {
                    allowed++;
                }
            }
            assertThat(allowed).isEqualTo(5);
            assertThat(limiter.tryAcquire("shared", 5, Duration.ofMinutes(1))).isFalse();
        } finally {
            pool.shutdownNow();
        }
    }
}
