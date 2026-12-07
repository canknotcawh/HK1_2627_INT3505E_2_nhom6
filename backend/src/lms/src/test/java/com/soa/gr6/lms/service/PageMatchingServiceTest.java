package com.soa.gr6.lms.service;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.UUID;

import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.web.server.ResponseStatusException;

class PageMatchingServiceTest {
    @Test
    void forwardsImageAndReturnsAdminCanonicalPath() throws Exception {
        var server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        String id = "a".repeat(64);
        byte[] image = {1, 2, 3};
        server.createContext("/identify", exchange -> {
            try (exchange) {
                if (!"POST".equals(exchange.getRequestMethod())
                        || !"test-token".equals(exchange.getRequestHeaders().getFirst("X-Page-Matching-Token"))
                        || !MediaType.IMAGE_PNG_VALUE.equals(exchange.getRequestHeaders().getFirst("Content-Type"))
                        || !java.util.Arrays.equals(image, exchange.getRequestBody().readAllBytes())) {
                    exchange.sendResponseHeaders(400, -1);
                    return;
                }
                byte[] body = """
                        {"status":"matched","documentId":"%s","documentName":"PDF","pageNumber":6,"method":"sift"}
                        """.formatted(id).getBytes(StandardCharsets.UTF_8);
                exchange.getResponseHeaders().set("Content-Type", "application/json");
                exchange.sendResponseHeaders(200, body.length);
                exchange.getResponseBody().write(body);
            }
        });
        server.createContext("/pages/" + id + "/6", exchange -> {
            try (exchange) {
                exchange.getResponseHeaders().set("Content-Type", MediaType.IMAGE_PNG_VALUE);
                exchange.sendResponseHeaders(200, image.length);
                exchange.getResponseBody().write(image);
            }
        });
        server.createContext("/align", exchange -> {
            try (exchange) {
                byte[] body = """
                        {"status":"matched","documentId":"%s","pageNumber":6,
                         "alignment":{"alignedImagePng":"aA==","validMaskPng":"gA==","validFraction":0.5,
                                      "rotationDegrees":0,"scaleX":1,"scaleY":1,
                                      "dwtGrid":{"space":"canonical","width":256,"height":128,
                                                 "blockSize":128,"validCells":[{"row":1,"column":2,"x":128,"y":0}]}}}
                        """.formatted(id).getBytes(StandardCharsets.UTF_8);
                exchange.getResponseHeaders().set("Content-Type", "application/json");
                exchange.sendResponseHeaders(200, body.length);
                exchange.getResponseBody().write(body);
            }
        });
        server.createContext("/preprocess/notch/" + id + "/6", exchange -> {
            try (exchange) {
                if (!"POST".equals(exchange.getRequestMethod())
                        || !MediaType.IMAGE_PNG_VALUE.equals(exchange.getRequestHeaders().getFirst("Content-Type"))
                        || !java.util.Arrays.equals(image, exchange.getRequestBody().readAllBytes())) {
                    exchange.sendResponseHeaders(400, -1);
                    return;
                }
                exchange.getResponseHeaders().set("Content-Type", MediaType.IMAGE_PNG_VALUE);
                exchange.sendResponseHeaders(200, image.length);
                exchange.getResponseBody().write(image);
            }
        });
        server.start();
        try {
            var service = new PageMatchingService("http://127.0.0.1:" + server.getAddress().getPort(), "test-token");
            var result = service.identify(MediaType.IMAGE_PNG, image);
            assertEquals("matched", result.status());
            assertEquals("/admin/page-matching/documents/" + id + "/pages/6", result.canonicalImageUrl());
            assertArrayEquals(image, service.page(id, 6));
            var aligned = service.align(MediaType.IMAGE_PNG, image);
            assertEquals(result.canonicalImageUrl(), aligned.canonicalImageUrl());
            assertEquals("gA==", aligned.alignment().validMaskPng());
            assertEquals(128, aligned.alignment().dwtGrid().validCells().getFirst().x());
            assertArrayEquals(image, service.preprocess("notch", id, 6, image));
        } finally {
            server.stop(0);
        }
    }

