package com.soa.gr6.lms.dto;

import java.util.List;
import java.util.UUID;

public record PreviewTraceResponse(Status status, String method, String algorithmVersion, String matchedSessionId,
                                   PageMatch pageMatch, Thresholds thresholds, List<Ranking> rankings,
                                   List<BookPreviewAnalysisResponse.Region> qrEvidence, List<String> reasonCodes) {
    public enum Status { MATCHED, INSUFFICIENT_EVIDENCE, PAGE_NOT_FOUND, AMBIGUOUS_PAGE, ALIGNMENT_FAILED }

    public record PageMatch(UUID bookId, String pdfVersion, int pageNumber, String matchingMethod,
                            Double medianError, Double inlierRatio, Double visibleFraction) {}

    public record Thresholds(double minimumZScore, double minimumZMargin, double maximumAdjustedPValue,
                             int nullSamples, int minimumBlocks, int minimumCoefficients,
                             int minimumBlockCoefficients, double maximumAlignmentError,
                             double minimumInlierRatio, double maximumBlockError) {}

    public record Ranking(UUID bookId, String configVersion, List<Candidate> candidates, Double top1Score,
                          Double top2Score, Double margin, int validBlocks, int validCoefficients,
                          List<String> branches, Validation validation, Double top1ZScore, Double top2ZScore,
                          Double zMargin, NullStatistics nullStatistics, String validationScope) {}

    public record Candidate(String sessionId, Double score, Double zScore, Double empiricalPValue,
                            Double normalPValue, Double adjustedPValue, Double logNormalPValue,
                            Double logAdjustedPValue) {}

    public record NullStatistics(Double mean, Double standardDeviation, int requestedSamples, int validSamples,
                                 double empiricalResolution, int hypotheses) {}

    public record Validation(boolean thresholdPassed, Boolean marginPassed, boolean evidencePassed,
                             boolean alignmentPassed, boolean issuancePassed, boolean adjustedPValuePassed,
                             boolean nullStatisticsPassed, boolean nullModelValidated,
                             boolean singleCandidateValidated, boolean tieFree, boolean comparableGroups) {}
}
