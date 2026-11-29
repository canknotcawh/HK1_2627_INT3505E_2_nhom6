package com.soa.gr6.lms.service;

import java.net.http.HttpClient;
import java.time.Duration;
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
    private final RestClient worker;
    private final boolean enabled;

    public PageMatchingService(@Value("${APP_PAGE_MATCHING_URL:http://127.0.0.1:8092}") String url,
            @Value("${PAGE_MATCHING_TOKEN:}") String token) {
        var http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(3)).build();
        var factory = new JdkClientHttpRequestFactory(http);
        factory.setReadTimeout(Duration.ofSeconds(115));
        worker = RestClient.builder().baseUrl(url).requestFactory(factory)
                .defaultHeader("X-Page-Matching-Token", token).build();
        enabled = !token.isBlank();
    }

    public Result identify(MediaType type, byte[] image) {
        return process("/identify", type, image);
    }

    public Result align(MediaType type, byte[] image) {
        return process("/align", type, image);
    }

    public Result alignPreview(MediaType type, byte[] image) {
        return process("/align-preview", type, image);
    }

    public PreviewPair preprocessPreview(String method, byte[] suspect, byte[] reference) {
        var body = new LinkedMultiValueMap<String, HttpEntity<ByteArrayResource>>();
        body.add("suspect", pngPart("suspect", suspect));
        body.add("reference", pngPart("reference", reference));
        return call(() -> worker.post().uri("/preprocess-preview/{method}", method)
                .contentType(MediaType.MULTIPART_FORM_DATA).body(body).retrieve().body(PreviewPair.class));
    }

    private static HttpEntity<ByteArrayResource> pngPart(String name, byte[] png) {
        var headers = new HttpHeaders();
        headers.setContentType(MediaType.IMAGE_PNG);
        headers.setContentDispositionFormData(name, name + ".png");
        return new HttpEntity<>(new ByteArrayResource(png), headers);
    }

    private Result process(String endpoint, MediaType type, byte[] image) {
        WorkerResult result = call(() -> worker.post().uri(endpoint).contentType(type)
                .body(image).retrieve().body(WorkerResult.class));
        if ("matched".equals(result.status())) {
            String path = "/admin/page-matching/pages/" + result.documentId() + "/" + result.pageNumber();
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
