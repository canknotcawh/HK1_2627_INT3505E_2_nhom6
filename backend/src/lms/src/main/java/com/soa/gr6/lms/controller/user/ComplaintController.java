package com.soa.gr6.lms.controller.user;

import com.soa.gr6.lms.dto.ComplaintRequest;
import com.soa.gr6.lms.dto.ComplaintResponse;
import com.soa.gr6.lms.security.AuthenticatedUser;
import com.soa.gr6.lms.service.ComplaintService;
import jakarta.validation.Valid;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.web.PageableDefault;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/complaints")
public class ComplaintController {

    private final ComplaintService complaintService;

    public ComplaintController(ComplaintService complaintService) {
        this.complaintService = complaintService;
    }

    /** Gửi khiếu nại mới (multipart: trường json + ảnh đính kèm). */
    @PostMapping(consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @ResponseStatus(HttpStatus.CREATED)
    public ComplaintResponse submit(
            @AuthenticationPrincipal AuthenticatedUser principal,
            @RequestPart("subject") String subject,
            @RequestPart("description") String description,
            @RequestPart(value = "attachments", required = false) List<MultipartFile> attachments) {
        ComplaintRequest request = new ComplaintRequest(subject, description);
        return complaintService.submit(principal.id(), request, attachments);
    }

    /** Lấy chi tiết một khiếu nại (chỉ chủ sở hữu xem được). */
    @GetMapping("/{id}")
    public ComplaintResponse getOne(
            @AuthenticationPrincipal AuthenticatedUser principal,
            @PathVariable UUID id) {
        return complaintService.getById(id, principal.id(), false);
    }

    /** Danh sách khiếu nại của chính tôi. */
    @GetMapping("/me")
    public Page<ComplaintResponse> listMine(
            @AuthenticationPrincipal AuthenticatedUser principal,
            @PageableDefault(size = 10, sort = "createdAt", direction = Sort.Direction.DESC) Pageable pageable) {
        return complaintService.listMyComplaints(principal.id(), pageable);
    }

    /** Tải ảnh đính kèm (chỉ chủ sở hữu). */
    @GetMapping("/attachments/{attachmentId}")
    public ResponseEntity<byte[]> downloadAttachment(
            @AuthenticationPrincipal AuthenticatedUser principal,
            @PathVariable UUID attachmentId) {
        ComplaintService.AttachmentData data = complaintService.getAttachmentData(attachmentId, principal.id(), false);
        return ResponseEntity.ok()
                .contentType(MediaType.parseMediaType(data.contentType()))
                .header("Content-Disposition", "inline; filename=\"" + data.originalName() + "\"")
                .body(data.content());
    }
}

