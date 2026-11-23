package com.soa.gr6.lms.service.imple;

import com.soa.gr6.lms.dto.BookPreviewAnalysisResponse.Status;
import org.junit.jupiter.api.Test;

import javax.imageio.ImageIO;
import java.awt.Color;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class BookPreviewDwtTest {
    static final String KEY = "public benchmark fixture key, never use for deployment";
    static final String TOKEN = "da307983b1a5";
    private final BookPreviewDwt dwt = new BookPreviewDwt(KEY);

    @Test
    void recoversFromOneCompleteTileAtAnArbitraryCropOffset() {
        var page = page(411, 420);
        dwt.draw(page, TOKEN, 19);
        var cropped = page.getSubimage(43, 71, 228, 223);
        var result = dwt.read(cropped, true);
        assertThat(result.tokens()).containsExactly(TOKEN);
        assertThat(result.regions()).anySatisfy(region -> {
            assertThat(region.fingerprint()).isEqualTo(TOKEN);
            assertThat(region.pageNumber()).isEqualTo(19);
            assertThat(region.x()).isEqualTo(85);
            assertThat(region.y()).isEqualTo(57);
            assertThat(region.cell().row()).isEqualTo(2);
            assertThat(region.cell().column()).isEqualTo(2);
        });
        assertThat(dwt.read(page.getSubimage(100, 100, 127, 127), true).tokens()).isEmpty();
    }

    @Test
    void rejectsCleanPagesAndMarksFromAnotherKey() {
        var page = page(300, 300);
        assertThat(dwt.read(page, true).tokens()).isEmpty();
        dwt.draw(page, TOKEN, 1);
        assertThat(new BookPreviewDwt(KEY + "another").read(page, true).tokens()).isEmpty();
        assertThatThrownBy(() -> new BookPreviewDwt("short")).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void usesReedSolomonToRepairDamagedCodewords() {
        var page = page(128, 128);
        dwt.draw(page, TOKEN, 1);
        var intact = page.getRGB(0, 0, 128, 128, null, 0, 128);
        // Turn altered 4x4 coefficients back into a flat tile until one payload bit is damaged.
        for (int y = 0; y < 128; y += 4) {
            for (int x = 0; x < 128; x += 4) {
                for (int row = 0; row < 4; row++) {
                    for (int col = 0; col < 4; col++) page.setRGB(x + col, y + row, 0xffffffff);
                }
                if (dwt.bitErrors(page, 0, 0, TOKEN, 1, 1, 1) > 0) {
                    assertThat(dwt.read(page, false).regions()).singleElement().satisfies(mark -> {
                        assertThat(mark.fingerprint()).isEqualTo(TOKEN);
                        assertThat(mark.correctedCodewords()).isEqualTo(1);
                    });
                    return;
                }
                page.setRGB(0, 0, 128, 128, intact, 0, 128);
            }
        }
        throw new AssertionError("No payload bit could be damaged");
    }

    @Test
    void detectsBothLayersAndDetectsConflictsWithoutChoosingAToken() throws Exception {
        var clean = page(600, 640);
        byte[] png = BookPreviewImages.distribute(clean, TOKEN, 1, dwt, true);
        var hybrid = ImageIO.read(new ByteArrayInputStream(png));
        assertThat(BookPreviewImages.readTrace(new ByteArrayInputStream(png)).fingerprint()).isEqualTo(TOKEN);
        assertThat(dwt.read(hybrid, true).tokens()).containsExactly(TOKEN);
        assertThat(BookPreviewServiceImpl.verificationStatus(List.of(TOKEN), dwt.read(hybrid, false).tokens()))
                .isEqualTo(Status.MATCH);

        var mixed = page(600, 640);
        dwt.draw(mixed, TOKEN, 1);
        BookPreviewQrMarks.draw(mixed, "ff11bb99e099", 1);
        var qr = BookPreviewQrMarks.read(mixed).stream().map(BookPreviewQrMarks.Mark::fingerprint).distinct().toList();
        assertThat(BookPreviewServiceImpl.verificationStatus(qr, dwt.read(mixed, false).tokens())).isEqualTo(Status.CONFLICT);
        assertThat(BookPreviewServiceImpl.verificationStatus(qr, List.of())).isEqualTo(Status.QR_ONLY);
        assertThat(BookPreviewServiceImpl.verificationStatus(List.of(), List.of(TOKEN))).isEqualTo(Status.DWT_ONLY);
        assertThat(BookPreviewServiceImpl.verificationStatus(List.of(), List.of())).isEqualTo(Status.NOT_DETECTED);
    }

    @Test
    void recoversQrWithCanonicalSubtractionOnACoherentColorBackground() throws Exception {
        var original = page(420, 420);
        var graphics = original.createGraphics();
        graphics.setColor(new Color(30, 140, 220));
        graphics.fillRect(0, 0, 420, 420);
        graphics.dispose();
        var marked = new BufferedImage(420, 420, BufferedImage.TYPE_INT_RGB);
        marked.setRGB(0, 0, 420, 420, original.getRGB(0, 0, 420, 420, null, 0, 420), 0, 420);
        BookPreviewQrMarks.draw(marked, TOKEN, 7);
        assertThat(BookPreviewQrMarks.read(marked)).isEmpty();
        var scan = BookPreviewQrMarks.scan(marked, original, 0, 0);
        assertThat(scan.regions()).anySatisfy(region -> {
            assertThat(region.fingerprint()).isEqualTo(TOKEN);
            assertThat(region.width()).isGreaterThan(20);
            assertThat(region.pageNumber()).isEqualTo(7);
        });
    }

    @Test
    void failsClosedWhenTheRequiredTileCannotFit() {
        assertThatThrownBy(() -> BookPreviewImages.distribute(page(127, 700), TOKEN, 1, dwt, true))
                .isInstanceOf(java.io.IOException.class).hasMessageContaining("DWT verification");
    }

    static BufferedImage page(int width, int height) {
        var image = new BufferedImage(width, height, BufferedImage.TYPE_INT_RGB);
        var graphics = image.createGraphics();
        graphics.setColor(Color.WHITE);
        graphics.fillRect(0, 0, width, height);
        graphics.dispose();
        return image;
    }
}
