package com.soa.gr6.lms.dto;

import java.util.UUID;

public final class PreviewPageSelection {
    private PreviewPageSelection() {}

    public record Selection(UUID bookId, String pdfVersion, int pageNumber) {}
    public record PageOption(UUID bookId, String title, String pdfVersion, int pageNumber) {}
}
