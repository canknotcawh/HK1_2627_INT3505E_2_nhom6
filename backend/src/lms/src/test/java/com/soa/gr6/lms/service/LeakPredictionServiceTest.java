package com.soa.gr6.lms.service;

import com.soa.gr6.lms.dto.CanaryTokenOwner;
import com.soa.gr6.lms.dto.LeakAnalysisRequest;
import com.soa.gr6.lms.exception.ApiException;
import com.soa.gr6.lms.exception.ErrorCode;
import com.soa.gr6.lms.exception.LeakPredictionException;
import com.soa.gr6.lms.repository.CanaryTokenRepository;
import com.soa.gr6.lms.service.support.RateLimiter;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.web.client.RestClient;

import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.net.ServerSocket;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class LeakPredictionServiceTest {

    private static final String KEY = "test-internal-key";
    private static final UUID ADMIN = UUID.randomUUID();

    private HttpServer server;
    private final AtomicReference<String> receivedKey = new AtomicReference<>();
    private final AtomicReference<String> receivedBody = new AtomicReference<>();
    private final AtomicInteger calls = new AtomicInteger();
    private final CanaryTokenRepository canaryTokens = mock(CanaryTokenRepository.class);

    @AfterEach
    void stopServer() {
        if (server != null) {
            server.stop(0);
        }
    }

    /** Giả lập FastAPI: ghi lại header/body rồi trả status + body cố định. */
    private String startFakeAi(int status, String responseBody) throws IOException {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext(LeakPredictionService.ANALYZE_PATH, exchange -> {
            calls.incrementAndGet();
            receivedKey.set(exchange.getRequestHeaders().getFirst(LeakPredictionService.INTERNAL_API_KEY_HEADER));
            receivedBody.set(new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8));
            byte[] bytes = responseBody.getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().add("Content-Type", "application/json");
            exchange.sendResponseHeaders(status, bytes.length);
            try (OutputStream out = exchange.getResponseBody()) {
                out.write(bytes);
            }
        });
        server.start();
        return "http://127.0.0.1:" + server.getAddress().getPort();
    }

    private LeakPredictionService service(String baseUrl, String key, int perMinute) {
        return new LeakPredictionService(RestClient.builder(), new RateLimiter(), canaryTokens, baseUrl, key,
                Duration.ofSeconds(1), Duration.ofSeconds(5), perMinute);
    }

    @Test
    void forwardsInternalKeyAndSnakeCaseBodyAndReturnsRawJson() throws IOException {
        String json = "{\"summary\":\"ok\",\"ranked_suspects\":[]}";
        String baseUrl = startFakeAi(200, json);
        UUID bookId = UUID.randomUUID();

        String result = service(baseUrl, KEY, 5).analyze(
                new LeakAnalysisRequest(Instant.parse("2026-11-01T00:00:00Z"), null, bookId, 10), ADMIN);

        assertThat(result).isEqualTo(json);
        assertThat(receivedKey.get()).isEqualTo(KEY);
        assertThat(receivedBody.get())
                .contains("\"book_id\":\"" + bookId + "\"")
                .contains("\"top_k\":10")
                .contains("\"from\":\"2026-11-01T00:00:00Z\"")
                .doesNotContain("\"to\"")
                .doesNotContain("bookId");
    }

    @Test
    void forwardsPageNumberAndCaptureTimeOfTheImage() throws IOException {
        String baseUrl = startFakeAi(200, "{}");
        UUID tokenId = UUID.randomUUID();
        UUID bookId = UUID.randomUUID();
        when(canaryTokens.findOwnerById(tokenId)).thenReturn(Optional.of(new CanaryTokenOwner(UUID.randomUUID(), bookId)));

        service(baseUrl, KEY, 5).analyze(new LeakAnalysisRequest(null, null, null, null, tokenId, 57,
                Instant.parse("2026-12-05T10:30:00Z")), ADMIN);

        assertThat(receivedBody.get())
                .contains("\"page_number\":57")
                .contains("\"captured_at\":\"2026-12-05T10:30:00Z\"");
    }

    @Test
    void directMatchTokenIsSentAsItsReaderAndBook() throws IOException {
        String baseUrl = startFakeAi(200, "{}");
        UUID tokenId = UUID.randomUUID();
        UUID userId = UUID.randomUUID();
        UUID bookId = UUID.randomUUID();
        when(canaryTokens.findOwnerById(tokenId)).thenReturn(Optional.of(new CanaryTokenOwner(userId, bookId)));

        service(baseUrl, KEY, 5).analyze(new LeakAnalysisRequest(null, null, null, null, tokenId), ADMIN);

        assertThat(receivedBody.get())
                .contains("\"direct_match_user_ids\":[\"" + userId + "\"]")
                .contains("\"book_id\":\"" + bookId + "\"")
                // The token itself never leaves LMS
                .doesNotContain(tokenId.toString())
                .doesNotContain("direct_match_token_id");
    }

    @Test
    void unknownDirectMatchTokenIs404WithoutCallingAi() throws IOException {
        String baseUrl = startFakeAi(200, "{}");
        when(canaryTokens.findOwnerById(any())).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service(baseUrl, KEY, 5)
                .analyze(new LeakAnalysisRequest(null, null, null, null, UUID.randomUUID()), ADMIN))
                .isInstanceOfSatisfying(ApiException.class, e ->
                        assertThat(e.getErrorCode()).isEqualTo(ErrorCode.CANARY_TOKEN_NOT_FOUND));
        assertThat(calls.get()).isZero();
    }

    @Test
    void directMatchTokenFromAnotherBookIsRejected() throws IOException {
        String baseUrl = startFakeAi(200, "{}");
        UUID tokenId = UUID.randomUUID();
        when(canaryTokens.findOwnerById(tokenId))
                .thenReturn(Optional.of(new CanaryTokenOwner(UUID.randomUUID(), UUID.randomUUID())));

        assertThatThrownBy(() -> service(baseUrl, KEY, 5)
                .analyze(new LeakAnalysisRequest(null, null, UUID.randomUUID(), null, tokenId), ADMIN))
                .isInstanceOfSatisfying(ApiException.class, e ->
                        assertThat(e.getErrorCode()).isEqualTo(ErrorCode.VALIDATION_FAILED));
        assertThat(calls.get()).isZero();
    }

    @Test
    void nullRequestIsSentAsEmptyObject() throws IOException {
        String baseUrl = startFakeAi(200, "{}");

        service(baseUrl, KEY, 5).analyze(null, ADMIN);

        assertThat(receivedBody.get()).isEqualTo("{}");
    }

    @Test
    void geminiOverloadKeepsDetailAs503() throws IOException {
        String baseUrl = startFakeAi(503, "{\"detail\":\"Gemini API request failed (gemini-3.5-flash-lite): high demand\"}");

        assertThatThrownBy(() -> service(baseUrl, KEY, 5).analyze(null, ADMIN))
                .isInstanceOfSatisfying(LeakPredictionException.class, e -> {
                    assertThat(e.getStatus()).isEqualTo(HttpStatus.SERVICE_UNAVAILABLE);
                    assertThat(e.getCode()).isEqualTo(LeakPredictionException.ANALYSIS_UNAVAILABLE);
                    assertThat(e.getMessage()).contains("high demand");
                });
    }

    @Test
    void upstreamValidationErrorBecomes400() throws IOException {
        String baseUrl = startFakeAi(422, "{\"detail\":\"Invalid time window: 'from' must be earlier than or equal to 'to'.\"}");

        assertThatThrownBy(() -> service(baseUrl, KEY, 5).analyze(null, ADMIN))
                .isInstanceOfSatisfying(LeakPredictionException.class, e -> {
                    assertThat(e.getStatus()).isEqualTo(HttpStatus.BAD_REQUEST);
                    assertThat(e.getCode()).isEqualTo(ErrorCode.VALIDATION_FAILED.name());
                    assertThat(e.getMessage()).contains("Invalid time window");
                });
    }

    @Test
    void rejectedInternalKeyBecomes502() throws IOException {
        String baseUrl = startFakeAi(401, "{\"detail\":\"Invalid or missing internal API key.\"}");

        assertThatThrownBy(() -> service(baseUrl, KEY, 5).analyze(null, ADMIN))
                .isInstanceOfSatisfying(LeakPredictionException.class, e -> {
                    assertThat(e.getStatus()).isEqualTo(HttpStatus.BAD_GATEWAY);
                    assertThat(e.getCode()).isEqualTo(LeakPredictionException.AUTH_FAILED);
                });
    }

    @Test
    void unreachableServiceBecomes503() throws IOException {
        int freePort;
        try (ServerSocket socket = new ServerSocket(0)) {
            freePort = socket.getLocalPort();
        }

        assertThatThrownBy(() -> service("http://127.0.0.1:" + freePort, KEY, 5).analyze(null, ADMIN))
                .isInstanceOfSatisfying(LeakPredictionException.class, e -> {
                    assertThat(e.getStatus()).isEqualTo(HttpStatus.SERVICE_UNAVAILABLE);
                    assertThat(e.getCode()).isEqualTo(LeakPredictionException.UNREACHABLE);
                });
    }

    @Test
    void blankKeyFailsClosedWithoutCallingService() throws IOException {
        String baseUrl = startFakeAi(200, "{}");

        assertThatThrownBy(() -> service(baseUrl, "  ", 5).analyze(null, ADMIN))
                .isInstanceOfSatisfying(LeakPredictionException.class, e ->
                        assertThat(e.getCode()).isEqualTo(LeakPredictionException.NOT_CONFIGURED));
        assertThat(calls.get()).isZero();
    }

    @Test
    void rateLimitsEachAdminBeforeCallingGemini() throws IOException {
        String baseUrl = startFakeAi(200, "{}");
        LeakPredictionService service = service(baseUrl, KEY, 1);

        service.analyze(null, ADMIN);

        assertThatThrownBy(() -> service.analyze(null, ADMIN))
                .isInstanceOfSatisfying(ApiException.class, e ->
                        assertThat(e.getErrorCode()).isEqualTo(ErrorCode.RATE_LIMITED));
        assertThat(calls.get()).isEqualTo(1);
        // Hạn mức tính riêng cho từng admin
        service.analyze(null, UUID.randomUUID());
        assertThat(calls.get()).isEqualTo(2);
    }
}
