package com.soa.gr6.lms.service.imple;

import com.soa.gr6.lms.domain.Complaint;
import com.soa.gr6.lms.domain.ComplaintAttachment;
import com.soa.gr6.lms.domain.User;
import com.soa.gr6.lms.domain.enums.ComplaintStatus;
import com.soa.gr6.lms.dto.ComplaintRequest;
import com.soa.gr6.lms.dto.ComplaintResponse;
import com.soa.gr6.lms.dto.ComplaintUpdateRequest;
import com.soa.gr6.lms.repository.ComplaintAttachmentRepository;
import com.soa.gr6.lms.repository.ComplaintRepository;
import com.soa.gr6.lms.repository.UserRepository;
import com.soa.gr6.lms.service.ComplaintService;
import com.soa.gr6.lms.storage.StorageService;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;

import java.io.IOException;
import java.time.Instant;
import java.util.List;
import java.util.Set;
import java.util.UUID;

@Service
@Transactional
public class ComplaintServiceImpl implements ComplaintService {

    private static final long MAX_IMAGE_SIZE = 10 * 1024 * 1024L; // 10 MB
    private static final int MAX_ATTACHMENTS = 5;
    private static final Set<String> ALLOWED_IMAGE_TYPES = Set.of(
            "image/jpeg", "image/png", "image/gif", "image/webp", "image/bmp"
    );

    private final ComplaintRepository complaintRepository;
    private final ComplaintAttachmentRepository attachmentRepository;
    private final UserRepository userRepository;
    private final StorageService storageService;

    public ComplaintServiceImpl(
            ComplaintRepository complaintRepository,
            ComplaintAttachmentRepository attachmentRepository,
            UserRepository userRepository,
            StorageService storageService) {
        this.complaintRepository = complaintRepository;
        this.attachmentRepository = attachmentRepository;
        this.userRepository = userRepository;
        this.storageService = storageService;
    }

    @Override
    public ComplaintResponse submit(UUID userId, ComplaintRequest request, List<MultipartFile> attachments) {
        User user = userRepository.findById(userId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "User not found"));

        if (attachments != null && attachments.size() > MAX_ATTACHMENTS) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "Chỉ được đính kèm tối đa " + MAX_ATTACHMENTS + " ảnh");
        }

        Complaint complaint = new Complaint();
        complaint.setUser(user);
        complaint.setUserEmail(user.getEmail());
        complaint.setSubject(request.subject());
        complaint.setDescription(request.description());
        complaint.setStatus(ComplaintStatus.PENDING);
        complaintRepository.save(complaint);

        if (attachments != null) {
            for (MultipartFile file : attachments) {
                if (file.isEmpty()) continue;
                validateImage(file);
                String key = "complaints/" + complaint.getId() + "/" + UUID.randomUUID() + "_" + sanitizeName(file.getOriginalFilename());
                try {
                    storageService.store(key, file.getBytes());
                } catch (IOException e) {
                    throw new ResponseStatusException(HttpStatus.INTERNAL_SERVER_ERROR, "Không thể lưu ảnh đính kèm");
                }

                ComplaintAttachment attachment = new ComplaintAttachment();
                attachment.setComplaint(complaint);
                attachment.setOriginalName(file.getOriginalFilename() != null ? file.getOriginalFilename() : "image");
                attachment.setStorageKey(key);
                attachment.setContentType(file.getContentType() != null ? file.getContentType() : "application/octet-stream");
                attachment.setFileSize(file.getSize());
                attachmentRepository.save(attachment);
                complaint.getAttachments().add(attachment);
            }
        }

        return toResponse(complaint);
    }

    @Override
    @Transactional(readOnly = true)
    public ComplaintResponse getById(UUID complaintId, UUID requesterId, boolean isAdmin) {
        Complaint complaint = complaintRepository.findById(complaintId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Khiếu nại không tồn tại"));
        if (!isAdmin && !complaint.getUser().getId().equals(requesterId)) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Không có quyền truy cập");
        }
        return toResponse(complaint);
    }

    @Override
    @Transactional(readOnly = true)
    public Page<ComplaintResponse> listMyComplaints(UUID userId, Pageable pageable) {
        return complaintRepository.findByUser_IdOrderByCreatedAtDesc(userId, pageable)
                .map(this::toResponse);
    }

    @Override
    @Transactional(readOnly = true)
    public Page<ComplaintResponse> listAll(ComplaintStatus status, Pageable pageable) {
        return complaintRepository.findAllByStatus(status, pageable)
                .map(this::toResponse);
    }

    @Override
    public ComplaintResponse update(UUID complaintId, UUID adminId, ComplaintUpdateRequest request) {
        Complaint complaint = complaintRepository.findById(complaintId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Khiếu nại không tồn tại"));
        User admin = userRepository.findById(adminId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Admin not found"));

        complaint.setStatus(request.status());
        if (request.adminNote() != null) {
            complaint.setAdminNote(request.adminNote());
        }
        if (request.status() != ComplaintStatus.PENDING) {
            complaint.setHandledBy(admin);
            complaint.setHandledAt(Instant.now());
        }
        return toResponse(complaintRepository.save(complaint));
    }

    @Override
    @Transactional(readOnly = true)
    public AttachmentData getAttachmentData(UUID attachmentId, UUID requesterId, boolean isAdmin) {
        ComplaintAttachment att = attachmentRepository.findById(attachmentId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Ảnh đính kèm không tồn tại"));
        if (!isAdmin && !att.getComplaint().getUser().getId().equals(requesterId)) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Không có quyền truy cập");
        }
        try {
            byte[] content = storageService.open(att.getStorageKey()).readAllBytes();
            return new AttachmentData(content, att.getContentType(), att.getOriginalName());
        } catch (IOException e) {
            throw new ResponseStatusException(HttpStatus.INTERNAL_SERVER_ERROR, "Không thể đọc file");
        }
    }

    // ── helpers ──────────────────────────────────────────────────────────────

    private void validateImage(MultipartFile file) {
        String ct = file.getContentType();
        if (ct == null || !ALLOWED_IMAGE_TYPES.contains(ct)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "Chỉ chấp nhận ảnh (JPEG, PNG, GIF, WebP, BMP)");
        }
        if (file.getSize() > MAX_IMAGE_SIZE) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "Mỗi ảnh không được vượt quá 10 MB");
        }
    }

    private String sanitizeName(String name) {
        if (name == null) return "file";
        return name.replaceAll("[^a-zA-Z0-9._\\-]", "_");
    }

    private ComplaintResponse toResponse(Complaint c) {
        List<ComplaintResponse.AttachmentInfo> attachInfos = c.getAttachments().stream()
                .map(a -> new ComplaintResponse.AttachmentInfo(
                        a.getId(), a.getOriginalName(), a.getContentType(),
                        a.getFileSize(), a.getCreatedAt()))
                .toList();

        return new ComplaintResponse(
                c.getId(),
                c.getUser().getId(),
                c.getUserEmail(),
                c.getUser().getFullName(),
                c.getSubject(),
                c.getDescription(),
                c.getStatus(),
                c.getAdminNote(),
                c.getHandledBy() != null ? c.getHandledBy().getId() : null,
                c.getHandledBy() != null ? c.getHandledBy().getEmail() : null,
                c.getHandledAt(),
                c.getCreatedAt(),
                c.getUpdatedAt(),
                attachInfos
        );
    }
}

