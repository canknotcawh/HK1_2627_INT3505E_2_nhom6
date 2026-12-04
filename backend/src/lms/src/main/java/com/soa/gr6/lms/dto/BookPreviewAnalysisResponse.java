package com.soa.gr6.lms.dto;

import com.fasterxml.jackson.annotation.JsonInclude;

import java.util.List;
import java.util.UUID;

public record BookPreviewAnalysisResponse(UUID analysisId, Status status, List<String> qrTokens,
                                          List<String> dwtTokens, List<Region> qrRegions, List<Region> dwtRegions,
                                          int dwtChecked, DwtStatus dwtStatus, BookPreviewLogResponse session, List<Distribution> distributions,
                                          Alignment alignment, Coverage coverage,
                                          @JsonInclude(JsonInclude.Include.NON_NULL) List<RawDwtSample> rawDwtSamples,
                                          EvidenceDiagnostics diagnostics) {
    public BookPreviewAnalysisResponse(UUID analysisId, Status status, List<String> qrTokens,
            List<String> dwtTokens, List<Region> qrRegions, List<Region> dwtRegions,
            int dwtChecked, DwtStatus dwtStatus, BookPreviewLogResponse session, List<Distribution> distributions,
            Alignment alignment, Coverage coverage) {
        this(analysisId, status, qrTokens, dwtTokens, qrRegions, dwtRegions, dwtChecked, dwtStatus, session,
                distributions, alignment, coverage, null, null);
    }

    public record EvidenceDiagnostics(int width, int height) {}

    public record RawDwtSample(String sampleId, String status, String plane, String bits) {}

    public enum Status { MATCH, QR_ONLY, DWT_ONLY, CONFLICT, NOT_DETECTED }

    public enum DwtStatus { CHECKED, NOT_CONFIGURED }

    public record Region(int x, int y, int width, int height, String fingerprint,
                         Integer pageNumber, Integer correctedCodewords, Cell cell, Box original, boolean upright) {
        public Region(int x, int y, int width, int height, String fingerprint, Integer pageNumber, Integer correctedCodewords) {
            this(x, y, width, height, fingerprint, pageNumber, correctedCodewords, null, null, false);
        }

        public Region withOriginal(Box box) {
            return new Region(x, y, width, height, fingerprint, pageNumber, correctedCodewords, cell, box, upright);
        }
    }

    public record Cell(int row, int column) {}

    public record Box(int x, int y, int width, int height) {
        public Box intersection(Box other) {
            int left = Math.max(x, other.x);
            int top = Math.max(y, other.y);
            int right = Math.min(x + width, other.x + other.width);
            int bottom = Math.min(y + height, other.y + other.height);
            return right > left && bottom > top ? new Box(left, top, right - left, bottom - top) : null;
        }

        public Box union(Box other) {
            int left = Math.min(x, other.x);
            int top = Math.min(y, other.y);
            return new Box(left, top, Math.max(x + width, other.x + other.width) - left,
                    Math.max(y + height, other.y + other.height) - top);
        }
    }

    public record Distribution(UUID id, UUID canonicalImageId, int pageNumber, String canonicalVersion,
                               String algorithmVersion, String configVersion, int width, int height) {}

    public record Alignment(int pageNumber, int x, int y) {}

    public record Coverage(int pageNumber, Box suspect, Box original) {}
}