    @Test
    void sendsBothPreviewRastersAsNamedPngParts() throws Exception {
        var server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/preprocess-preview/notch", exchange -> {
            try (exchange) {
                String type = exchange.getRequestHeaders().getFirst("Content-Type");
                String body = new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.ISO_8859_1);
                if (!"POST".equals(exchange.getRequestMethod()) || type == null || !type.startsWith("multipart/form-data;")
                        || !body.contains("name=\"suspect\"; filename=\"suspect.png\"")
                        || !body.contains("name=\"reference\"; filename=\"reference.png\"")
                        || !body.contains("Content-Type: image/png")
                        || !body.contains("suspect-raster") || !body.contains("reference-raster")) {
                    exchange.sendResponseHeaders(400, -1);
                    return;
                }
                byte[] result = "{\"usable\":true,\"suspectPng\":\"AA==\",\"referencePng\":\"AQ==\"}"
                        .getBytes(StandardCharsets.UTF_8);
                exchange.getResponseHeaders().set("Content-Type", "application/json");
                exchange.sendResponseHeaders(200, result.length);
                exchange.getResponseBody().write(result);
            }
        });
        server.start();
        try {
            var service = new PageMatchingService("http://127.0.0.1:" + server.getAddress().getPort(), "test-token");
            var pair = service.preprocessPreview("notch", "suspect-raster".getBytes(StandardCharsets.UTF_8),
                    "reference-raster".getBytes(StandardCharsets.UTF_8));
            assertEquals(new PageMatchingService.PreviewPair(true, "AA==", "AQ=="), pair);
        } finally {
            server.stop(0);
        }
    }

    @Test
    void reportsUnavailableWhenWorkerIsNotConfigured() {
        var service = new PageMatchingService("http://127.0.0.1:8092", "");
        var error = assertThrows(ResponseStatusException.class,
                () -> service.identify(MediaType.IMAGE_PNG, new byte[]{1}));
        assertEquals(HttpStatus.SERVICE_UNAVAILABLE, error.getStatusCode());
    }

    @Test
    void forwardsSelectionAndCorrelatesWorkerTimeout() throws Exception {
        var server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        var analysis = UUID.randomUUID();
        String version = "b".repeat(64);
        server.createContext("/align-preview", exchange -> {
            try (exchange) {
                if (!("documentId=" + version + "&pageNumber=8").equals(exchange.getRequestURI().getQuery())
                        || !analysis.toString().equals(exchange.getRequestHeaders().getFirst("X-Analysis-Id"))
                        || exchange.getRequestHeaders().getFirst("X-Analysis-Budget-Ms") == null) {
                    exchange.sendResponseHeaders(400, -1);
                    return;
                }
                byte[] body = """
                        {"code":"TIMEOUT","stage":"LIGHTGLUE","cause":"worker_deadline","elapsedMs":500}
                        """.getBytes(StandardCharsets.UTF_8);
                exchange.getResponseHeaders().set("Content-Type", "application/json");
                exchange.sendResponseHeaders(504, body.length);
                exchange.getResponseBody().write(body);
            }
        });
        server.start();
        try {
            var service = new PageMatchingService("http://127.0.0.1:" + server.getAddress().getPort(), "test-token");
            var error = assertThrows(PageMatchingService.WorkerTimeout.class, () ->
                    service.alignPreview(MediaType.IMAGE_PNG, new byte[]{1}, Duration.ofSeconds(5), analysis, version, 8));
            assertEquals("LIGHTGLUE", error.stage());
            assertEquals("worker_deadline", error.getReason());
            assertEquals(500L, error.elapsedMs());
        } finally {
            server.stop(0);
        }
    }
}
