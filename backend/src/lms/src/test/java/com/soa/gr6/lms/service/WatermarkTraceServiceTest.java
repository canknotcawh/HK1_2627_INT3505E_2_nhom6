package com.soa.gr6.lms.service;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class WatermarkTraceServiceTest {

    @Test
    void exactCodeIsFull() {
        assertThat(WatermarkTraceService.codeMatch("Dkt4Zq", List.of("Dkt4Zq"))).isEqualTo("FULL");
    }

    @Test
    void cutOffCodeIsPartialIgnoringCase() {
        assertThat(WatermarkTraceService.codeMatch("Dkt4Zq", List.of("dkt"))).isEqualTo("PARTIAL");
    }

    @Test
    void fragmentFromTheTailOfTheCodeIsPartial() {
        assertThat(WatermarkTraceService.codeMatch("1LrDkt", List.of("Dkt"))).isEqualTo("PARTIAL");
    }

    @Test
    void tooShortOrDifferentCodeDoesNotMatch() {
        assertThat(WatermarkTraceService.codeMatch("Dkt4Zq", List.of("Dk", "Xyz"))).isEqualTo("NONE");
    }
}
