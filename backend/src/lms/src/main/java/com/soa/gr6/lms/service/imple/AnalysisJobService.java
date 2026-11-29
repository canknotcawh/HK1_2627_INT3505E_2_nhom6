package com.soa.gr6.lms.service.imple;

import static com.soa.gr6.lms.dto.AnalysisJobResponse.State.*;

import com.soa.gr6.lms.dto.AnalysisJobResponse;
import com.soa.gr6.lms.dto.AnalysisJobResponse.PageOption;
import com.soa.gr6.lms.dto.AnalysisJobResponse.Selection;
import com.soa.gr6.lms.dto.AnalysisJobResponse.State;
import com.soa.gr6.lms.dto.PreviewTraceResponse;
import com.soa.gr6.lms.service.PageMatchingService;
import jakarta.annotation.PostConstruct;
import jakarta.annotation.PreDestroy;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;
import tools.jackson.databind.json.JsonMapper;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.attribute.PosixFilePermissions;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Duration;
import java.time.Instant;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;

@Service
public class AnalysisJobService {
    private static final Duration RETENTION = Duration.ofHours(24);
    private static final Duration QUEUE_TIMEOUT = Duration.ofMinutes(3);
    private static final int QUEUE_LIMIT = 4;
    private static final JsonMapper JSON = JsonMapper.builder().build();
    private final SpreadSpectrumDecoder decoder;
    private final PageMatchingService matching;
    private final Path directory;
    private final Map<UUID, Job> jobs = new HashMap<>();
    private final ScheduledExecutorService executor = Executors.newSingleThreadScheduledExecutor();
    private UUID running;
    private Thread runningThread;
    private long runningSince;
    private Instant cleanTerminalAfter = Instant.EPOCH;

    AnalysisJobService(SpreadSpectrumDecoder decoder, PageMatchingService matching,
            @Value("${app.book-preview.trace.job-directory}") String directory) {
        this.decoder = decoder;
        this.matching = matching;
        this.directory = Path.of(directory).toAbsolutePath().normalize();
    }

    @PostConstruct
    void recover() throws IOException {
        if (directory.getFileSystem().supportedFileAttributeViews().contains("posix")) {
            Files.createDirectories(directory, PosixFilePermissions.asFileAttribute(PosixFilePermissions.fromString("rwx------")));
        } else {
            Files.createDirectories(directory);
        }
        try (var paths = Files.list(directory)) {
            for (Path path : paths.toList()) {
                String name = path.getFileName().toString();
                if (!name.matches("[0-9a-f-]{36}\\.json")) continue;
                var job = JSON.readValue(path.toFile(), Job.class);
                if (!path.equals(path(job.view().jobId(), ".json"))) throw new IOException("Invalid job metadata path");
                jobs.put(job.view().jobId(), job);
                if (job.view().state() == RUNNING) {
                    cancelWorker(job.view().jobId());
                    complete(job, job.cancelRequested() ? CANCELLED : FAILED,
                            job.cancelRequested() ? "CANCELLED" : "PROCESSING_ERROR", "backend_restarted", null);
                }
            }
        }
        cleanup();
        try (var paths = Files.list(directory)) {
            for (Path path : paths.toList()) {
                String name = path.getFileName().toString();
                if (name.matches("analysis-.*\\.tmp") || name.matches("[0-9a-f-]{36}\\.image")
                        && !Files.isRegularFile(path.resolveSibling(name.replace(".image", ".json")))) {
                    Files.deleteIfExists(path);
                }
            }
        }
        executor.scheduleWithFixedDelay(this::tick, 0, 250, TimeUnit.MILLISECONDS);
    }

    @PreDestroy
    void stop() {
        executor.shutdownNow();
        UUID active;
        synchronized (this) {
            active = running;
        }
        if (active != null) cancelWorker(active);
    }

    public List<PageOption> options() {
        return decoder.analysisPages();
    }

