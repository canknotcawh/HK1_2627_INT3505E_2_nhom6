package com.soa.gr6.lms.controller.admin;

import com.soa.gr6.lms.dto.BookPreviewLogResponse;
import com.soa.gr6.lms.dto.BookPreviewAnalysisResponse;
import com.soa.gr6.lms.dto.PreviewPageSelection.Selection;
import com.soa.gr6.lms.service.BookPreviewService;
import com.soa.gr6.lms.service.imple.DevV6PreviewService;
import org.springframework.data.web.PagedModel;
import org.springframework.http.CacheControl;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import tools.jackson.databind.JsonNode;
import java.io.IOException;
import java.io.InputStream;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/admin/book-preview-logs")
public class AdminBookPreviewController {
    private final BookPreviewService previews;
    private final DevV6PreviewService v6;

    public AdminBookPreviewController(BookPreviewService previews, DevV6PreviewService v6) {
        this.previews = previews;
        this.v6 = v6;
    }

    @PostMapping(path = "/check-leak", consumes = {MediaType.IMAGE_PNG_VALUE, MediaType.IMAGE_JPEG_VALUE})
    public ResponseEntity<JsonNode> checkLeak(InputStream image, @RequestHeader("Content-Type") MediaType type)
            throws IOException {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(v6.checkLeak(type, image));
    }

    @GetMapping(value = "/leak-reference", produces = MediaType.IMAGE_PNG_VALUE)
    public ResponseEntity<byte[]> leakReference(@RequestParam("bookId") UUID bookId,
            @RequestParam("pdfVersion") String pdfVersion, @RequestParam("pageNumber") int pageNumber) throws IOException {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).contentType(MediaType.IMAGE_PNG)
                .body(v6.leakReference(new Selection(bookId, pdfVersion, pageNumber)));
    }

    @GetMapping
    public ResponseEntity<PagedModel<BookPreviewLogResponse>> list(
            @RequestParam(name = "page", defaultValue = "0") int page,
            @RequestParam(name = "q", required = false) String q,
            @RequestParam(name = "from", required = false) Instant from,
            @RequestParam(name = "to", required = false) Instant to,
            @RequestParam(name = "hasCanary", required = false) Boolean hasCanary) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore())
                .body(new PagedModel<>(previews.logs(page, q, from, to, hasCanary)));
    }

    @GetMapping("/by-canary")
    public ResponseEntity<List<BookPreviewLogResponse>> byCanary(@RequestParam("tokenId") UUID tokenId) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(previews.logsByCanary(tokenId));
    }

    @GetMapping("/lookup")
    public ResponseEntity<BookPreviewLogResponse> lookup(@RequestParam("fingerprint") String fingerprint) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(previews.lookup(fingerprint));
    }

    @PostMapping(path = "/lookup-image", consumes = MediaType.IMAGE_PNG_VALUE)
    public ResponseEntity<BookPreviewLogResponse> lookupImage(InputStream png) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(previews.lookupImage(png));
    }

    @PostMapping(path = "/analyze-image", consumes = {MediaType.IMAGE_PNG_VALUE, MediaType.IMAGE_JPEG_VALUE})
    public ResponseEntity<BookPreviewAnalysisResponse> analyzeImage(InputStream image,
            @RequestParam(name = "referenceFingerprint", required = false) String referenceFingerprint,
            @RequestParam(name = "referencePage", required = false) Integer referencePage) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore())
                .body(previews.analyzeImage(image, referenceFingerprint, referencePage));
    }

    @GetMapping(value = "/original-page", produces = MediaType.IMAGE_PNG_VALUE)
    public ResponseEntity<byte[]> originalPage(@RequestParam("fingerprint") String fingerprint,
            @RequestParam("pageNumber") int pageNumber) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).contentType(MediaType.IMAGE_PNG)
                .body(previews.originalPage(fingerprint, pageNumber));
    }
}
