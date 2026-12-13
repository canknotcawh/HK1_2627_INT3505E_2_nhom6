package com.soa.gr6.lms.domain;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.util.UUID;

import org.junit.jupiter.api.Test;

import com.soa.gr6.lms.domain.enums.CanaryOutcome;
import com.soa.gr6.lms.service.support.IpLocation;

class CanaryAccessDomainTest {

    private static CanaryAccess access(String ipAddress) {
        return new CanaryAccess(UUID.randomUUID(), Instant.parse("2026-11-24T08:00:00Z"), "hash", "ua",
                CanaryOutcome.OK, 10L, null, "req-1", ipAddress);
    }

    @Test
    void addressIsStoredWithItsVersionAndWaitsForLocation() {
        CanaryAccess v4 = access("203.113.1.1");
        assertThat(v4.getIpAddress()).isEqualTo("203.113.1.1");
        assertThat(v4.getIpVersion()).isEqualTo("IPv4");
        assertThat(v4.getLocationSource()).isEqualTo(IpLocation.SOURCE_PENDING);
        assertThat(v4.getCountryCode()).isNull();
        assertThat(v4.getCityName()).isNull();

        CanaryAccess v6 = access("2001:db8::1");
        assertThat(v6.getIpVersion()).isEqualTo("IPv6");
        assertThat(v6.getLocationSource()).isEqualTo(IpLocation.SOURCE_PENDING);
    }

    @Test
    void emptyOrMissingAddressLeavesNoVersionAndNoLocation() {
        for (String ip : new String[] {null, "", "   "}) {
            CanaryAccess access = access(ip);

            assertThat(access.getIpAddress()).isNull();
            assertThat(access.getIpVersion()).isNull();
            assertThat(access.getLocationSource()).isNull();
        }
    }

    @Test
    void applyLocationCopiesEveryFieldFromTheResolvedLocation() {
        CanaryAccess access = access("203.113.1.1");

        access.applyLocation(new IpLocation("203.113.1.1", "IPv4", "VN", "Vietnam", "Hanoi", "Hanoi",
                21.03, 105.85, "Asia/Bangkok", "Viettel", IpLocation.SOURCE_GEOIP));

        assertThat(access.getCountryCode()).isEqualTo("VN");
        assertThat(access.getCountryName()).isEqualTo("Vietnam");
        assertThat(access.getRegionName()).isEqualTo("Hanoi");
        assertThat(access.getCityName()).isEqualTo("Hanoi");
        assertThat(access.getLatitude()).isEqualTo(21.03);
        assertThat(access.getLongitude()).isEqualTo(105.85);
        assertThat(access.getTimeZone()).isEqualTo("Asia/Bangkok");
        assertThat(access.getIsp()).isEqualTo("Viettel");
        assertThat(access.getLocationSource()).isEqualTo(IpLocation.SOURCE_GEOIP);
    }

    @Test
    void applyLocationWithNoResultKeepsTheRowPending() {
        CanaryAccess access = access("203.113.1.1");

        access.applyLocation(null);

        assertThat(access.getLocationSource()).isEqualTo(IpLocation.SOURCE_PENDING);
        assertThat(access.getCountryCode()).isNull();
    }
}
