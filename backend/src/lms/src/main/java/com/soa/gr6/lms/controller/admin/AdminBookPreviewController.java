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
import org.springframework.web.bind.annotation.PathVariable;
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

/**
 * Phiên xem thử (preview) và các công cụ dò ảnh rò rỉ từ preview. Mỗi phiên xem thử được định danh bằng
 * fingerprint nhúng trong ảnh; ROLE_ADMIN do rule /api/v1/admin/** của SecurityConfig áp.
 */
@RestController
@RequestMapping("/api/v1/admin")
public class AdminBookPreviewController {
    private final BookPreviewService previews;
    private final DevV6PreviewService v6;

    public AdminBookPreviewController(BookPreviewService previews, DevV6PreviewService v6) {
        this.previews = previews;
        this.v6 = v6;
    }

    /** Dò một ảnh chụp màn hình với kho trang gốc V6 (mỗi lần dò là một lượt kiểm tra mới). */
    @PostMapping(path = "/v6-leak-checks", consumes = {MediaType.IMAGE_PNG_VALUE, MediaType.IMAGE_JPEG_VALUE})
    public ResponseEntity<JsonNode> checkLeak(InputStream image, @RequestHeader("Content-Type") MediaType type,
            @RequestParam(required = false) UUID bookId, @RequestParam(required = false) String pdfVersion,
            @RequestParam(required = false) Integer pageNumber)
            throws IOException {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(v6.checkLeak(type, image, bookId, pdfVersion, pageNumber));
    }

    /** Ảnh trang gốc của một phiên bản PDF, để đặt cạnh ảnh rò khi so sánh. */
    @GetMapping(value = "/books/{bookId}/pdf-versions/{pdfVersion}/pages/{pageNumber}", produces = MediaType.IMAGE_PNG_VALUE)
    public ResponseEntity<byte[]> leakReference(@PathVariable("bookId") UUID bookId,
            @PathVariable("pdfVersion") String pdfVersion, @PathVariable("pageNumber") int pageNumber) throws IOException {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).contentType(MediaType.IMAGE_PNG)
                .body(v6.leakReference(new Selection(bookId, pdfVersion, pageNumber)));
    }

    @GetMapping("/preview-sessions")
    public ResponseEntity<PagedModel<BookPreviewLogResponse>> list(
            @RequestParam(name = "page", defaultValue = "0") int page,
            @RequestParam(name = "q", required = false) String q,
            @RequestParam(name = "from", required = false) Instant from,
            @RequestParam(name = "to", required = false) Instant to,
            @RequestParam(name = "hasCanary", required = false) Boolean hasCanary) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore())
                .body(new PagedModel<>(previews.logs(page, q, from, to, hasCanary)));
    }

    @GetMapping("/canary-tokens/{tokenId}/preview-sessions")
    public ResponseEntity<List<BookPreviewLogResponse>> byCanary(@PathVariable("tokenId") UUID tokenId) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(previews.logsByCanary(tokenId));
    }

    @GetMapping("/preview-sessions/{fingerprint}")
    public ResponseEntity<BookPreviewLogResponse> lookup(@PathVariable("fingerprint") String fingerprint) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(previews.lookup(fingerprint));
    }

    /** Tìm phiên xem thử khớp với một ảnh PNG (đọc fingerprint nhúng trong ảnh). */
    @PostMapping(path = "/preview-session-matches", consumes = MediaType.IMAGE_PNG_VALUE)
    public ResponseEntity<BookPreviewLogResponse> lookupImage(InputStream png) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(previews.lookupImage(png));
    }

    /** Phân tích ảnh rò rỉ (không lưu lại): giải mã dấu vết và so với trang gốc nếu có tham chiếu. */
    @PostMapping(path = "/image-analyses", consumes = {MediaType.IMAGE_PNG_VALUE, MediaType.IMAGE_JPEG_VALUE})
    public ResponseEntity<BookPreviewAnalysisResponse> analyzeImage(InputStream image,
            @RequestParam(name = "referenceFingerprint", required = false) String referenceFingerprint,
            @RequestParam(name = "referencePage", required = false) Integer referencePage) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore())
                .body(previews.analyzeImage(image, referenceFingerprint, referencePage));
    }

    @GetMapping(value = "/preview-sessions/{fingerprint}/pages/{pageNumber}", produces = MediaType.IMAGE_PNG_VALUE)
    public ResponseEntity<byte[]> originalPage(@PathVariable("fingerprint") String fingerprint,
            @PathVariable("pageNumber") int pageNumber) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).contentType(MediaType.IMAGE_PNG)
                .body(previews.originalPage(fingerprint, pageNumber));
    }
}
