package com.soa.gr6.lms.service.support;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.io.OutputStream;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.web.client.RestClient;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;

/**
 * Dùng một HTTP server nhỏ ngay trong test thay cho ip-api.com, nên không gọi mạng thật.
 * Endpoint có đuôi quyết định kiểu trả lời: {@code fail}, {@code error}, {@code slow}.
 */
class IpGeolocationServiceTest {

    private static final String SUCCESS_BODY = """
            {"status":"success","country":"Vietnam","countryCode":"vn","regionName":"Hanoi",
             "city":"Hanoi","lat":21.03,"lon":105.85,"timezone":"Asia/Bangkok","isp":"Viettel"}
            """;
    private static final String FAIL_BODY = """
            {"status":"fail","message":"private range"}
            """;
    private static final String NO_COUNTRY_CODE_BODY = """
            {"status":"success","country":"Vietnam","countryCode":null,"regionName":"Hanoi",
             "city":"Hanoi","lat":21.03,"lon":105.85,"timezone":"Asia/Bangkok","isp":"Viettel"}
            """;

    private final AtomicInteger calls = new AtomicInteger();
    private volatile String lastQuery;
    private HttpServer server;

    @BeforeEach
    void startServer() throws IOException {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/json/", this::handle);
        server.start();
    }

    @AfterEach
    void stopServer() {
        server.stop(0);
    }

    private void handle(HttpExchange exchange) {
        calls.incrementAndGet();
        try {
            String path = exchange.getRequestURI().getPath();
            lastQuery = exchange.getRequestURI().getRawQuery();
            if (path.endsWith("slow")) {
                // Longer than the 200 ms read timeout below, but short enough to keep the test fast.
                Thread.sleep(400);
            }
            if (path.endsWith("error")) {
                respond(exchange, 500, "{\"status\":\"fail\"}");
                return;
            }
            if (path.endsWith("empty")) {
                respond(exchange, 200, "");
                return;
            }
            if (path.endsWith("broken")) {
                respond(exchange, 200, "{not-json");
                return;
            }
            if (path.endsWith("nocode")) {
                respond(exchange, 200, NO_COUNTRY_CODE_BODY);
                return;
            }
            respond(exchange, 200, path.endsWith("fail") ? FAIL_BODY : SUCCESS_BODY);
        } catch (Exception e) {
            // Client đã bỏ đi (timeout) nên ghi phản hồi thất bại: không cần làm gì.
        } finally {
            exchange.close();
        }
    }

    private static void respond(HttpExchange exchange, int status, String body) throws IOException {
        byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
        exchange.getResponseHeaders().add("Content-Type", "application/json");
        exchange.sendResponseHeaders(status, bytes.length);
        try (OutputStream out = exchange.getResponseBody()) {
            out.write(bytes);
        }
    }

    private IpGeolocationService service(boolean enabled, boolean approximateInternal, Duration timeout) {
        String endpoint = "http://127.0.0.1:" + server.getAddress().getPort() + "/json/{ip}";
        return new IpGeolocationService(RestClient.builder(), enabled, approximateInternal, endpoint, timeout,
                Duration.ofHours(6));
    }

    private IpGeolocationService service() {
        return service(true, true, Duration.ofMillis(800));
    }

    private IpGeolocationService serviceAt(String path) {
        String endpoint = "http://127.0.0.1:" + server.getAddress().getPort() + path;
        return new IpGeolocationService(RestClient.builder(), true, true, endpoint, Duration.ofMillis(800),
                Duration.ofHours(6));
    }

    @Test
    void internalAddressesUseTheServerApproximateLocation() {
        IpGeolocationService service = service();

        IpLocation loopback = service.resolve("127.0.0.1");
        assertThat(loopback.source()).isEqualTo(IpLocation.SOURCE_APPROX);
        assertThat(loopback.ipAddress()).isEqualTo("127.0.0.1");
        assertThat(loopback.ipVersion()).isEqualTo("IPv4");
        assertThat(loopback.city()).isEqualTo("Hanoi");
        assertThat(loopback.countryCode()).isEqualTo("VN");

        // The server location is cached: other internal readers reuse it.
        assertThat(service.resolve("10.0.0.5").source()).isEqualTo(IpLocation.SOURCE_APPROX);
        assertThat(service.resolve("10.0.0.5").ipAddress()).isEqualTo("10.0.0.5");
        assertThat(service.resolve("::1").source()).isEqualTo(IpLocation.SOURCE_APPROX);
        // IPv4-mapped IPv6 is normalized to IPv4 before the internal check.
        assertThat(service.resolve("::ffff:192.168.1.7").ipAddress()).isEqualTo("192.168.1.7");
        assertThat(service.resolve("::ffff:192.168.1.7").source()).isEqualTo(IpLocation.SOURCE_APPROX);

        assertThat(calls).hasValue(1);
    }

