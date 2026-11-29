package com.soa.gr6.lms.dto;

import java.time.Instant;
import java.util.Map;
import java.util.UUID;

public record AnalysisJobResponse(UUID jobId, State state, String stage, Instant createdAt,
                                  Instant startedAt, Instant finishedAt, long elapsedMs, Long queueMs,
                                  Map<String, Long> timingsMs, String errorCode, String cause,
                                  PreviewTraceResponse result) {
    public enum State {
        QUEUED, RUNNING, SUCCEEDED, FAILED, TIMED_OUT, CANCELLED;

        public boolean terminal() {
            return this != QUEUED && this != RUNNING;
        }
    }

    public record Selection(UUID bookId, String pdfVersion, int pageNumber) {}
    public record PageOption(UUID bookId, String title, String pdfVersion, int pageNumber) {}
}
