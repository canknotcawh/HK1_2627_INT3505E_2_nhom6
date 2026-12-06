package com.soa.gr6.lms.controller.publicapi;

import com.soa.gr6.lms.dto.ComplaintStatusResponse;
import com.soa.gr6.lms.dto.ComplaintSubmission;
import com.soa.gr6.lms.exception.ApiException;
import com.soa.gr6.lms.exception.ErrorCode;
import com.soa.gr6.lms.service.ComplaintService;
import org.springframework.http.CacheControl;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.util.Map;
import java.util.UUID;
import java.util.regex.Pattern;

/** Gửi và tra cứu báo cáo rò rỉ (khiếu nại) của độc giả; ảnh bằng chứng gửi kèm dạng multipart. */
@RestController
@RequestMapping("/api/v1/public/complaints")
public class PublicComplaintController {

    private static final Pattern EMAIL = Pattern.compile("^[^@\\s]{1,64}@[^@\\s]{1,190}\\.[^@\\s]{2,}$");

    private final ComplaintService complaints;

    public PublicComplaintController(ComplaintService complaints) {
        this.complaints = complaints;
    }

    @PostMapping(consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ResponseEntity<Map<String, String>> submit(
            @RequestParam("email") String email,
            @RequestParam("fullName") String fullName,
            @RequestParam("reason") String reason,
            @RequestParam(name = "bookId", required = false) String bookId,
            @RequestParam(name = "sourceUrl", required = false) String sourceUrl,
            @RequestParam(name = "description", required = false) String description,
            @RequestParam("image") MultipartFile image) throws IOException {
        ComplaintSubmission.Reason parsedReason;
        UUID parsedBook = null;
        try {
            parsedReason = ComplaintSubmission.Reason.valueOf(reason);
            if (bookId != null && !bookId.isBlank()) {
                parsedBook = UUID.fromString(bookId.trim());
            }
        } catch (IllegalArgumentException e) {
            throw new ApiException(ErrorCode.VALIDATION_FAILED);
        }
        if (!EMAIL.matcher(email.trim()).matches() || email.length() > 255 || fullName.isBlank() || fullName.length() > 255
                || (sourceUrl != null && sourceUrl.length() > 500) || (description != null && description.length() > 2000)) {
            throw new ApiException(ErrorCode.VALIDATION_FAILED);
        }
        String code = complaints.submit(new ComplaintSubmission(email, fullName, parsedReason, parsedBook, sourceUrl,
                description, image.getBytes()));
        return ResponseEntity.status(201).body(Map.of("code", code));
    }

    /** Tra trạng thái theo mã; email phải khớp người gửi để người khác không đoán mã mà xem được. */
    @GetMapping("/{code}")
    public ResponseEntity<ComplaintStatusResponse> status(@PathVariable("code") String code,
                                                          @RequestParam("email") String email) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(complaints.status(code, email));
    }
}
