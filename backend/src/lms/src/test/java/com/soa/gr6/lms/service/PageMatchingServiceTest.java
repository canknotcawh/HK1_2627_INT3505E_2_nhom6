package com.soa.gr6.lms.service;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;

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
        server.start();
        try {
            var service = new PageMatchingService("http://127.0.0.1:" + server.getAddress().getPort(), "test-token");
            var result = service.identify(MediaType.IMAGE_PNG, image);
            assertEquals("matched", result.status());
            assertEquals("/admin/page-matching/pages/" + id + "/6", result.canonicalImageUrl());
            assertArrayEquals(image, service.page(id, 6));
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
}
