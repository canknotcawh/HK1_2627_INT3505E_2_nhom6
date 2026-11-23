package com.soa.gr6.lms.dto;

import java.util.List;
import java.util.UUID;

public record BookPreviewAnalysisResponse(UUID analysisId, Status status, List<String> qrTokens,
                                          List<String> dwtTokens, List<Region> qrRegions, List<Region> dwtRegions,
                                          int dwtChecked, DwtStatus dwtStatus, BookPreviewLogResponse session, List<Distribution> distributions,
                                          Alignment alignment) {
    public enum Status { MATCH, QR_ONLY, DWT_ONLY, CONFLICT, NOT_DETECTED }

    public enum DwtStatus { CHECKED, SKIPPED_QR_MATCH, NOT_CONFIGURED }

    public record Region(int x, int y, int width, int height, String fingerprint,
                         Integer pageNumber, Integer correctedCodewords) {}

    public record Distribution(UUID id, UUID canonicalImageId, int pageNumber, String canonicalVersion,
                               String algorithmVersion, String configVersion) {}

    public record Alignment(int pageNumber, int x, int y) {}
}