    @Test
    void internalAddressFallsBackToLocalWhenTheServerLookupFails() {
        String endpoint = "http://127.0.0.1:" + server.getAddress().getPort() + "/json/{ip}/fail";
        IpGeolocationService service = new IpGeolocationService(
                RestClient.builder(), true, true, endpoint, Duration.ofMillis(800), Duration.ofHours(6));

        IpLocation loopback = service.resolve("127.0.0.1");

        assertThat(loopback.source()).isEqualTo(IpLocation.SOURCE_LOCAL);
        assertThat(loopback.ipAddress()).isEqualTo("127.0.0.1");
        assertThat(loopback.countryCode()).isNull();
    }

    @Test
    void blankAddressIsUnknownWithoutCallingTheApi() {
        IpGeolocationService service = service();

        IpLocation missing = service.resolve(null);
        assertThat(missing.source()).isEqualTo(IpLocation.SOURCE_UNKNOWN);
        assertThat(missing.ipAddress()).isNull();
        assertThat(service.resolve("   ").source()).isEqualTo(IpLocation.SOURCE_UNKNOWN);

        assertThat(calls).hasValue(0);
    }

    @Test
    void successfulResponseIsMappedToALocation() {
        IpLocation location = service().resolve("203.113.1.1");

        assertThat(location.source()).isEqualTo(IpLocation.SOURCE_GEOIP);
        assertThat(location.ipAddress()).isEqualTo("203.113.1.1");
        assertThat(location.ipVersion()).isEqualTo("IPv4");
        assertThat(location.countryCode()).isEqualTo("VN");
        assertThat(location.country()).isEqualTo("Vietnam");
        assertThat(location.region()).isEqualTo("Hanoi");
        assertThat(location.city()).isEqualTo("Hanoi");
        assertThat(location.latitude()).isEqualTo(21.03);
        assertThat(location.longitude()).isEqualTo(105.85);
        assertThat(location.timezone()).isEqualTo("Asia/Bangkok");
        assertThat(location.isp()).isEqualTo("Viettel");

        IpLocation v6 = service().resolve("2001:db8::1");
        assertThat(v6.source()).isEqualTo(IpLocation.SOURCE_GEOIP);
        assertThat(v6.ipVersion()).isEqualTo("IPv6");

        assertThat(calls).hasValue(2);
    }

    @Test
    void apiFailStatusReturnsUnknown() {
        String endpoint = "http://127.0.0.1:" + server.getAddress().getPort() + "/json/{ip}/fail";
        IpGeolocationService service =
                new IpGeolocationService(RestClient.builder(), true, true, endpoint, Duration.ofMillis(800),
                        Duration.ofHours(6));

        IpLocation location = service.resolve("203.113.1.1");

        assertThat(location.source()).isEqualTo(IpLocation.SOURCE_UNKNOWN);
        assertThat(location.ipAddress()).isEqualTo("203.113.1.1");
    }

    @Test
    void httpErrorReturnsUnknownSoTheReadIsNotBroken() {
        String endpoint = "http://127.0.0.1:" + server.getAddress().getPort() + "/json/{ip}/error";
        IpGeolocationService service =
                new IpGeolocationService(RestClient.builder(), true, true, endpoint, Duration.ofMillis(800),
                        Duration.ofHours(6));

        IpLocation location = service.resolve("203.113.1.1");

        assertThat(location.source()).isEqualTo(IpLocation.SOURCE_UNKNOWN);
        assertThat(location.ipAddress()).isEqualTo("203.113.1.1");
    }

    @Test
    void timeoutReturnsUnknownInsteadOfBlockingTheRead() {
        String endpoint = "http://127.0.0.1:" + server.getAddress().getPort() + "/json/{ip}/slow";
        IpGeolocationService service =
                new IpGeolocationService(RestClient.builder(), true, true, endpoint, Duration.ofMillis(200), Duration.ofHours(6));

        IpLocation location = service.resolve("203.113.1.1");

        assertThat(location.source()).isEqualTo(IpLocation.SOURCE_UNKNOWN);
        assertThat(location.ipAddress()).isEqualTo("203.113.1.1");
    }

    @Test
    void approximateLocationForInternalAddressesCanBeTurnedOff() {
        IpGeolocationService service = service(true, false, Duration.ofMillis(800));

        IpLocation loopback = service.resolve("127.0.0.1");

        assertThat(loopback.source()).isEqualTo(IpLocation.SOURCE_LOCAL);
        assertThat(loopback.ipAddress()).isEqualTo("127.0.0.1");
        assertThat(loopback.countryCode()).isNull();
        assertThat(calls).hasValue(0);
    }

