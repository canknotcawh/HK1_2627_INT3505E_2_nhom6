package com.soa.gr6.lms.service;

import com.soa.gr6.lms.dto.BookPreviewLogResponse;
import com.soa.gr6.lms.dto.BookPreviewAnalysisResponse;
import com.soa.gr6.lms.dto.BookPreviewSessionResponse;
import org.springframework.data.domain.Page;

import java.io.InputStream;
import java.util.UUID;

public interface BookPreviewService {
    boolean hasPdf(UUID bookId);

    BookPreviewSessionResponse start(UUID bookId, UUID userId);

    void recordEvent(UUID bookId, String token, String event, String reason);

    byte[] page(UUID bookId, int pageNumber, String token);

    Page<BookPreviewLogResponse> logs(int page);

    BookPreviewLogResponse lookup(String fingerprint);

    BookPreviewLogResponse lookupImage(InputStream png);

    BookPreviewAnalysisResponse analyzeImage(InputStream image, String referenceFingerprint, Integer referencePage);

    byte[] originalPage(String fingerprint, int pageNumber);
}
