package com.soa.gr6.lms.controller.user;

import com.soa.gr6.lms.dto.MyComplaintResponse;
import com.soa.gr6.lms.exception.ApiException;
import com.soa.gr6.lms.exception.ErrorCode;
import com.soa.gr6.lms.security.AuthenticatedUser;
import com.soa.gr6.lms.service.ComplaintService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Map;

/** Báo cáo rò rỉ của chính độc giả đang đăng nhập: xem kết quả ngay trong app thay vì chỉ qua email. */
@RestController
@RequestMapping("/api/v1/users/me/complaints")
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

    /** Cập nhật hàng loạt: {@code {"unread": false}} đánh dấu đã xem kết quả của mọi báo cáo. */
    @PatchMapping
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void markAllSeen(@AuthenticationPrincipal AuthenticatedUser me,
                            @Valid @RequestBody MarkSeenRequest request) {
        if (request.unread()) {
            // Chỉ hỗ trợ đánh dấu đã xem; không có thao tác đánh dấu lại là chưa xem.
            throw new ApiException(ErrorCode.VALIDATION_FAILED);
        }
        complaints.markSeen(me.id(), me.email());
    }

    public record MarkSeenRequest(@NotNull Boolean unread) {
    }
}
