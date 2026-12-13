package com.soa.gr6.lms.service.support;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestClient;

import java.time.Duration;
import java.time.Instant;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Phân giải IP → quốc gia/thành phố/ISP qua một HTTP API cấu hình được
 * (mặc định ip-api.com, miễn phí và không cần API key).
 *
 * <p>Nguyên tắc: không bao giờ làm hỏng luồng đọc PDF. Mọi lỗi mạng/timeout đều trả
 * {@link IpLocation#unknown(String)}; kết quả được cache trong bộ nhớ để không gọi
 * lặp lại cho cùng một IP (một lượt xem PDF tạo ra nhiều range request).</p>
 *
 * <p>IP nội bộ/loopback không có vị trí công cộng. Với các IP đó, dịch vụ lấy vị trí của chính
 * máy chủ (một lần, có cache) và trả về nguồn {@link IpLocation#SOURCE_APPROX} — vị trí tương
 * đối, để giao diện quản trị vẫn thấy được khu vực. Nếu không lấy được, kết quả là
 * {@link IpLocation#local(String)} như trước.</p>
 */
@Service
public class IpGeolocationService {

    
    private static final int MAX_CACHE_ENTRIES = 5_000;
    private static final Duration UNKNOWN_CACHE_TTL = Duration.ofMinutes(5);

    private final RestClient restClient;
    private final boolean enabled;
    private final boolean approximateInternal;
    private final String endpointTemplate;
    private final Duration cacheTtl;
    private final Map<String, Cached> cache = new ConcurrentHashMap<>();
    /** Vị trí của chính máy chủ, dùng cho các IP nội bộ/loopback. */
    private volatile Cached serverLocation;

    public IpGeolocationService(RestClient.Builder restClientBuilder,
                                @Value("${app.canary.geolocation.enabled:true}") boolean enabled,
                                @Value("${app.canary.geolocation.approximate-internal:true}") boolean approximateInternal,
                                @Value("${app.canary.geolocation.endpoint:http://ip-api.com/json/{ip}?fields=status,message,country,countryCode,regionName,city,lat,lon,timezone,isp}")
                                String endpointTemplate,
                                @Value("${app.canary.geolocation.timeout:800ms}") Duration timeout,
                                @Value("${app.canary.geolocation.cache-ttl:6h}") Duration cacheTtl) {
        int timeoutMillis = (int) Math.max(200, timeout.toMillis());
        SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(timeoutMillis);
        factory.setReadTimeout(timeoutMillis);
        this.restClient = restClientBuilder.requestFactory(factory).build();
        this.enabled = enabled;
        this.approximateInternal = approximateInternal;
        this.endpointTemplate = endpointTemplate;
        this.cacheTtl = cacheTtl;
    }

    public IpLocation resolve(String rawIp) {
        String ip = ClientIpResolver.normalize(rawIp);
        if (ip == null) {
            return IpLocation.unknown(null);
        }
        if (ClientIpResolver.isInternal(ip)) {
            IpLocation approximate = enabled && approximateInternal ? approximateLocation(ip) : null;
            return approximate != null ? approximate : IpLocation.local(ip);
        }
        if (!enabled) {
            return IpLocation.unknown(ip);
        }

        Cached cached = cache.get(ip);
        if (cached != null && cached.expiresAt().isAfter(Instant.now())) {
            return cached.location();
        }

        IpLocation resolved = lookup(ip);
        if (cache.size() > MAX_CACHE_ENTRIES) {
            cache.clear();
        }
        cache.put(ip, cachedUntil(resolved));
        return resolved;
    }

    private IpLocation lookup(String ip) {
        return fetch(endpointTemplate.replace("{ip}", ip), ip, IpLocation.SOURCE_GEOIP);
    }

    /**
     * Vị trí tương đối cho IP nội bộ/loopback: gọi cùng endpoint nhưng bỏ chỗ {@code {ip}}, nên
     * dịch vụ trả vị trí của chính máy chủ. Cache riêng một mục vì mọi IP nội bộ dùng chung.
     */
    private IpLocation approximateLocation(String ip) {
        Cached cached = serverLocation;
        IpLocation resolved;
        if (cached != null && cached.expiresAt().isAfter(Instant.now())) {
            resolved = cached.location();
        } else {
            resolved = fetch(endpointTemplate.replace("{ip}", ""), null, IpLocation.SOURCE_APPROX);
            serverLocation = cachedUntil(resolved);
        }
        if (IpLocation.SOURCE_UNKNOWN.equals(resolved.source())) {
            return null;
        }
        // Giữ IP thật của thiết bị đọc; chỉ vị trí là của máy chủ.
        return new IpLocation(ip, IpLocation.versionOf(ip), resolved.countryCode(), resolved.country(),
                resolved.region(), resolved.city(), resolved.latitude(), resolved.longitude(),
                resolved.timezone(), resolved.isp(), resolved.source());
    }

    private IpLocation fetch(String uri, String ip, String source) {
        try {
            IpApiResponse body = restClient.get()
                    .uri(uri)
                    .retrieve()
                    .body(IpApiResponse.class);
            if (body == null || !"success".equalsIgnoreCase(body.status())) {
                return IpLocation.unknown(ip);
            }
            return new IpLocation(
                    ip,
                    IpLocation.versionOf(ip),
                    body.countryCode() == null ? null : body.countryCode().toUpperCase(Locale.ROOT),
                    body.country(),
                    body.regionName(),
                    body.city(),
                    body.lat(),
                    body.lon(),
                    body.timezone(),
                    body.isp(),
                    source);
        } catch (RuntimeException e) {
            // Fail open: thiếu vị trí vẫn phải giữ được IP và lượt truy cập.
            // Không log IP hay lỗi chi tiết: log dev/debug không được phép bật cho dữ liệu này.
            return IpLocation.unknown(ip);
        }
    }

    /** Kết quả thiếu vị trí được giữ ngắn hơn để sớm thử lại. */
    private Cached cachedUntil(IpLocation location) {
        Duration ttl = IpLocation.SOURCE_UNKNOWN.equals(location.source()) ? UNKNOWN_CACHE_TTL : cacheTtl;
        return new Cached(location, Instant.now().plus(ttl));
    }

    private record Cached(IpLocation location, Instant expiresAt) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    private record IpApiResponse(String status, String message, String country, String countryCode,
                                 String regionName, String city, Double lat, Double lon,
                                 String timezone, String isp) {
    }
}
