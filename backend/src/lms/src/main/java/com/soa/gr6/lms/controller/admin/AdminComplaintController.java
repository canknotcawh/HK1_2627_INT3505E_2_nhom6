package com.soa.gr6.lms.controller.admin;

import com.soa.gr6.lms.dto.ComplaintResolveRequest;
import com.soa.gr6.lms.dto.ComplaintResponse;
import com.soa.gr6.lms.security.AuthenticatedUser;
import com.soa.gr6.lms.service.ComplaintService;
import jakarta.validation.Valid;
import org.springframework.data.web.PagedModel;
import org.springframework.http.CacheControl;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.UUID;

/** Xử lý khiếu nại; ROLE_ADMIN do rule /api/v1/admin/** của SecurityConfig áp. */
@RestController
@RequestMapping("/api/v1/admin/complaints")
public class AdminComplaintController {

    private final ComplaintService complaints;

    public AdminComplaintController(ComplaintService complaints) {
        this.complaints = complaints;
    }

    @GetMapping
    public ResponseEntity<PagedModel<ComplaintResponse>> list(
            @RequestParam(name = "page", defaultValue = "0") int page,
            @RequestParam(name = "status", required = false) String status) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(new PagedModel<>(complaints.list(page, status)));
    }

    @GetMapping("/{id}")
    public ComplaintResponse get(@PathVariable("id") UUID id) {
        return complaints.get(id);
    }

    /** Ảnh bằng chứng của độc giả; admin-web tải về để xem và đưa vào trang truy vết. */
    @GetMapping("/{id}/image")
    public ResponseEntity<byte[]> image(@PathVariable("id") UUID id) {
        ComplaintService.EvidenceImage image = complaints.image(id);
        return ResponseEntity.ok().cacheControl(CacheControl.noStore())
                .contentType(MediaType.parseMediaType(image.mimeType())).body(image.bytes());
    }

    /** Xử lý báo cáo đang PENDING: chuyển sang CONFIRMED hoặc DISMISSED và gửi phản hồi cho độc giả. */
    @PatchMapping("/{id}")
    public ComplaintResponse resolve(@PathVariable("id") UUID id, @AuthenticationPrincipal AuthenticatedUser admin,
                                     @Valid @RequestBody ComplaintResolveRequest request) {
        return complaints.resolve(id, admin == null ? null : admin.id(), request);
    }
}
