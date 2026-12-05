package com.soa.gr6.lms.service;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class ComplaintServiceTest {

    private static byte[] padded(int... head) {
        byte[] data = new byte[32];
        for (int i = 0; i < head.length; i++) {
            data[i] = (byte) head[i];
        }
        return data;
    }

    @Test
    void recognisesImagesByMagicBytes() {
        assertThat(ComplaintService.sniffImageType(padded(0x89, 'P', 'N', 'G'))).isEqualTo("image/png");
        assertThat(ComplaintService.sniffImageType(padded(0xFF, 0xD8, 0xFF))).isEqualTo("image/jpeg");
        assertThat(ComplaintService.sniffImageType(padded('R', 'I', 'F', 'F', 0, 0, 0, 0, 'W', 'E', 'B', 'P')))
                .isEqualTo("image/webp");
    }

    @Test
    void rejectsOtherContentAndOversizedFiles() {
        assertThat(ComplaintService.sniffImageType(padded('%', 'P', 'D', 'F'))).isNull();
        assertThat(ComplaintService.sniffImageType(null)).isNull();
        assertThat(ComplaintService.sniffImageType(new byte[ComplaintService.MAX_IMAGE_BYTES + 1])).isNull();
    }
}
