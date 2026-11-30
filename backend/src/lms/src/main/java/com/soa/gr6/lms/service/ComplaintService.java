package com.soa.gr6.lms.service;

import com.soa.gr6.lms.dto.ComplaintRequest;
import com.soa.gr6.lms.dto.ComplaintResponse;
import com.soa.gr6.lms.dto.ComplaintUpdateRequest;
import com.soa.gr6.lms.domain.enums.ComplaintStatus;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.web.multipart.MultipartFile;

import java.util.List;
import java.util.UUID;

public interface ComplaintService {

    /** User gửi khiếu nại mới (kèm ảnh đính kèm tuỳ chọn). */
    ComplaintResponse submit(UUID userId, ComplaintRequest request, List<MultipartFile> attachments);

    /** Lấy chi tiết một khiếu nại (kiểm tra quyền sở hữu nếu không phải admin). */
    ComplaintResponse getById(UUID complaintId, UUID requesterId, boolean isAdmin);

    /** User xem danh sách khiếu nại của chính mình. */
    Page<ComplaintResponse> listMyComplaints(UUID userId, Pageable pageable);

    /** Admin xem toàn bộ khiếu nại, có thể lọc theo trạng thái. */
    Page<ComplaintResponse> listAll(ComplaintStatus status, Pageable pageable);

    /** Admin cập nhật trạng thái + ghi chú xử lý. */
    ComplaintResponse update(UUID complaintId, UUID adminId, ComplaintUpdateRequest request);

    /** Trả về nội dung file đính kèm để stream về client. */
    AttachmentData getAttachmentData(UUID attachmentId, UUID requesterId, boolean isAdmin);

    record AttachmentData(byte[] content, String contentType, String originalName) {}
}

