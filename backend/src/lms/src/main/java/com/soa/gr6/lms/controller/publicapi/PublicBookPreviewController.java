package com.soa.gr6.lms.controller.publicapi;

import com.soa.gr6.lms.dto.BookPreviewSessionResponse;
import com.soa.gr6.lms.exception.ApiException;
import com.soa.gr6.lms.exception.ErrorCode;
import com.soa.gr6.lms.security.AuthenticatedUser;
import com.soa.gr6.lms.service.BookPreviewService;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/public/books/{bookId}/preview")
public class PublicBookPreviewController {
    private final BookPreviewService previews;

    public PublicBookPreviewController(BookPreviewService previews) {
        this.previews = previews;
    }

    @GetMapping("/source")
    public ResponseEntity<Map<String, Boolean>> source(@PathVariable UUID bookId) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore())
                .body(Map.of("hasPdf", previews.hasPdf(bookId)));
    }

    @PostMapping("/sessions")
    public ResponseEntity<BookPreviewSessionResponse> start(
            @PathVariable UUID bookId, @AuthenticationPrincipal AuthenticatedUser user) {
        // Đọc thử yêu cầu đăng nhập để mọi phiên đều gắn được với một người dùng.
        if (user == null) {
            throw new ApiException(ErrorCode.UNAUTHORIZED);
        }
        return ResponseEntity.status(HttpStatus.CREATED).cacheControl(CacheControl.noStore())
                .body(previews.start(bookId, user.id()));
    }

    @PostMapping(path = "/events", consumes = MediaType.TEXT_PLAIN_VALUE)
    public ResponseEntity<Void> event(@PathVariable UUID bookId,
                                      @RequestParam String event,
                                      @RequestParam(required = false) String reason,
                                      @RequestBody String token) {
        previews.recordEvent(bookId, token, event, reason);
        return ResponseEntity.noContent().build();
    }

    @GetMapping("/pages/{pageNumber}")
    public ResponseEntity<byte[]> page(@PathVariable UUID bookId, @PathVariable int pageNumber,
                                       @RequestHeader(name = "X-Preview-Token", required = false) String token) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).contentType(MediaType.IMAGE_PNG)
                .body(previews.page(bookId, pageNumber, token));
    }
}
