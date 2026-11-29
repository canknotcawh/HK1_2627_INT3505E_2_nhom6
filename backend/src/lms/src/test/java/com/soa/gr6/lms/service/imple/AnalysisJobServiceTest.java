package com.soa.gr6.lms.service.imple;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;

import com.soa.gr6.lms.dto.AnalysisJobResponse;
import com.soa.gr6.lms.dto.AnalysisJobResponse.State;
import com.soa.gr6.lms.dto.PreviewTraceResponse;
import com.soa.gr6.lms.service.PageMatchingService;
import java.io.ByteArrayInputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.web.server.ResponseStatusException;

class AnalysisJobServiceTest {
    @TempDir Path directory;
    private final UUID owner = UUID.randomUUID();
    private final PageMatchingService matching = mock(PageMatchingService.class);
    private final SpreadSpectrumDecoder decoder = mock(SpreadSpectrumDecoder.class);

    @Test
    void enforcesOwnershipQueueLimitAndIdempotency() throws Exception {
        var service = new AnalysisJobService(decoder, matching, directory.toString());
        try {
            UUID key = UUID.randomUUID();
            var first = create(service, key, 1);
            assertThat(create(service, key, 1).jobId()).isEqualTo(first.jobId());
            assertThatThrownBy(() -> create(service, key, 2)).isInstanceOfSatisfying(
                    ResponseStatusException.class, error -> assertThat(error.getStatusCode()).isEqualTo(HttpStatus.CONFLICT));
            assertThatThrownBy(() -> service.get(UUID.randomUUID(), first.jobId())).isInstanceOfSatisfying(
                    ResponseStatusException.class, error -> assertThat(error.getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND));
            for (int i = 0; i < 3; i++) create(service, UUID.randomUUID(), 1);
            assertThatThrownBy(() -> create(service, UUID.randomUUID(), 1)).isInstanceOfSatisfying(
                    ResponseStatusException.class, error -> assertThat(error.getReason()).isEqualTo("ANALYSIS_QUEUE_FULL"));
            assertThat(service.cancel(owner, first.jobId()).state()).isEqualTo(State.CANCELLED);
            assertThat(Files.exists(directory.resolve(first.jobId() + ".image"))).isFalse();
            assertThat(create(service, UUID.randomUUID(), 1).state()).isEqualTo(State.QUEUED);
        } finally {
            service.stop();
        }
    }

    @Test
    void recoversQueuedJobAndPersistsAnInsufficientResult() throws Exception {
        var service = new AnalysisJobService(decoder, matching, directory.toString());
        var job = create(service, UUID.randomUUID(), 1);
        service.stop();
        var expected = new PreviewTraceResponse(PreviewTraceResponse.Status.INSUFFICIENT_EVIDENCE, "QR", "test",
                null, null, null, List.of(), List.of(), List.of());
        doAnswer(ignored -> expected).when(decoder).analyze(any(), any(), isNull(), any(), any());
        var restart = new AnalysisJobService(decoder, matching, directory.toString());
        try {
            restart.recover();
            var result = terminal(restart, job.jobId());
            assertThat(result.state()).isEqualTo(State.SUCCEEDED);
            assertThat(result.result()).isEqualTo(expected);
            assertThat(result.queueMs()).isNotNull();
            assertThat(Files.exists(directory.resolve(job.jobId() + ".image"))).isFalse();
        } finally {
            restart.stop();
        }
    }

    @Test
    void stopsRunningAnalysisBeforeMarkingCancelled() throws Exception {
        var entered = new CountDownLatch(1);
        var stopped = new CountDownLatch(1);
        doAnswer(ignored -> {
            entered.countDown();
            try {
                new CountDownLatch(1).await(10, TimeUnit.SECONDS);
            } catch (InterruptedException error) {
                Thread.currentThread().interrupt();
                throw new java.io.InterruptedIOException("Test cancellation");
            } finally {
                stopped.countDown();
            }
            return null;
        }).when(decoder).analyze(any(), any(), isNull(), any(), any());
        var service = new AnalysisJobService(decoder, matching, directory.toString());
        try {
            service.recover();
            var job = create(service, UUID.randomUUID(), 1);
            assertThat(entered.await(4, TimeUnit.SECONDS)).isTrue();
            service.cancel(owner, job.jobId());
            assertThat(terminal(service, job.jobId()).state()).isEqualTo(State.CANCELLED);
            assertThat(stopped.getCount()).isZero();
        } finally {
            service.stop();
        }
    }

    @Test
    void recoversAnInterruptedRunningJobWithoutRetryingItsImage() throws Exception {
        var service = new AnalysisJobService(decoder, matching, directory.toString());
        var job = create(service, UUID.randomUUID(), 1);
        service.stop();
        var metadata = directory.resolve(job.jobId() + ".json");
        Files.writeString(metadata, Files.readString(metadata).replace("\"state\":\"QUEUED\"", "\"state\":\"RUNNING\""));
        var restart = new AnalysisJobService(decoder, matching, directory.toString());
        try {
            restart.recover();
            var result = restart.get(owner, job.jobId());
            assertThat(result.state()).isEqualTo(State.FAILED);
            assertThat(result.cause()).isEqualTo("backend_restarted");
            assertThat(Files.exists(directory.resolve(job.jobId() + ".image"))).isFalse();
            verify(matching).cancelAnalysis(job.jobId());
        } finally {
            restart.stop();
        }
    }

    private AnalysisJobResponse create(AnalysisJobService service, UUID key, int value) throws Exception {
        return service.create(owner, key, MediaType.IMAGE_PNG,
                new ByteArrayInputStream(new byte[]{(byte) value}), null, null, null);
    }

    private AnalysisJobResponse terminal(AnalysisJobService service, UUID jobId) throws InterruptedException {
        long deadline = System.nanoTime() + Duration.ofSeconds(4).toNanos();
        AnalysisJobResponse view;
        do {
            view = service.get(owner, jobId);
            if (view.state().terminal()) return view;
            Thread.sleep(30);
        } while (System.nanoTime() < deadline);
        throw new AssertionError("Job did not finish: " + view.state());
    }
}
