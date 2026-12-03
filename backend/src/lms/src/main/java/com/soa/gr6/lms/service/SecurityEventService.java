package com.soa.gr6.lms.service;

import com.soa.gr6.lms.domain.CanaryReadingEvent;
import com.soa.gr6.lms.domain.CanaryToken;
import com.soa.gr6.lms.domain.SecurityEventLog;
import com.soa.gr6.lms.domain.enums.CanaryReadingEventType;
import com.soa.gr6.lms.domain.enums.CanaryTokenStatus;
import com.soa.gr6.lms.repository.CanaryReadingEventRepository;
import com.soa.gr6.lms.repository.CanaryTokenRepository;
import java.time.Instant;
import java.util.Comparator;
import com.soa.gr6.lms.domain.User;
import com.soa.gr6.lms.domain.enums.SecurityEventSeverity;
import com.soa.gr6.lms.domain.enums.SecurityEventType;
import com.soa.gr6.lms.dto.SecurityEventRequest;
import com.soa.gr6.lms.dto.SecurityEventResponse;
import com.soa.gr6.lms.repository.SecurityEventLogRepository;
import com.soa.gr6.lms.repository.UserRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.UUID;

@Service
public class SecurityEventService {

    private static final Logger log = LoggerFactory.getLogger(SecurityEventService.class);

    private final SecurityEventLogRepository securityEventLogRepository;
    private final UserRepository userRepository;

    private final CanaryTokenRepository canaryTokens;
    private final CanaryReadingEventRepository canaryEvents;

    public SecurityEventService(
            SecurityEventLogRepository securityEventLogRepository,
            UserRepository userRepository,
            CanaryTokenRepository canaryTokens,
            CanaryReadingEventRepository canaryEvents) {
        this.securityEventLogRepository = securityEventLogRepository;
        this.userRepository = userRepository;
        this.canaryTokens = canaryTokens;
        this.canaryEvents = canaryEvents;
    }

    /**
     * Gắn sự kiện bảo mật vào canary của chính người đọc: lấy token còn hiệu lực mới nhất của họ trên cuốn sách
     * đó rồi ghi một dòng SUSPICIOUS vào dòng thời gian canary. Không có token thì chỉ ghi nhật ký bảo mật.
     */
    private static final java.util.regex.Pattern BOOK_PATH = java.util.regex.Pattern.compile(
            "/books/([0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12})");

    /** Mã sách do client gửi, hoặc lấy từ địa chỉ trang /books/&lt;uuid&gt; khi client cũ không gửi. */
    private static UUID resolveBookId(SecurityEventRequest request) {
        if (request.bookId() != null) return request.bookId();
        if (request.pageUrl() == null) return null;
        java.util.regex.Matcher matcher = BOOK_PATH.matcher(request.pageUrl());
        return matcher.find() ? UUID.fromString(matcher.group(1)) : null;
    }

    private void attachToCanary(UUID userId, SecurityEventRequest request) {
        UUID bookId = resolveBookId(request);
        if (userId == null || bookId == null) return;
        Instant now = Instant.now();
        canaryTokens.findByUserIdAndBookIdAndRevokedAtIsNull(userId, bookId).stream()
                .filter(token -> token.status(now) == CanaryTokenStatus.ACTIVE)
                .max(Comparator.comparing(CanaryToken::getIssuedAt))
                .ifPresent(token -> {
                    String detail = request.eventType() + (request.details() == null ? "" : ": " + request.details());
                    if (detail.length() > 160) detail = detail.substring(0, 160);
                    canaryEvents.save(new CanaryReadingEvent(token.getId(), CanaryReadingEventType.SUSPICIOUS, detail,
                            null, null, now));
                });
    }

    @Transactional
    public SecurityEventResponse recordEvent(
            UUID userId,
            String userEmail,
            SecurityEventRequest request,
            String ipAddress,
            String userAgent) {
        User user = (userId != null) ? userRepository.findById(userId).orElse(null) : null;
        String resolvedEmail = (userEmail != null && !userEmail.isBlank()) ? userEmail : "anonymous";

        SecurityEventLog event = new SecurityEventLog(
                user,
                resolvedEmail,
                request.eventType(),
                request.severity(),
                request.pageUrl(),
                resolveBookId(request),
                request.bookTitle(),
                request.details(),
                ipAddress,
                userAgent
        );

        SecurityEventLog saved = securityEventLogRepository.save(event);
        attachToCanary(userId, request);

        if (request.severity() == SecurityEventSeverity.HIGH || request.severity() == SecurityEventSeverity.CRITICAL) {
            log.warn("Suspicious event [{}] ({}) from user [{}] IP [{}] on [{}]: {}",
                    request.eventType(),
                    request.severity(),
                    resolvedEmail,
                    ipAddress,
                    request.pageUrl(),
                    request.details());
        }

        return SecurityEventResponse.from(saved);
    }

    @Transactional(readOnly = true)
    public Page<SecurityEventResponse> listEvents(
            SecurityEventType eventType,
            SecurityEventSeverity severity,
            UUID userId,
            Pageable pageable) {
        return securityEventLogRepository.findFiltered(eventType, severity, userId, pageable)
                .map(SecurityEventResponse::from);
    }
}

