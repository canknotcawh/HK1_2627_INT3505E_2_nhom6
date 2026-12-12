package com.soa.gr6.lms.service.imple;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.Executors;
import java.util.concurrent.FutureTask;
import java.util.concurrent.Semaphore;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicLong;

import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;
import tools.jackson.databind.json.JsonMapper;

/** One resident process, two waiting commands, and a budget including its descendants. */
final class V6Worker implements AutoCloseable {
    interface Starter { Process start(long cacheBytes) throws IOException; }
    private static final JsonMapper JSON = JsonMapper.builder().build();
    private static final long MIB = 1024L * 1024;
    private static final org.slf4j.Logger log = org.slf4j.LoggerFactory.getLogger(V6Worker.class);
    private final Starter starter;
    private final long budget;
    private final java.util.function.ToLongFunction<Process> memory;
    private final Duration queueTimeout;
    private final Semaphore admission = new Semaphore(3, true);
    private final Semaphore execution = new Semaphore(1, true);
    private final java.util.concurrent.ScheduledExecutorService monitor = Executors.newSingleThreadScheduledExecutor(r -> {
        var t = new Thread(r, "v6-memory-monitor"); t.setDaemon(true); return t;
    });
    private volatile Process process;
    private volatile boolean closed;
    private volatile String failure;
    private java.io.BufferedReader responses;
    private java.io.BufferedWriter requests;
    private final AtomicLong peak = new AtomicLong();

    V6Worker(Starter starter, long budget) {
        this(starter, budget, V6Worker::treeRss, Duration.ofSeconds(60));
    }

    V6Worker(Starter starter, long budget, java.util.function.ToLongFunction<Process> memory, Duration queueTimeout) {
        this.starter = starter;
        this.budget = budget;
        this.memory = memory;
        this.queueTimeout = queueTimeout;
        monitor.scheduleAtFixedRate(this::checkMemory, 100, 100, TimeUnit.MILLISECONDS);
    }

    static long budget(long explicitMiB) {
        long container = Long.MAX_VALUE;
        for (String name : List.of("/sys/fs/cgroup/memory.max", "/sys/fs/cgroup/memory/memory.limit_in_bytes")) {
            try {
                long value = Long.parseLong(Files.readString(Path.of(name)).strip());
                if (value > 0 && value < (1L << 60)) container = Math.min(container, value);
            } catch (IOException | NumberFormatException ignored) { }
        }
        return configuredBudget(explicitMiB, container);
    }

    static long configuredBudget(long explicitMiB, long container) {
        if (explicitMiB < 0 || (container == Long.MAX_VALUE && explicitMiB == 0))
            throw new IllegalStateException("V6 needs a finite container limit or APP_V6_MEMORY_MIB");
        long cap = (explicitMiB > 0 ? 1024 : 512) * MIB;
        long fraction = container == Long.MAX_VALUE ? cap : (explicitMiB > 0 ? container * 2 / 5 : container / 4);
        long limit = Math.min(cap, fraction);
        return explicitMiB > 0 ? Math.min(limit, Math.multiplyExact(explicitMiB, MIB)) : limit;
    }