    public AnalysisJobResponse create(UUID owner, UUID idempotencyKey, MediaType mediaType, InputStream input,
                                      UUID bookId, String version, Integer page) throws IOException {
        Selection selection = selection(bookId, version, page);
        byte[] image = BookPreviewImages.readEvidence(input);
        if (image.length == 0) throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_CONTENT, "INVALID_IMAGE");
        String hash = requestHash(mediaType, selection, image);
        synchronized (this) {
            for (Job job : jobs.values()) {
                if (owner.equals(job.owner()) && idempotencyKey.equals(job.key())) {
                    if (!hash.equals(job.requestHash())) {
                        throw new ResponseStatusException(HttpStatus.CONFLICT, "IDEMPOTENCY_CONFLICT");
                    }
                    return job.view();
                }
            }
            if (jobs.values().stream().filter(job -> job.view().state() == QUEUED).count() >= QUEUE_LIMIT) {
                throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "ANALYSIS_QUEUE_FULL");
            }
            UUID id = UUID.randomUUID();
            var view = new AnalysisJobResponse(id, QUEUED, "QUEUED", Instant.now(), null, null, 0, null,
                    Map.of(), null, null, null);
            atomicWrite(path(id, ".image"), image);
            try {
                save(new Job(owner, idempotencyKey, hash, mediaType.toString(), selection, false, view));
            } catch (IOException | RuntimeException error) {
                Files.deleteIfExists(path(id, ".image"));
                throw error;
            }
            return view;
        }
    }

    public AnalysisJobResponse get(UUID owner, UUID id) {
        AnalysisJobResponse view;
        synchronized (this) {
            view = owned(owner, id).view();
        }
        if (view.state().terminal()) return view;
        if (view.state() == QUEUED) {
            return new AnalysisJobResponse(id, QUEUED, view.stage(), view.createdAt(), null, null,
                    elapsed(view.createdAt(), Instant.now()), null, view.timingsMs(), null, null, null);
        }
        String stage = "PAGE_MATCHING".equals(view.stage()) ? matching.analysisStage(id) : null;
        synchronized (this) {
            AnalysisJobResponse latest = owned(owner, id).view();
            if (latest.state().terminal()) return latest;
            return new AnalysisJobResponse(id, latest.state(), "PAGE_MATCHING".equals(latest.stage()) && stage != null
                    ? stage : latest.stage(), latest.createdAt(), latest.startedAt(), null,
                    id.equals(running) ? TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - runningSince) : latest.elapsedMs(),
                    latest.queueMs(), latest.timingsMs(), null, null, null);
        }
    }

    public AnalysisJobResponse cancel(UUID owner, UUID id) throws IOException {
        synchronized (this) {
            Job job = owned(owner, id);
            if (job.view().state().terminal()) return job.view();
            if (job.view().state() == QUEUED) return complete(job, CANCELLED, "CANCELLED", "cancel_requested", null);
            save(new Job(job.owner(), job.key(), job.requestHash(), job.mediaType(), job.selection(), true, job.view()));
        }
        cancelWorker(id);
        synchronized (this) {
            if (id.equals(running) && runningThread != null) runningThread.interrupt();
            return owned(owner, id).view();
        }
    }

    private Job owned(UUID owner, UUID id) {
        Job job = jobs.get(id);
        if (job == null || !owner.equals(job.owner())) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "ANALYSIS_JOB_NOT_FOUND");
        }
        return job;
    }

    private void cancelWorker(UUID id) {
        try {
            matching.cancelAnalysis(id);
        } catch (ResponseStatusException error) {
            LoggerFactory.getLogger(getClass()).atWarn().addKeyValue("analysisId", id)
                    .log("Worker cancellation acknowledgement unavailable");
        }
    }

    private void tick() {
        try {
            Job selected;
            synchronized (this) {
                cleanup();
                selected = jobs.values().stream().filter(job -> job.view().state() == QUEUED)
                        .min(Comparator.comparing(job -> job.view().createdAt())).orElse(null);
                if (selected == null) return;
                var view = selected.view();
                var started = Instant.now();
                selected = selected.withView(new AnalysisJobResponse(view.jobId(), RUNNING, "IMAGE_DECODE",
                        view.createdAt(), started, null, 0, elapsed(view.createdAt(), started), Map.of(), null, null, null));
                save(selected);
                running = view.jobId();
                runningThread = Thread.currentThread();
                runningSince = System.nanoTime();
            }
            run(selected);
        } catch (IOException | RuntimeException error) {
            LoggerFactory.getLogger(getClass()).atError().addKeyValue("errorType", error.getClass().getSimpleName())
                    .log("Analysis job storage or scheduler failure");
        }
    }

    private void run(Job job) throws IOException {
        UUID id = job.view().jobId();
        PreviewTraceResponse result = null;
        State state = FAILED;
        String code = "PROCESSING_ERROR", cause = null, workerStage = null;
        try (var input = Files.newInputStream(path(id, ".image"))) {
            result = decoder.analyze(MediaType.parseMediaType(job.mediaType()), input, job.selection(), id,
                    (stage, timings) -> progress(id, stage, timings));
            state = SUCCEEDED;
            code = null;
        } catch (PageMatchingService.WorkerTimeout error) {
            state = TIMED_OUT;
            code = "TIMEOUT";
            cause = error.getReason();
            workerStage = error.stage();
        } catch (ResponseStatusException error) {
            cause = error.getReason();
            if (error.getStatusCode() == HttpStatus.GATEWAY_TIMEOUT) {
                state = TIMED_OUT;
                code = "TIMEOUT";
            } else if ("INVALID_PAGE_SELECTION".equals(cause)) {
                code = cause;
            } else if (error.getStatusCode() == HttpStatus.UNPROCESSABLE_CONTENT) {
                code = "INVALID_IMAGE";
            }
        } catch (IOException | RuntimeException error) {
            cause = error.getClass().getSimpleName();
        }
        Thread.interrupted();
        synchronized (this) {
            try {
                Job latest = jobs.get(id);
                if (latest.cancelRequested()) {
                    complete(latest, CANCELLED, "CANCELLED", "cancel_requested", null);
                } else {
                    if (workerStage != null) latest = latest.withView(withStage(latest.view(), workerStage, latest.view().timingsMs()));
                    complete(latest, state, code, cause, result);
                }
            } finally {
                running = null;
                runningThread = null;
                Thread.interrupted();
            }
        }
    }

    private synchronized void progress(UUID id, String stage, Map<String, Long> timing) {
        Job job = jobs.get(id);
        jobs.put(id, job.withView(withStage(job.view(), stage, timing)));
    }

    private static AnalysisJobResponse withStage(AnalysisJobResponse view, String stage, Map<String, Long> timings) {
        return new AnalysisJobResponse(view.jobId(), view.state(), stage, view.createdAt(), view.startedAt(),
                view.finishedAt(), view.elapsedMs(), view.queueMs(), timings, view.errorCode(), view.cause(), view.result());
    }

    private AnalysisJobResponse complete(Job job, State state, String code, String cause,
                                         PreviewTraceResponse result) throws IOException {
        var view = job.view();
        var now = Instant.now();
        var terminal = new AnalysisJobResponse(view.jobId(), state, view.stage(), view.createdAt(), view.startedAt(),
                now, view.timingsMs().getOrDefault("TOTAL", elapsed(view.startedAt(), now)), view.queueMs(),
                view.timingsMs(), code, cause, result);
        save(job.withView(terminal));
        LoggerFactory.getLogger(getClass()).atInfo().addKeyValue("analysisId", view.jobId())
                .addKeyValue("stage", view.stage()).addKeyValue("state", state).addKeyValue("cause", cause)
                .addKeyValue("elapsedMs", terminal.elapsedMs()).addKeyValue("queueMs", terminal.queueMs())
                .log("Analysis job finished");
        Files.deleteIfExists(path(view.jobId(), ".image"));
        return terminal;
    }

    private void cleanup() throws IOException {
        Instant now = Instant.now();
        boolean cleanTerminal = !now.isBefore(cleanTerminalAfter);
        for (Job job : List.copyOf(jobs.values())) {
            var view = job.view();
            if (view.state() == RUNNING && !view.jobId().equals(running)) {
                complete(job, FAILED, "PROCESSING_ERROR", "job_state_write_failed", null);
            }
            if (view.state() == QUEUED && !now.isBefore(view.createdAt().plus(QUEUE_TIMEOUT))) {
                complete(job, TIMED_OUT, "TIMEOUT", "queue_deadline", null);
            }
            if (cleanTerminal && view.state().terminal()) {
                Files.deleteIfExists(path(view.jobId(), ".image"));
                if (!now.isBefore(view.finishedAt().plus(RETENTION))) {
                    Files.deleteIfExists(path(view.jobId(), ".json"));
                    jobs.remove(view.jobId());
                }
            }
        }
        if (cleanTerminal) cleanTerminalAfter = now.plusSeconds(60);
    }

    private void save(Job job) throws IOException {
        UUID id = job.view().jobId();
        atomicWrite(path(id, ".json"), JSON.writeValueAsBytes(job));
        jobs.put(id, job);
    }

    private Path path(UUID id, String suffix) {
        return directory.resolve(id + suffix);
    }

    private void atomicWrite(Path target, byte[] data) throws IOException {
        Path temporary = Files.createTempFile(directory, "analysis-", ".tmp");
        try {
            Files.write(temporary, data);
            Files.move(temporary, target, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
        } finally {
            Files.deleteIfExists(temporary);
        }
    }

    private static Selection selection(UUID bookId, String version, Integer page) {
        if (bookId == null && version == null && page == null) return null;
        if (bookId == null || version == null || !version.matches("[0-9a-f]{64}") || page == null || page < 1) {
            throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_CONTENT, "INVALID_PAGE_SELECTION");
        }
        return new Selection(bookId, version, page);
    }

    private static String requestHash(MediaType type, Selection selection, byte[] image) {
        try {
            var digest = MessageDigest.getInstance("SHA-256");
            digest.update((type + "\n" + selection + "\n").getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(digest.digest(image));
        } catch (NoSuchAlgorithmException error) {
            throw new IllegalStateException(error);
        }
    }

    private static long elapsed(Instant start, Instant end) {
        return start == null ? 0 : Math.max(0, Duration.between(start, end).toMillis());
    }

    private record Job(UUID owner, UUID key, String requestHash, String mediaType, Selection selection,
                       boolean cancelRequested, AnalysisJobResponse view) {
        private Job withView(AnalysisJobResponse response) {
            return new Job(owner, key, requestHash, mediaType, selection, cancelRequested, response);
        }
    }
}
