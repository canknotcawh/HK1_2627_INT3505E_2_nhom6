package com.soa.gr6.lms.dto;

import java.util.List;
import java.util.UUID;

public record PreviewTraceResponse(Status status, String method, String algorithmVersion, String matchedSessionId,
                                   PageMatch pageMatch, Thresholds thresholds, List<Ranking> rankings,
                                   List<BookPreviewAnalysisResponse.Region> qrEvidence, List<String> reasonCodes) {
    public enum Status { MATCHED, INSUFFICIENT_EVIDENCE }

    public record PageMatch(UUID bookId, String pdfVersion, int pageNumber, String matchingMethod,
                            Double medianError, Double inlierRatio, Double visibleFraction) {}

    public record Thresholds(double detection, double minimumMargin) {}

    public record Ranking(UUID bookId, String configVersion, List<Candidate> candidates, Double top1Score,
                          Double top2Score, Double margin, int validBlocks, int validCoefficients,
                          List<String> branches, Validation validation) {}

    public record Candidate(String sessionId, double score) {}

    public record Validation(boolean thresholdPassed, boolean marginPassed, boolean evidencePassed,
                             boolean alignmentPassed, boolean issuancePassed) {}
}