    void execute(List<String> args, Duration timeout) throws IOException {
        if (closed || !admission.tryAcquire()) throw unavailable("DEV_V6_BUSY");
        boolean acquired = false;
        long started = System.nanoTime();
        try {
            acquired = execution.tryAcquire(queueTimeout.toMillis(), TimeUnit.MILLISECONDS);
            if (!acquired) throw unavailable("DEV_V6_QUEUE_TIMEOUT");
            if (closed) throw unavailable("DEV_V6_WORKER_STOPPED");
            long queued = System.nanoTime();
            if (process == null || !process.isAlive()) {
                stopProcess();
                failure = null;
                peak.set(0);
                process = starter.start(Math.min(128 * MIB, budget / 4));
                responses = process.inputReader(java.nio.charset.StandardCharsets.UTF_8);
                requests = process.outputWriter(java.nio.charset.StandardCharsets.UTF_8);
            }
            String id = UUID.randomUUID().toString();
            requests.write(JSON.writeValueAsString(java.util.Map.of("id", id, "args", args)));
            requests.newLine(); requests.flush();
            var response = new FutureTask<String>(responses::readLine);
            Thread.startVirtualThread(response);
            String line;
            try { line = response.get(timeout.toMillis(), TimeUnit.MILLISECONDS); }
            catch (java.util.concurrent.TimeoutException error) {
                response.cancel(true);
                throw new ResponseStatusException(HttpStatus.GATEWAY_TIMEOUT, "DEV_V6_TIMEOUT", error);
            } catch (java.util.concurrent.ExecutionException error) {
                throw new IOException("V6 protocol read failed", error);
            }
            if (line == null) throw new IOException("V6 worker exited");
            tools.jackson.databind.JsonNode reply;
            try { reply = JSON.readTree(line); }
            catch (RuntimeException error) { throw new IOException("Invalid V6 protocol response", error); }
            if (reply == null || !id.equals(reply.path("id").asText()) || !reply.path("ok").asBoolean())
                throw new IOException("V6 worker rejected command");
            if (failure != null) throw unavailable(failure);
            long rss;
            try { rss = memory.applyAsLong(process); }
            catch (RuntimeException error) { throw unavailable("DEV_V6_MEMORY_MONITOR_UNAVAILABLE"); }
            if (rss >= budget) throw unavailable("DEV_V6_MEMORY_LIMIT");
            log.info("V6 request={} command={} queueMs={} workerMs={} cacheBytes={} cacheHits={} cacheMisses={} rssBytes={} peakRssBytes={} budgetBytes={}",
                    id, args.getFirst(), (queued-started)/1_000_000, reply.path("workerMs"),
                    reply.path("cacheBytes"), reply.path("cacheHits"), reply.path("cacheMisses"), rss, peak.get(), budget);
            if (acquired && failure != null) throw unavailable(failure);
            if (rss >= budget * 8 / 10) stopProcess();
        } catch (InterruptedException error) {
            Thread.currentThread().interrupt();
            if (acquired) stopProcess();
            throw new IOException("Interrupted waiting for V6", error);
        } catch (IOException | RuntimeException error) {
            if (acquired) stopProcess();
            if (acquired && failure != null) throw unavailable(failure);
            throw error;
        } finally {
            if (acquired) execution.release();
            admission.release();
        }
    }

    private void checkMemory() {
        var active = process;
        if (active == null || !active.isAlive()) return;
        try {
            long rss = memory.applyAsLong(active);
            peak.accumulateAndGet(rss, Math::max);
            if (rss >= budget) {
                failMemory(active, "DEV_V6_MEMORY_LIMIT");
            }
        } catch (RuntimeException error) {
            if (active.isAlive()) {
                failMemory(active, "DEV_V6_MEMORY_MONITOR_UNAVAILABLE");
            }
        }
    }

    private synchronized void failMemory(Process active, String reason) {
        if (process == active) {
            log.warn("V6 worker stopped reason={} peakRssBytes={} budgetBytes={}", reason, peak.get(), budget);
            failure = reason;
            stopProcess();
        }
    }

    private static long treeRss(Process process) {
        try {
            long total = rss(process.pid());
            for (var child : process.descendants().toList()) if (child.isAlive()) total += rss(child.pid());
            return total;
        } catch (IOException error) {
            throw new java.io.UncheckedIOException(error);
        }
    }

    private static long rss(long pid) throws IOException {
        for (String line : Files.readAllLines(Path.of("/proc/" + pid + "/status")))
            if (line.startsWith("VmRSS:")) return Long.parseLong(line.substring(6).strip().split("\\s+")[0]) * 1024;
        return 0; // A process exiting between enumeration and sampling has no resident pages.
    }

    private synchronized void stopProcess() {
        var active = process;
        process = null;
        if (active != null) {
            active.descendants().forEach(ProcessHandle::destroyForcibly);
            active.destroyForcibly();
            try { active.waitFor(2, TimeUnit.SECONDS); }
            catch (InterruptedException error) { Thread.currentThread().interrupt(); }
        }
    }

    private static ResponseStatusException unavailable(String reason) {
        return new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, reason);
    }

    @Override public void close() {
        closed = true;
        monitor.shutdownNow();
        stopProcess();
        execution.release(2); // Wake queued callers; they observe closed before touching the process.
    }
}
