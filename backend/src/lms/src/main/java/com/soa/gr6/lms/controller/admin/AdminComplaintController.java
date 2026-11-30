package com.soa.gr6.lms.controller.admin;

import com.soa.gr6.lms.domain.enums.ComplaintStatus;
import com.soa.gr6.lms.dto.ComplaintResponse;
import com.soa.gr6.lms.dto.ComplaintUpdateRequest;
import com.soa.gr6.lms.security.AuthenticatedUser;
import com.soa.gr6.lms.service.ComplaintService;
import jakarta.validation.Valid;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.web.PageableDefault;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.util.UUID;

@RestController
@RequestMapping("/api/v1/admin/complaints")
public class AdminComplaintController {

    private final ComplaintService complaintService;

    public AdminComplaintController(ComplaintService complaintService) {
        this.complaintService = complaintService;
    }

    /** Danh sách tất cả khiếu nại, lọc theo trạng thái. */
    @GetMapping
    public Page<ComplaintResponse> listAll(
            @RequestParam(required = false) ComplaintStatus status,
            @PageableDefault(size = 20, sort = "createdAt", direction = Sort.Direction.DESC) Pageable pageable) {
        return complaintService.listAll(status, pageable);
    }

    /** Chi tiết một khiếu nại. */
    @GetMapping("/{id}")
    public ComplaintResponse getOne(
            @AuthenticationPrincipal AuthenticatedUser principal,
            @PathVariable UUID id) {
        return complaintService.getById(id, principal.id(), true);
    }

    /** Cập nhật trạng thái + ghi chú xử lý. */
    @PatchMapping("/{id}")
    public ComplaintResponse update(
            @AuthenticationPrincipal AuthenticatedUser principal,
            @PathVariable UUID id,
            @Valid @RequestBody ComplaintUpdateRequest request) {
        return complaintService.update(id, principal.id(), request);
    }

    /** Admin tải ảnh đính kèm để xem / scan. */
    @GetMapping("/attachments/{attachmentId}")
    public ResponseEntity<byte[]> downloadAttachment(
            @AuthenticationPrincipal AuthenticatedUser principal,
            @PathVariable UUID attachmentId) {
        ComplaintService.AttachmentData data = complaintService.getAttachmentData(attachmentId, principal.id(), true);
        return ResponseEntity.ok()
                .contentType(MediaType.parseMediaType(data.contentType()))
                .header("Content-Disposition", "inline; filename=\"" + data.originalName() + "\"")
                .body(data.content());
    }
}

