package com.soa.gr6.lms.service.imple;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.awt.image.BufferedImage;
import java.util.List;

import org.junit.jupiter.api.Test;

import com.soa.gr6.lms.dto.BookPreviewAnalysisResponse.Cell;
import com.soa.gr6.lms.dto.BookPreviewAnalysisResponse.Region;

class PageDwtDecoderTest {
    private static final String CODE = "0123456789ab";
    private final BookPreviewDwt dwt = new BookPreviewDwt("test-only-key-of-at-least-32-bytes");

    @Test
    void votesPerBitWithBranchWeightsAndAuthenticatesTheResult() {
        var good = blank(128);
        dwt.draw(good, CODE, 6);
        var empty = blank(128);
        var voted = dwt.voteBlock(List.of(dwt.votePlane(empty, .1), dwt.votePlane(good, .4),
                dwt.votePlane(good, .35), dwt.votePlane(empty, .15)), 0, 0);

        assertNotNull(voted);
        assertEquals(CODE, voted.region().fingerprint());
        assertEquals(6, voted.region().pageNumber().intValue());
        assertEquals(1, voted.region().cell().column());
        assertTrue(voted.agreement() > .8 && voted.agreement() < 1);
        assertNull(dwt.voteBlock(List.of(dwt.votePlane(good, .5), dwt.votePlane(empty, .5)), 0, 0));
    }

    @Test
    void correctsVotedCodewordErrorsBeforeVerifyingHmac() {
        var image = blank(128);
        dwt.draw(image, CODE, 6);
        int affectedBits = 0;

        for (int y = 0; y < 128 && affectedBits < 3; y += 4) {
            for (int x = 0; x < 128 && affectedBits < 3; x += 4) {
                var saved = image.getRGB(x, y, 4, 4, null, 0, 4);
                int[] flat = new int[16];
                java.util.Arrays.fill(flat, 0xffaaaaaa);
                image.setRGB(x, y, 4, 4, flat, 0, 4);
                int errors = dwt.bitErrors(image, 0, 0, CODE, 6, 1, 1);
                if (errors == affectedBits + 1) affectedBits++;
                else image.setRGB(x, y, 4, 4, saved, 0, 4);
            }
        }
        assertEquals(3, affectedBits);
        var voted = dwt.voteBlock(List.of(dwt.votePlane(image, 1)), 0, 0);
        assertNotNull(voted);
        assertEquals(CODE, voted.region().fingerprint());
        assertTrue(voted.region().correctedCodewords() >= 1 && voted.region().correctedCodewords() <= affectedBits);
    }

    @Test
    void neverDecodesBlocksWithMissingPixelsAfterResampling() {
        var source = blank(256);
        source.setRGB(101, 101, 0);
        assertTrue(PageDwtDecoder.fullyCovered(blank(128), 0, 0));
        var projected = PageDwtDecoder.toPreviewRaster(source, 128, 128);
        assertEquals(0, projected.getRGB(50, 50) >>> 24);
        assertFalse(PageDwtDecoder.fullyCovered(projected, 0, 0));
    }

    @Test
    void requiresDistinctQrLocationsAndRejectsConflictingFingerprints() {
        var first = new Region(0, 0, 40, 40, CODE, 1, 0, new Cell(1, 1), null, true);
        var second = new Region(40, 0, 40, 40, CODE, 1, 1, new Cell(1, 2), null, true);
        var conflict = new Region(0, 40, 40, 40, "aaaaaaaaaaaa", 1, 0, new Cell(2, 1), null, true);
        assertNull(PageDwtDecoder.qrEvidence(List.of(first, first)));
        assertNull(PageDwtDecoder.qrEvidence(List.of(first, second, conflict)));
        assertEquals(2, PageDwtDecoder.qrEvidence(List.of(first, first, second)).regions().size());
    }

    @Test
    void recoversQrLocationsAfterBlueTintShiftsTheChromaThreshold() throws Exception {
        var page = blank(660);
        BookPreviewQrMarks.draw(page, CODE, 6);
        for (int y = 0; y < page.getHeight(); y++) {
            for (int x = 0; x < page.getWidth(); x++) page.setRGB(x, y, page.getRGB(x, y) + 8);
        }
        assertTrue(BookPreviewQrMarks.read(page).isEmpty());
        var recovered = PageDwtDecoder.qrEvidence(BookPreviewQrMarks.scanWithChromaCompensation(page));
        assertNotNull(recovered);
        assertEquals(CODE, recovered.fingerprint());
    }

    @Test
    void correlatesAnAttenuatedDwtAcrossBlocksAndRejectsCleanOrUnissuedEvidence() {
        int size = 512;
        var original = new BufferedImage(size, size, BufferedImage.TYPE_INT_RGB);
        var marked = new BufferedImage(size, size, BufferedImage.TYPE_INT_RGB);
        int[] white = new int[size * size];
        java.util.Arrays.fill(white, 0xffffffff);
        original.setRGB(0, 0, size, size, white, 0, size);
        marked.setRGB(0, 0, size, size, white, 0, size);
        dwt.draw(marked, CODE, 6);

        var clean = new BufferedImage(size, size, BufferedImage.TYPE_INT_ARGB);
        var observed = new BufferedImage(size, size, BufferedImage.TYPE_INT_ARGB);
        var random = new java.util.Random(6);
        for (int y = 0; y < size; y++) {
            for (int x = 0; x < size; x++) {
                int background = 230 + random.nextInt(5);
                int green = (marked.getRGB(x, y) >>> 8) & 255;
                clean.setRGB(x, y, 0xff000000 | (background << 8));
                observed.setRGB(x, y, 0xff000000 | ((background + (green - 255) / 3) << 8));
            }
        }
        var candidates = List.of("aaaaaaaaaaaa", CODE, "bbbbbbbbbbbb");
        var matched = PageDwtReferenceMatcher.match(dwt, observed, original, 6, candidates);
        assertNotNull(matched);
        assertEquals(CODE, matched.fingerprint());
        assertNull(PageDwtReferenceMatcher.match(dwt, clean, original, 6, candidates));
        assertNull(PageDwtReferenceMatcher.match(dwt, observed, original, 6, List.of("aaaaaaaaaaaa")));
    }

    private static BufferedImage blank(int size) {
        var image = new BufferedImage(size, size, BufferedImage.TYPE_INT_ARGB);
        int[] pixels = new int[size * size];
        java.util.Arrays.fill(pixels, 0xffaaaaaa);
        image.setRGB(0, 0, size, size, pixels, 0, size);
        return image;
    }
}
