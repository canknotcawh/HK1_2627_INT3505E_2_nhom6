package com.soa.gr6.lms.service.support;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class IpLocationTest {

    @Test
    void ipv4AddressWithoutColonIsDetected() {
        assertThat(IpLocation.versionOf("203.113.1.1")).isEqualTo("IPv4");
    }

    @Test
    void ipv6AddressWithDoubleColonIsDetected() {
        assertThat(IpLocation.versionOf("2001:db8::1")).isEqualTo("IPv6");
        assertThat(IpLocation.versionOf("::1")).isEqualTo("IPv6");
    }

    @Test
    void emptyOrMissingAddressHasNoVersion() {
        assertThat(IpLocation.versionOf(null)).isNull();
        assertThat(IpLocation.versionOf("")).isNull();
        assertThat(IpLocation.versionOf("   ")).isNull();
    }
}