    @Test
    void disabledServiceNeverCallsTheApi() {
        IpGeolocationService service = service(false, true, Duration.ofMillis(800));

        IpLocation location = service.resolve("203.113.1.1");
        assertThat(location.source()).isEqualTo(IpLocation.SOURCE_UNKNOWN);
        assertThat(location.ipAddress()).isEqualTo("203.113.1.1");

        // A disabled service still marks internal addresses as local.
        assertThat(service.resolve("127.0.0.1").source()).isEqualTo(IpLocation.SOURCE_LOCAL);
        assertThat(calls).hasValue(0);
    }

    @Test
    void emptyBodyReturnsUnknownWithoutThrowing() {
        IpGeolocationService service = serviceAt("/json/{ip}/empty");

        IpLocation location = service.resolve("203.113.1.1");

        assertThat(location.source()).isEqualTo(IpLocation.SOURCE_UNKNOWN);
        assertThat(location.ipAddress()).isEqualTo("203.113.1.1");
        assertThat(calls).hasValue(1);
    }

    @Test
    void missingCountryCodeStaysNull() {
        IpLocation location = serviceAt("/json/{ip}/nocode").resolve("203.113.1.1");

        assertThat(location.source()).isEqualTo(IpLocation.SOURCE_GEOIP);
        assertThat(location.countryCode()).isNull();
        assertThat(location.country()).isEqualTo("Vietnam");
        assertThat(location.isp()).isEqualTo("Viettel");
    }

    @Test
    void brokenJsonReturnsUnknown() {
        IpLocation location = serviceAt("/json/{ip}/broken").resolve("203.113.1.1");

        assertThat(location.source()).isEqualTo(IpLocation.SOURCE_UNKNOWN);
        assertThat(location.ipAddress()).isEqualTo("203.113.1.1");
    }

    @Test
    void queryStringInTheEndpointTemplateIsKept() {
        IpLocation location = serviceAt("/json/{ip}?fields=status,country,countryCode,isp").resolve("203.113.1.1");

        assertThat(location.source()).isEqualTo(IpLocation.SOURCE_GEOIP);
        assertThat(location.isp()).isEqualTo("Viettel");
        assertThat(lastQuery).isEqualTo("fields=status,country,countryCode,isp");
    }

    @Test
    void sameIpIsLookedUpOnlyOnce() {
        IpGeolocationService service = service();

        IpLocation first = service.resolve("203.113.1.1");
        IpLocation second = service.resolve("203.113.1.1");

        assertThat(first).isSameAs(second);
        assertThat(first.source()).isEqualTo(IpLocation.SOURCE_GEOIP);
        assertThat(calls).hasValue(1);
    }

    @Test
    void successfulResultIsCachedForTheConfiguredTtl() throws Exception {
        Duration ttl = Duration.ofMinutes(42);
        String endpoint = "http://127.0.0.1:" + server.getAddress().getPort() + "/json/{ip}";
        IpGeolocationService service =
                new IpGeolocationService(RestClient.builder(), true, true, endpoint, Duration.ofMillis(800), ttl);

        Instant before = Instant.now();
        service.resolve("203.113.1.1");
        Instant expiry = cachedExpiry(service, "203.113.1.1");

        assertThat(expiry).isBetween(before.plus(ttl).minusSeconds(2), Instant.now().plus(ttl).plusSeconds(2));
    }

    @Test
    void unknownResultIsCachedForFiveMinutes() throws Exception {
        String endpoint = "http://127.0.0.1:" + server.getAddress().getPort() + "/json/{ip}/fail";
        IpGeolocationService service = new IpGeolocationService(
                RestClient.builder(), true, true, endpoint, Duration.ofMillis(800), Duration.ofHours(6));
        Duration unknownTtl = Duration.ofMinutes(5);

        Instant before = Instant.now();
        assertThat(service.resolve("203.113.1.1").source()).isEqualTo(IpLocation.SOURCE_UNKNOWN);
        Instant expiry = cachedExpiry(service, "203.113.1.1");
        assertThat(expiry).isBetween(before.plus(unknownTtl).minusSeconds(2),
                Instant.now().plus(unknownTtl).plusSeconds(2));

        // The failure is cached too: a second lookup does not hit the API again.
        service.resolve("203.113.1.1");
        assertThat(calls).hasValue(1);
    }

    /** Đọc hạn lưu của một mục trong cache nội bộ (bộ nhớ đệm không có API công khai để xem). */
    @SuppressWarnings("unchecked")
    private static Instant cachedExpiry(IpGeolocationService service, String ip) throws Exception {
        Field field = IpGeolocationService.class.getDeclaredField("cache");
        field.setAccessible(true);
        Object cached = ((Map<String, Object>) field.get(service)).get(ip);
        assertThat(cached).as("cache entry for %s", ip).isNotNull();
        Method expiresAt = cached.getClass().getDeclaredMethod("expiresAt");
        expiresAt.setAccessible(true);
        return (Instant) expiresAt.invoke(cached);
    }
}
