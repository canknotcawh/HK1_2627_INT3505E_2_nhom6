package com.soa.gr6.lms.controller.admin;

import com.soa.gr6.lms.dto.LeakAnalysisRequest;
import com.soa.gr6.lms.dto.LeakInvestigationResponse;
import com.soa.gr6.lms.dto.WatermarkTraceResponse;
import com.soa.gr6.lms.service.WatermarkTraceService;
import com.soa.gr6.lms.security.AuthenticatedUser;
import com.soa.gr6.lms.service.LeakInvestigationService;
import com.soa.gr6.lms.service.LeakPredictionService;
import jakarta.validation.Valid;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.web.PagedModel;
import org.springframework.http.CacheControl;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.net.URI;
import java.util.UUID;

/** Proxy có xác thực tới ai-leak-predictor; ROLE_ADMIN do rule /api/v1/admin/** của SecurityConfig áp. */
@RestController
@RequestMapping("/api/v1/admin/leak-predictions")
public class AdminLeakPredictionController {

    static final int MAX_WATERMARK_IMAGE_BYTES = 10 * 1024 * 1024;
    static final String INVESTIGATIONS_PATH = "/api/v1/admin/leak-predictions/investigations/";
    private static final Logger log = LoggerFactory.getLogger(AdminLeakPredictionController.class);

    private final LeakPredictionService leakPredictionService;
    private final LeakInvestigationService investigations;
    private final WatermarkTraceService watermarks;

    public AdminLeakPredictionController(LeakPredictionService leakPredictionService,
                                         LeakInvestigationService investigations,
                                         WatermarkTraceService watermarks) {
        this.leakPredictionService = leakPredictionService;
        this.investigations = investigations;
        this.watermarks = watermarks;
    }

    /** Đọc chữ watermark trên ảnh rò bằng AI rồi tìm canary token khớp; dùng khi ảnh không có QR hay trang để dò. */
    @PostMapping(value = "/read-watermark", consumes = {MediaType.IMAGE_PNG_VALUE, MediaType.IMAGE_JPEG_VALUE, "image/webp"})
    public ResponseEntity<WatermarkTraceResponse> readWatermark(
            @RequestBody byte[] image, @RequestHeader("Content-Type") MediaType type,
            @AuthenticationPrincipal AuthenticatedUser admin) {
        if (image.length == 0 || image.length > MAX_WATERMARK_IMAGE_BYTES) {
            throw new com.soa.gr6.lms.exception.ApiException(com.soa.gr6.lms.exception.ErrorCode.VALIDATION_FAILED);
        }
        return ResponseEntity.ok().cacheControl(CacheControl.noStore())
                .body(watermarks.trace(image, type, admin == null ? null : admin.id()));
    }

    /**
     * Trả nguyên JSON của AI; lần chạy được lưu vào lịch sử và {@code Location} trỏ tới bản đã lưu.
     * Lưu lịch sử thất bại không làm hỏng kết quả đã tốn một lượt Gemini: chỉ ghi log và bỏ {@code Location}
     */
    @PostMapping(value = "/analyze", produces = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<String> analyze(@Valid @RequestBody(required = false) LeakAnalysisRequest request,
                                          @AuthenticationPrincipal AuthenticatedUser admin) {
        UUID adminId = admin == null ? null : admin.id();
        String body = leakPredictionService.analyze(request, adminId);
        ResponseEntity.BodyBuilder response = ResponseEntity.ok().contentType(MediaType.APPLICATION_JSON);
        try {
            UUID id = investigations.record(adminId, request == null ? null : request.directMatchTokenId(), body);
            response.location(URI.create(INVESTIGATIONS_PATH + id));
        } catch (RuntimeException e) {
            log.error("Could not save leak investigation for admin {}", adminId, e);
        }
        return response.body(body);
    }

    @GetMapping("/investigations")
    public ResponseEntity<PagedModel<LeakInvestigationResponse>> investigations(
            @RequestParam(name = "page", defaultValue = "0") int page,
            @RequestParam(name = "bookId", required = false) UUID bookId) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore())
                .body(new PagedModel<>(investigations.list(page, bookId)));
    }

    @GetMapping("/investigations/{id}")
    public ResponseEntity<LeakInvestigationResponse> investigation(@PathVariable("id") UUID id) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(investigations.get(id));
    }
}
