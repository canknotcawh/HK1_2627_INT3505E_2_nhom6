package com.soa.gr6.lms.controller.user;

import com.soa.gr6.lms.dto.CanaryLinkResponse;
import com.soa.gr6.lms.dto.ExternalPreviewResponse;
import com.soa.gr6.lms.dto.ReadingAccessRequest;
import com.soa.gr6.lms.dto.ReadingAccessResponse;
import com.soa.gr6.lms.security.AuthenticatedUser;
import com.soa.gr6.lms.service.BookPreviewService;
import com.soa.gr6.lms.service.CanaryTokenService;
import com.soa.gr6.lms.service.imple.VisibleQr;
import com.soa.gr6.lms.service.support.ClientIpResolver;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.RestController;

import java.util.Locale;
import java.util.UUID;

/** Người đọc xin quyền đọc và link có canary token cho một cuốn sách. */
@RestController
@RequestMapping("/api/v1/users/me/books/{bookId}")
public class ReadingAccessController {

    private final CanaryTokenService canaryTokenService;
    private final ClientIpResolver clientIpResolver;
    private final BookPreviewService previewService;

    public ReadingAccessController(CanaryTokenService canaryTokenService, ClientIpResolver clientIpResolver,
                                   BookPreviewService previewService) {
        this.previewService = previewService;
        this.canaryTokenService = canaryTokenService;
        this.clientIpResolver = clientIpResolver;
    }

    @GetMapping("/reading-access")
    public ReadingAccessResponse readingAccess(@PathVariable UUID bookId,
                                               @AuthenticationPrincipal AuthenticatedUser user) {
        return canaryTokenService.readingAccess(user.id(), bookId);
    }

    /** Cấp link đọc PDF mang canary token mới (mỗi lần gọi là một token mới). */
    @PostMapping("/reading-links")
    @ResponseStatus(HttpStatus.CREATED)
    public CanaryLinkResponse requestAccess(@PathVariable UUID bookId,
                                            @Valid @RequestBody ReadingAccessRequest request,
                                            @AuthenticationPrincipal AuthenticatedUser user,
                                            HttpServletRequest httpRequest) {
        return canaryTokenService.issue(user.id(), bookId, request.purpose(), fingerprint(httpRequest));
    }

    /**
     * Canary cho bản đọc thử Google Books (không có file PDF để stream): kèm mã phiên và ma trận QR để
     * vẽ lên lớp phủ, giúp trang Kiểm tra leak đọc được ảnh chụp.
     */
    @PostMapping("/external-previews")
    @ResponseStatus(HttpStatus.CREATED)
    public ExternalPreviewResponse externalPreview(@PathVariable UUID bookId,
                                                   @AuthenticationPrincipal AuthenticatedUser user,
                                                   HttpServletRequest httpRequest) {
        CanaryLinkResponse link = canaryTokenService.issueExternalPreview(user.id(), bookId, fingerprint(httpRequest));
        String code = previewService.startExternal(bookId, user.id(), link.tokenId(), link.expiresAt());
        return new ExternalPreviewResponse(link.url(), link.expiresAt(), link.tokenSuffix(), link.watermarkText(),
                link.fileName(), code, VisibleQr.rows("LMS:" + code.toUpperCase(Locale.ROOT)));
    }

    private CanaryTokenService.ClientFingerprint fingerprint(HttpServletRequest request) {
        return new CanaryTokenService.ClientFingerprint(clientIpResolver.resolve(request), request.getHeader("User-Agent"));
    }
}
