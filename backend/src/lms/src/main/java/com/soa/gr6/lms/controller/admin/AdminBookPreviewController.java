package com.soa.gr6.lms.controller.admin;

import com.soa.gr6.lms.dto.BookPreviewLogResponse;
import com.soa.gr6.lms.dto.BookPreviewAnalysisResponse;
import com.soa.gr6.lms.service.BookPreviewService;
import org.springframework.data.web.PagedModel;
import org.springframework.http.CacheControl;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.io.InputStream;

@RestController
@RequestMapping("/api/v1/admin/book-preview-logs")
public class AdminBookPreviewController {
    private final BookPreviewService previews;

    public AdminBookPreviewController(BookPreviewService previews) {
        this.previews = previews;
    }

    @GetMapping
    public ResponseEntity<PagedModel<BookPreviewLogResponse>> list(@RequestParam(defaultValue = "0") int page) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(new PagedModel<>(previews.logs(page)));
    }

    @GetMapping("/lookup")
    public ResponseEntity<BookPreviewLogResponse> lookup(@RequestParam String fingerprint) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(previews.lookup(fingerprint));
    }

    @PostMapping(path = "/lookup-image", consumes = MediaType.IMAGE_PNG_VALUE)
    public ResponseEntity<BookPreviewLogResponse> lookupImage(InputStream png) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(previews.lookupImage(png));
    }

    @PostMapping(path = "/analyze-image", consumes = {MediaType.IMAGE_PNG_VALUE, MediaType.IMAGE_JPEG_VALUE})
    public ResponseEntity<BookPreviewAnalysisResponse> analyzeImage(InputStream image,
            @RequestParam(required = false) String referenceFingerprint, @RequestParam(required = false) Integer referencePage) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore())
                .body(previews.analyzeImage(image, referenceFingerprint, referencePage));
    }

    @GetMapping(value = "/original-page", produces = MediaType.IMAGE_PNG_VALUE)
    public ResponseEntity<byte[]> originalPage(@RequestParam String fingerprint, @RequestParam int pageNumber) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).contentType(MediaType.IMAGE_PNG)
                .body(previews.originalPage(fingerprint, pageNumber));
    }
}
