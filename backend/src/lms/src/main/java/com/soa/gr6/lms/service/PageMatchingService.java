package com.soa.gr6.lms.service;

import java.net.http.HttpClient;
import java.time.Duration;
import java.util.UUID;
import java.util.List;
import java.util.function.Supplier;

import com.fasterxml.jackson.annotation.JsonInclude;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.stereotype.Service;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestClientResponseException;
import org.springframework.web.server.ResponseStatusException;

@Service
public class PageMatchingService {
    private static final String PAGE_PATH = "/pages/{documentId}/{pageNumber}";
    private static final Duration WORKER_TIMEOUT = Duration.ofSeconds(115);
    private final HttpClient http;
    private final RestClient worker;
    private final boolean enabled;

    public PageMatchingService(@Value("${APP_PAGE_MATCHING_URL:http://127.0.0.1:8092}") String url,
            @Value("${PAGE_MATCHING_TOKEN:}") String token) {
        http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(3)).build();
        worker = RestClient.builder().baseUrl(url).requestFactory(requestFactory(WORKER_TIMEOUT))
                .defaultHeader("X-Page-Matching-Token", token).build();
        enabled = !token.isBlank();
    }

    public Result identify(MediaType type, byte[] image) {
        return process(worker, "/identify", type, image);
    }

    public Result identify(MediaType type, byte[] image, String document) {
        return result(call(() -> worker.post().uri(builder -> builder.path("/identify")
                .queryParam("documentId", document).build()).contentType(type).body(image).retrieve().body(WorkerResult.class)));
    }

    public Result align(MediaType type, byte[] image) {
        return process(worker, "/align", type, image);
    }

    public Result alignPreview(MediaType type, byte[] image, Duration timeout) {
        return process(previewWorker(timeout), "/align-preview", type, image);
    }

    public Result alignPreview(MediaType type, byte[] image, Duration timeout, UUID analysisId,
                               String documentId, Integer pageNumber) {
        return result(call(() -> previewWorker(timeout).post().uri(builder -> {
            builder.path("/align-preview");
            if (documentId != null) builder.queryParam("documentId", documentId).queryParam("pageNumber", pageNumber);
            return builder.build();
        }).headers(headers -> analysisHeaders(headers, analysisId, timeout))
                .contentType(type).body(image).retrieve().body(WorkerResult.class)));
    }

    public PreviewPair preprocessPreview(String method, byte[] suspect, byte[] reference) {
        return preprocessPreview(method, suspect, reference, WORKER_TIMEOUT);
    }

    public PreviewPair preprocessPreview(String method, byte[] suspect, byte[] reference, Duration timeout) {
        return preprocessPreview(method, suspect, reference, timeout, null);
    }

    public PreviewPair preprocessPreview(String method, byte[] suspect, byte[] reference,
                                         Duration timeout, UUID analysisId) {
        var body = new LinkedMultiValueMap<String, HttpEntity<ByteArrayResource>>();
        body.add("suspect", pngPart("suspect", suspect));
        body.add("reference", pngPart("reference", reference));
        return call(() -> previewWorker(timeout).post().uri("/preprocess-preview/{method}", method)
                .headers(headers -> analysisHeaders(headers, analysisId, timeout))
                .contentType(MediaType.MULTIPART_FORM_DATA).body(body).retrieve().body(PreviewPair.class));
    }

    private static void analysisHeaders(HttpHeaders headers, UUID id, Duration timeout) {
        if (id != null) headers.set("X-Analysis-Id", id.toString());
        headers.set("X-Analysis-Budget-Ms", Long.toString(Math.min(113_000, Math.max(1, timeout.toMillis() - 250))));
    }

    public void cancelAnalysis(UUID id) {
        if (enabled) call(() -> previewWorker(Duration.ofSeconds(2)).post().uri("/analyses/{id}/cancel", id)
                .retrieve().toBodilessEntity());
    }

    public String analysisStage(UUID id) {
        if (!enabled) return null;
        try {
            return call(() -> previewWorker(Duration.ofMillis(400)).get().uri("/analyses/{id}", id)
                    .retrieve().body(WorkerStage.class)).stage();
        } catch (ResponseStatusException error) {
            return null;
        }
    }

    private RestClient previewWorker(Duration timeout) {
        return timeout.compareTo(WORKER_TIMEOUT) >= 0 ? worker
                : worker.mutate().requestFactory(requestFactory(timeout)).build();
    }

    private JdkClientHttpRequestFactory requestFactory(Duration timeout) {
        var factory = new JdkClientHttpRequestFactory(http);
        factory.setReadTimeout(timeout);
        return factory;
    }

    private static HttpEntity<ByteArrayResource> pngPart(String name, byte[] png) {
        var headers = new HttpHeaders();
        headers.setContentType(MediaType.IMAGE_PNG);
        headers.setContentDispositionFormData(name, name + ".png");
        return new HttpEntity<>(new ByteArrayResource(png), headers);
    }

    private Result process(RestClient client, String endpoint, MediaType type, byte[] image) {
        return result(call(() -> client.post().uri(endpoint).contentType(type)
                .body(image).retrieve().body(WorkerResult.class)));
    }

    private static Result result(WorkerResult result) {
        if ("matched".equals(result.status())) {
            String path = "/admin/page-matching/documents/" + result.documentId() + "/pages/" + result.pageNumber();
            return new Result(result.status(), result.documentId(), result.documentName(),
                    result.pageNumber(), result.method(), path, result.alignment());
        }
        return new Result(result.status(), null, null, null, null, null, null);
    }

    public byte[] page(String documentId, int pageNumber) {
        return call(() -> worker.get().uri(PAGE_PATH, documentId, pageNumber).retrieve().body(byte[].class));
    }

    public byte[] preprocess(String method, String documentId, int pageNumber, byte[] alignedImage) {
        return call(() -> worker.post().uri("/preprocess/{method}/{documentId}/{pageNumber}", method, documentId, pageNumber)
                .contentType(MediaType.IMAGE_PNG).body(alignedImage).retrieve().body(byte[].class));
    }

    private <T> T call(Supplier<T> action) {
        if (!enabled) {
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "Page matching is disabled");
        }
        try {
            T value = action.get();
            if (value == null) {
                throw new ResponseStatusException(HttpStatus.BAD_GATEWAY, "Empty page matching response");
            }
            return value;
        } catch (RestClientResponseException ex) {
            HttpStatus status = switch (ex.getStatusCode().value()) {
                case 404 -> HttpStatus.NOT_FOUND;
                case 413 -> HttpStatus.PAYLOAD_TOO_LARGE;
                case 415 -> HttpStatus.UNSUPPORTED_MEDIA_TYPE;
                case 422 -> HttpStatus.UNPROCESSABLE_CONTENT;
                case 503 -> HttpStatus.SERVICE_UNAVAILABLE;
                case 504 -> HttpStatus.GATEWAY_TIMEOUT;
                default -> HttpStatus.BAD_GATEWAY;
            };
            if (status == HttpStatus.GATEWAY_TIMEOUT) {
                WorkerFailure failure;
                try {
                    failure = ex.getResponseBodyAs(WorkerFailure.class);
                } catch (RuntimeException invalidBody) {
                    failure = null;
                }
                if (failure != null) throw new WorkerTimeout(failure.stage(), failure.cause(), failure.elapsedMs(), ex);
            }
            throw new ResponseStatusException(status, "Page matching request failed", ex);
        } catch (RestClientException ex) {
            for (Throwable cause = ex; cause != null; cause = cause.getCause()) {
                if (cause instanceof java.net.http.HttpTimeoutException
                        && !(cause instanceof java.net.http.HttpConnectTimeoutException)) {
                    throw new ResponseStatusException(HttpStatus.GATEWAY_TIMEOUT, "Page matching timed out", ex);
                }
            }
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "Page matching is unavailable", ex);
        }
    }

    public static final class WorkerTimeout extends ResponseStatusException {
        private final String stage;
        private final Long elapsedMs;

        WorkerTimeout(String stage, String cause, Long elapsedMs, Throwable error) {
            super(HttpStatus.GATEWAY_TIMEOUT, cause, error);
            this.stage = stage;
            this.elapsedMs = elapsedMs;
        }

        public String stage() { return stage; }
        public Long elapsedMs() { return elapsedMs; }
    }

    private record WorkerFailure(String stage, String cause, Long elapsedMs, String code) {}
    private record WorkerStage(String stage) {}

    private record WorkerResult(String status, String documentId, String documentName,
                                Integer pageNumber, String method, Alignment alignment) {}

    public record Result(String status, String documentId, String documentName,
                         Integer pageNumber, String method, String canonicalImageUrl,
                         @JsonInclude(JsonInclude.Include.NON_NULL) Alignment alignment) {}

    public record Alignment(String alignedImagePng, String validMaskPng, double[][] sourceToCanonical,
                            Bounds visibleBounds, double validFraction, DwtGrid dwtGrid,
                            double rotationDegrees, double scaleX, double scaleY,
                            Double medianError, Double inlierRatio) {}

    public record PreviewPair(boolean usable, String suspectPng, String referencePng) {}

    public record Bounds(int x, int y, int width, int height) {}

    public record DwtGrid(String space, int width, int height, int blockSize,
                          double[][] sourceToGrid, List<Cell> validCells) {}

    public record Cell(int row, int column, int x, int y) {}
}
