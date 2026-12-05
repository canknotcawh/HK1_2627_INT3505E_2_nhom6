package com.soa.gr6.lms.controller.publicapi;

import com.soa.gr6.lms.dto.ComplaintRequest;
import com.soa.gr6.lms.dto.ComplaintStatusResponse;
import com.soa.gr6.lms.service.ComplaintService;
import jakarta.validation.Valid;
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

/** Gửi và tra cứu khiếu nại không cần đăng nhập (người bị tạm khóa không đăng nhập được). */
@RestController
@RequestMapping("/api/v1/public/complaints")
public class PublicComplaintController {

    private final ComplaintService complaints;

    public PublicComplaintController(ComplaintService complaints) {
        this.complaints = complaints;
    }

    @PostMapping
    public ResponseEntity<Map<String, String>> submit(@Valid @RequestBody ComplaintRequest request) {
        return ResponseEntity.status(201).body(Map.of("code", complaints.submit(request)));
    }

    @GetMapping("/status")
    public ResponseEntity<ComplaintStatusResponse> status(@RequestParam("code") String code,
                                                          @RequestParam("email") String email) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(complaints.status(code, email));
    }
}
