package com.soa.gr6.lms.service;

import com.soa.gr6.lms.dto.LeakAnalysisRequest;
import com.soa.gr6.lms.exception.ApiException;
import com.soa.gr6.lms.exception.ErrorCode;
import com.soa.gr6.lms.exception.LeakPredictionException;
import com.soa.gr6.lms.service.support.RateLimiter;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.MediaType;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Service;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClient.RequestHeadersSpec.ConvertibleClientHttpResponse;

import java.time.Duration;
import java.util.UUID;

/* Cổng tới microservice ai-leak-predictor (FastAPI) */
@Service
public class LeakPredictionService {

    public static final String INTERNAL_API_KEY_HEADER = "X-Internal-Api-Key";
    static final String ANALYZE_PATH = "/api/v1/leak-predictions/analyze";

    private static final Logger log = LoggerFactory.getLogger(LeakPredictionService.class);

    private final RestClient restClient;
    private final String internalApiKey;
    private final RateLimiter rateLimiter;
    private final int analyzePerMinute;

    public LeakPredictionService(RestClient.Builder restClientBuilder,
                                 RateLimiter rateLimiter,
                                 @Value("${app.ai-leak.base-url:http://127.0.0.1:6767}") String baseUrl,
                                 @Value("${app.ai-leak.internal-api-key:}") String internalApiKey,
                                 @Value("${app.ai-leak.connect-timeout:2s}") Duration connectTimeout,
                                 @Value("${app.ai-leak.read-timeout:90s}") Duration readTimeout,
                                 @Value("${app.ai-leak.analyze-per-minute:5}") int analyzePerMinute) {
        SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout((int) connectTimeout.toMillis());
        factory.setReadTimeout((int) readTimeout.toMillis());
        this.restClient = restClientBuilder.baseUrl(baseUrl).requestFactory(factory).build();
        this.internalApiKey = internalApiKey == null ? "" : internalApiKey.strip();
        this.rateLimiter = rateLimiter;
        this.analyzePerMinute = analyzePerMinute;
    }

    /** Trả nguyên JSON của ai-leak-predictor (snake_case) để admin-web dùng như trước. */
    public String analyze(LeakAnalysisRequest request, UUID adminId) {
        LeakAnalysisRequest body = request == null ? LeakAnalysisRequest.empty() : request;
        // Mỗi lần phân tích tốn ít nhất một lượt gọi Gemini: chặn theo từng admin trước khi gọi.
        if (!rateLimiter.tryAcquire("ai-leak:" + adminId, analyzePerMinute, Duration.ofMinutes(1))) {
            throw new ApiException(ErrorCode.RATE_LIMITED);
        }
        if (internalApiKey.isEmpty()) {
            throw new LeakPredictionException(HttpStatus.SERVICE_UNAVAILABLE, LeakPredictionException.NOT_CONFIGURED,
                    "AI leak predictor is not configured (set AI_LEAK_INTERNAL_API_KEY)");
        }

        log.info("Leak analysis requested by admin {} (from={}, to={}, bookId={}, topK={})",
                adminId, body.from(), body.to(), body.bookId(), body.topK());
        try {
            return restClient.post()
                    .uri(ANALYZE_PATH)
                    .header(INTERNAL_API_KEY_HEADER, internalApiKey)
                    .contentType(MediaType.APPLICATION_JSON)
                    .accept(MediaType.APPLICATION_JSON)
                    .body(body)
                    .exchange((req, res) -> {
                        if (res.getStatusCode().is2xxSuccessful()) {
                            return res.bodyTo(String.class);
                        }
                        throw toException(res.getStatusCode(), readDetail(res));
                    });
        } catch (ResourceAccessException e) {
            log.warn("AI leak predictor unreachable: {}", e.getMessage());
            throw new LeakPredictionException(HttpStatus.SERVICE_UNAVAILABLE, LeakPredictionException.UNREACHABLE,
                    "AI leak predictor is unreachable or timed out");
        }
    }

    private static LeakPredictionException toException(HttpStatusCode status, String detail) {
        int code = status.value();
        if (code == 400 || code == 422) {
            return new LeakPredictionException(HttpStatus.BAD_REQUEST, ErrorCode.VALIDATION_FAILED.name(),
                    detail != null ? detail : ErrorCode.VALIDATION_FAILED.getMessage());
        }
        if (code == 401 || code == 403) {
            log.error("AI leak predictor rejected the internal API key (HTTP {})", code);
            return new LeakPredictionException(HttpStatus.BAD_GATEWAY, LeakPredictionException.AUTH_FAILED,
                    "AI leak predictor rejected the internal API key; AI_LEAK_INTERNAL_API_KEY must match INTERNAL_API_KEY");
        }
        if (code == 503) {
            return new LeakPredictionException(HttpStatus.SERVICE_UNAVAILABLE, LeakPredictionException.ANALYSIS_UNAVAILABLE,
                    detail != null ? detail : "AI analysis is temporarily unavailable");
        }
        return new LeakPredictionException(HttpStatus.BAD_GATEWAY, LeakPredictionException.UPSTREAM_ERROR,
                "AI leak predictor returned HTTP " + code);
    }

    /** FastAPI trả {"detail": "..."} (hoặc danh sách lỗi validate); chỉ lấy chuỗi. */
    private static String readDetail(ConvertibleClientHttpResponse res) {
        try {
            FastApiError error = res.bodyTo(FastApiError.class);
            return error != null && error.detail() instanceof String text && !text.isBlank() ? text : null;
        } catch (RuntimeException e) {
            return null;
        }
    }

    private record FastApiError(Object detail) {
    }
}
