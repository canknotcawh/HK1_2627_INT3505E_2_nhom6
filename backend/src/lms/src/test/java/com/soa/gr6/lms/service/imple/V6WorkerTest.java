package com.soa.gr6.lms.service.imple;

import static org.junit.jupiter.api.Assertions.*;
import java.io.IOException;
import java.nio.file.Path;
import java.time.Duration;
import java.util.List;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Test;
import org.springframework.web.server.ResponseStatusException;
import tools.jackson.databind.json.JsonMapper;

class V6WorkerTest {
    @Test void boundsExplicitBudgetAtOneGiBAndFortyPercentOfContainer() {
        long mib = 1024L * 1024;
        assertEquals(512 * mib, V6Worker.configuredBudget(0, 2560 * mib));
        assertEquals(1024 * mib, V6Worker.configuredBudget(1024, 2560 * mib));
        assertEquals(1024 * mib, V6Worker.configuredBudget(2048, 2560 * mib));
        assertEquals(1024 * mib * 2 / 5, V6Worker.configuredBudget(1024, 1024 * mib));
        assertEquals(1024 * mib, V6Worker.configuredBudget(1024, Long.MAX_VALUE));
        assertThrows(IllegalStateException.class, () -> V6Worker.configuredBudget(0, Long.MAX_VALUE));
        assertThrows(IllegalStateException.class, () -> V6Worker.configuredBudget(-1, 2560 * mib));
    }

    private static Process start() throws IOException {
        return new ProcessBuilder(Path.of(System.getProperty("java.home"), "bin", "java").toString(),
                "-cp", System.getProperty("surefire.test.class.path", System.getProperty("java.class.path")),
                FakeWorker.class.getName()).start();
    }

    @Test void reusesWorkerAndRecoversAfterProtocolFailure() throws Exception {
        var starts = new AtomicInteger();
        try (var worker = new V6Worker(bytes -> { starts.incrementAndGet(); return start(); },
                512L << 20, p -> 0, Duration.ofSeconds(1))) {
            worker.execute(List.of("ok"), Duration.ofSeconds(10));
            worker.execute(List.of("ok"), Duration.ofSeconds(10));
            assertEquals(1, starts.get());
            assertThrows(IOException.class, () -> worker.execute(List.of("corrupt"), Duration.ofSeconds(10)));
            worker.execute(List.of("ok"), Duration.ofSeconds(10));
            assertEquals(2, starts.get());
        }
    }

    @Test void killsWorkerWhenBudgetIsExceeded() {
        try (var worker = new V6Worker(bytes -> start(), 1024, p -> 2048, Duration.ofSeconds(1))) {
            var error = assertThrows(ResponseStatusException.class,
                    () -> worker.execute(List.of("sleep"), Duration.ofSeconds(10)));
            assertEquals("DEV_V6_MEMORY_LIMIT", error.getReason());
        }
    }

    @Test void recoversAfterTimeoutAndRecyclesAtHighMemory() throws Exception {
        var starts = new AtomicInteger();
        var rss = new java.util.concurrent.atomic.AtomicLong();
        try (var worker = new V6Worker(bytes -> { starts.incrementAndGet(); return start(); },
                1024, p -> rss.get(), Duration.ofSeconds(1))) {
            assertEquals("DEV_V6_TIMEOUT", assertThrows(ResponseStatusException.class,
                    () -> worker.execute(List.of("sleep"), Duration.ofMillis(50))).getReason());
            worker.execute(List.of("ok"), Duration.ofSeconds(10));
            assertEquals(2, starts.get());
            rss.set(900);
            worker.execute(List.of("sleep"), Duration.ofSeconds(10));
            rss.set(0);
            worker.execute(List.of("ok"), Duration.ofSeconds(10));
            assertEquals(3, starts.get());
        }
    }

    @Test void retainsWorkerAfterTransientPeakBelowBudget() throws Exception {
        var starts = new AtomicInteger();
        var sampled = new CountDownLatch(1);
        var rss = new java.util.concurrent.atomic.AtomicLong(900);
        try (var pool = Executors.newVirtualThreadPerTaskExecutor();
             var worker = new V6Worker(bytes -> { starts.incrementAndGet(); return start(); },
                     1024, p -> { sampled.countDown(); return rss.get(); }, Duration.ofSeconds(1))) {
            var first = pool.submit(() -> { worker.execute(List.of("sleep"), Duration.ofSeconds(10)); return true; });
            assertTrue(sampled.await(5, TimeUnit.SECONDS));
            rss.set(0);
            assertTrue(first.get());
            worker.execute(List.of("ok"), Duration.ofSeconds(10));
            assertEquals(1, starts.get());
        }
    }

    @Test void rejectsFourthCallerAndTimesOutWaitingCallers() throws Exception {
        var running = new CountDownLatch(1);
        try (var pool = Executors.newVirtualThreadPerTaskExecutor();
             var worker = new V6Worker(bytes -> { var p = start(); running.countDown(); return p; },
                     512L << 20, p -> 0, Duration.ofSeconds(5))) {
            var first = pool.submit(() -> { worker.execute(List.of("sleep"), Duration.ofSeconds(10)); return true; });
            assertTrue(running.await(5, TimeUnit.SECONDS));
            var second = pool.submit(() -> { worker.execute(List.of("ok"), Duration.ofSeconds(10)); return true; });
            var third = pool.submit(() -> { worker.execute(List.of("ok"), Duration.ofSeconds(10)); return true; });
            // Observe admission rather than assuming the scheduler has started queued tasks.
            var field = V6Worker.class.getDeclaredField("admission"); field.setAccessible(true);
            var admission = (Semaphore) field.get(worker);
            long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(2);
            while (admission.availablePermits() != 0 && System.nanoTime() < deadline) Thread.sleep(5);
            assertEquals(0, admission.availablePermits());
            assertEquals("DEV_V6_BUSY", assertThrows(ResponseStatusException.class,
                    () -> worker.execute(List.of("ok"), Duration.ofSeconds(10))).getReason());
            assertTrue(first.get()); assertTrue(second.get()); assertTrue(third.get());
        }
        try (var pool = Executors.newVirtualThreadPerTaskExecutor();
             var worker = new V6Worker(bytes -> start(), 512L << 20, p -> 0, Duration.ofMillis(50))) {
            var first = pool.submit(() -> { worker.execute(List.of("sleep"), Duration.ofSeconds(10)); return true; });
            var field = V6Worker.class.getDeclaredField("execution"); field.setAccessible(true);
            while (((Semaphore) field.get(worker)).availablePermits() != 0) Thread.sleep(5);
            assertEquals("DEV_V6_QUEUE_TIMEOUT", assertThrows(ResponseStatusException.class,
                    () -> worker.execute(List.of("ok"), Duration.ofSeconds(10))).getReason());
            assertTrue(first.get());
        }
    }

    public static class FakeWorker {
        public static void main(String[] args) throws Exception {
            var json = JsonMapper.builder().build();
            var input = new java.io.BufferedReader(new java.io.InputStreamReader(System.in));
            for (String line; (line = input.readLine()) != null;) {
                var request = json.readTree(line);
                String command = request.path("args").get(0).asText();
                if (command.equals("sleep")) Thread.sleep(1500);
                if (command.equals("corrupt")) System.out.println("invalid-json");
                else System.out.println(json.writeValueAsString(java.util.Map.of("id", request.path("id").asText(), "ok", true)));
                System.out.flush();
            }
        }
    }
}
