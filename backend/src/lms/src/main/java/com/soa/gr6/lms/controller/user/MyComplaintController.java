package com.soa.gr6.lms.controller.user;

import com.soa.gr6.lms.dto.MyComplaintResponse;
import com.soa.gr6.lms.security.AuthenticatedUser;
import com.soa.gr6.lms.service.ComplaintService;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Map;

/** Báo cáo rò rỉ của chính độc giả đang đăng nhập: xem kết quả ngay trong app thay vì chỉ qua email. */
@RestController
@RequestMapping("/api/v1/complaints/mine")
public class MyComplaintController {

    private final ComplaintService complaints;

    public MyComplaintController(ComplaintService complaints) {
        this.complaints = complaints;
    }

    @GetMapping
    public ResponseEntity<List<MyComplaintResponse>> list(@AuthenticationPrincipal AuthenticatedUser me) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(complaints.mine(me.id(), me.email()));
    }

    @GetMapping("/unread-count")
    public ResponseEntity<Map<String, Integer>> unread(@AuthenticationPrincipal AuthenticatedUser me) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore())
                .body(Map.of("count", complaints.unreadCount(me.id(), me.email())));
    }

    @PostMapping("/seen")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void seen(@AuthenticationPrincipal AuthenticatedUser me) {
        complaints.markSeen(me.id(), me.email());
    }
}
