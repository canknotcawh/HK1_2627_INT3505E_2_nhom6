package com.soa.gr6.lms.service.imple;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.awt.image.BufferedImage;
import java.util.List;

import org.junit.jupiter.api.Test;

import com.soa.gr6.lms.dto.BookPreviewAnalysisResponse.Cell;
import com.soa.gr6.lms.dto.BookPreviewAnalysisResponse.Region;

class PreviewQrDecoderTest {
    private static final String CODE = "0123456789ab";

    @Test
    void requiresDistinctQrLocationsAndRejectsConflictingFingerprints() {
        var first = new Region(0, 0, 40, 40, CODE, 1, 0, new Cell(1, 1), null, true);
        var second = new Region(40, 0, 40, 40, CODE, 1, 1, new Cell(1, 2), null, true);
        var conflict = new Region(0, 40, 40, 40, "aaaaaaaaaaaa", 1, 0, new Cell(2, 1), null, true);
        assertNull(PreviewQrDecoder.qrEvidence(List.of(first, first)));
        assertNull(PreviewQrDecoder.qrEvidence(List.of(first, second, conflict)));
        assertEquals(2, PreviewQrDecoder.qrEvidence(List.of(first, first, second)).regions().size());
    }

    @Test
    void recoversQrLocationsAfterBlueTintShiftsTheChromaThreshold() throws Exception {
        var page = blank(660);
        BookPreviewQrMarks.draw(page, CODE, 6);
        for (int y = 0; y < page.getHeight(); y++) {
            for (int x = 0; x < page.getWidth(); x++) page.setRGB(x, y, page.getRGB(x, y) + 8);
        }
        assertTrue(BookPreviewQrMarks.read(page).isEmpty());
        var recovered = PreviewQrDecoder.qrEvidence(BookPreviewQrMarks.scanWithChromaCompensation(page));
        assertNotNull(recovered);
        assertEquals(CODE, recovered.fingerprint());
    }

    private static BufferedImage blank(int size) {
        var image = new BufferedImage(size, size, BufferedImage.TYPE_INT_ARGB);
        int[] pixels = new int[size * size];
        java.util.Arrays.fill(pixels, 0xffaaaaaa);
        image.setRGB(0, 0, size, size, pixels, 0, size);
        return image;
    }
}
