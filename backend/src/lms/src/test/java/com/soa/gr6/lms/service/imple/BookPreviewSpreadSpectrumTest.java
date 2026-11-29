package com.soa.gr6.lms.service.imple;

import org.apache.pdfbox.Loader;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.UUID;
import java.util.stream.IntStream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.data.Offset.offset;

class BookPreviewSpreadSpectrumTest {
    private static final String KEY = "v5-golden-test-key-0123456789abcd";
    private static final UUID BOOK = UUID.fromString("12345678-1234-5678-9abc-def012345678");
    private static final String MASTER = "0123456789abcdef".repeat(4);
    private static final String SESSION = "13f0124f6a50";
    private static final UUID CANONICAL = UUID.fromString("87654321-4321-8765-9abc-def012345678");

    @Test
    void regeneratesGoldenSeedAndGaussianSequence() {
        var sequence = new SpreadSpectrumSequence(KEY.getBytes(StandardCharsets.UTF_8));
        byte[] seed = sequence.seed("fingerprint", BookPreviewSpreadSpectrum.CONFIG, BOOK, MASTER, SESSION, 7, 2, 5);
        assertThat(HexFormat.of().formatHex(seed))
                .isEqualTo("f4265d6d44af63226f0cf66d35f866bafd744ba57a07d0c73cd2beee1e8bd7d5");
        assertThat(SpreadSpectrumSequence.gaussian(seed, 4))
                .containsExactly(new double[]{-0.0140058149870132, 0.30746667574768977,
                        -0.6902111188186898, -0.26458895516621955}, offset(1e-15));
        var first = new BookPreviewSpreadSpectrum(KEY, "test-1");
        var restarted = new BookPreviewSpreadSpectrum(KEY, "test-1");
        var context = new BookPreviewSpreadSpectrum.Context(BOOK, MASTER, SESSION, 7, CANONICAL);
        var nextSession = new BookPreviewSpreadSpectrum.Context(BOOK, MASTER, "23f0124f6a51", 7, CANONICAL);
        assertThat(first.fingerprint(context, 2, 5)).hasSize(1024)
                .isEqualTo(restarted.fingerprint(context, 2, 5))
                .isNotEqualTo(first.fingerprint(nextSession, 2, 5))
                .isNotEqualTo(first.fingerprint(context, 2, 6));
        assertThat(sequence.seed("fingerprint", "other-config", BOOK, MASTER, SESSION, 7, 2, 5)).isNotEqualTo(seed);
    }

    @Test
    void reconstructsBothHaarLevels() {
        double[] original = IntStream.range(0, SpreadSpectrumHaar.SIZE * SpreadSpectrumHaar.SIZE)
                .mapToDouble(index -> (index * 17 % 256) / 3.0).toArray();
        double[] coefficients = original.clone();
        SpreadSpectrumHaar.forward(coefficients);
        assertThat(coefficients).isNotEqualTo(original);
        SpreadSpectrumHaar.inverse(coefficients);
        assertThat(coefficients).containsExactly(original, offset(1e-12));
    }

    @Test
    @EnabledIfEnvironmentVariable(named = "V5_TEST_PDF_DIRECTORY", matches = ".+")
    void issuesRealPdfPagesWithStableLayoutAndVerifiedQr() throws Exception {
        Path directory = Path.of(System.getenv("V5_TEST_PDF_DIRECTORY"));
        verifyBook(directory, "58869ca5-a37f-44f3-8938-678730ccd876", 1, 170, 340);
        verifyBook(directory, "08c4cc3c-e761-4800-aa24-cfe8eb04f287", 1, 15, 30);
    }

    private static void verifyBook(Path directory, String bookId, int... pages) throws Exception {
        var encoder = new BookPreviewSpreadSpectrum(KEY, "test-1");
        var restarted = new BookPreviewSpreadSpectrum(KEY, "test-1");
        try (var pdf = Loader.loadPDF(directory.resolve(bookId + ".pdf").toFile())) {
            for (int page : pages) {
                var canonical = BookPreviewImages.renderPage(pdf, page - 1);
                var context = new BookPreviewSpreadSpectrum.Context(UUID.fromString(bookId), MASTER, SESSION, page, CANONICAL);
                var next = new BookPreviewSpreadSpectrum.Context(context.book(), MASTER, "23f0124f6a51", page, CANONICAL);
                var embedded = encoder.embed(canonical, context);
                if (page == 1) {
                    assertThat(restarted.embed(canonical, next).blocks()).isEqualTo(embedded.blocks());
                    assertThat(embedded.blocks()).allSatisfy(block -> assertThat(block.sites()).allSatisfy(site -> {
                        int support = site.index() < 512 ? 2 : 4;
                        int x = block.x() + site.coefficient() % SpreadSpectrumHaar.SIZE % (SpreadSpectrumHaar.SIZE / support) * support;
                        int y = block.y() + site.coefficient() / SpreadSpectrumHaar.SIZE % (SpreadSpectrumHaar.SIZE / support) * support;
                        assertThat(x + support).isLessThanOrEqualTo(canonical.getWidth());
                        assertThat(y + support).isLessThanOrEqualTo(canonical.getHeight());
                    }));
                }
                byte[] png = BookPreviewImages.distributeSpreadSpectrum(canonical, encoder, context);
                var raster = ImageIO.read(new ByteArrayInputStream(png));
                assertThat(raster.getHeight()).isEqualTo(canonical.getHeight() + BookPreviewImages.FOOTER_HEIGHT);
                var afterQr = raster.getSubimage(0, 0, canonical.getWidth(), canonical.getHeight());
                var qrRegions = new ArrayList<>(BookPreviewQrMarks.scan(raster, null, 0, 0).regions());
                var qr = PreviewQrDecoder.qrEvidence(qrRegions);
                if (qr == null) {
                    qrRegions.addAll(BookPreviewQrMarks.scanWithChromaCompensation(raster));
                    qr = PreviewQrDecoder.qrEvidence(qrRegions);
                }
                boolean standaloneQr = qr != null;
                if (!standaloneQr) {
                    qr = PreviewQrDecoder.qrEvidence(BookPreviewQrMarks.readAligned(afterQr, embedded.image(), page,
                            box -> true));
                }
                assertThat(qr).isNotNull();
                assertThat(qr.fingerprint()).isEqualTo(SESSION);
                assertThat(qr.regions()).allSatisfy(region -> assertThat(region.pageNumber()).isEqualTo(page));
                var score = encoder.verify(afterQr, embedded.blocks(), context);
                var before = metrics(canonical, embedded.image());
                var after = metrics(canonical, afterQr);
                assertThat(after.psnr()).isGreaterThan(29);
                assertThat(after.ssim()).isGreaterThan(0.95);
                System.out.printf("V5 %s page %d: cosine=%.4f blocks=%d coefficients=%d clipping=%.4f%% "
                                + "PSNR=%.2f/%.2f dB SSIM=%.4f/%.4f (before/after QR) QR=%s%n",
                        bookId, page, score.cosine(), score.blocks(), score.coefficients(), embedded.clipping() * 100,
                        before.psnr(), after.psnr(), before.ssim(), after.ssim(),
                        standaloneQr ? "standalone" : "reference-assisted");
            }
        }
    }

    private static Quality metrics(BufferedImage original, BufferedImage marked) {
        int w = original.getWidth(), h = original.getHeight();
        int[] a = original.getRGB(0, 0, w, h, null, 0, w);
        int[] b = marked.getRGB(0, 0, w, h, null, 0, w);
        long squaredError = 0;
        for (int i = 0; i < a.length; i++) {
            for (int shift = 0; shift < 24; shift += 8) {
                int diff = (a[i] >>> shift & 255) - (b[i] >>> shift & 255);
                squaredError += diff * diff;
            }
        }
        double ssim = 0;
        int windows = 0;
        double c1 = Math.pow(0.01 * 255, 2), c2 = Math.pow(0.03 * 255, 2);
        for (int y = 0; y + 8 <= h; y += 8) {
            for (int x = 0; x + 8 <= w; x += 8) {
                double sumA = 0, sumB = 0, squaresA = 0, squaresB = 0, product = 0;
                for (int dy = 0; dy < 8; dy++) {
                    for (int dx = 0; dx < 8; dx++) {
                        int i = (y + dy) * w + x + dx;
                        double va = luminance(a[i]), vb = luminance(b[i]);
                        sumA += va;
                        sumB += vb;
                        squaresA += va * va;
                        squaresB += vb * vb;
                        product += va * vb;
                    }
                }
                double ma = sumA / 64, mb = sumB / 64;
                double va = squaresA / 64 - ma * ma, vb = squaresB / 64 - mb * mb;
                double cov = product / 64 - ma * mb;
                ssim += (2 * ma * mb + c1) * (2 * cov + c2) / ((ma * ma + mb * mb + c1) * (va + vb + c2));
                windows++;
            }
        }
        return new Quality(10 * Math.log10(255.0 * 255 * a.length * 3 / squaredError), ssim / windows);
    }

    private static double luminance(int rgb) {
        return (299 * (rgb >>> 16 & 255) + 587 * (rgb >>> 8 & 255) + 114 * (rgb & 255)) / 1000.0;
    }

    private record Quality(double psnr, double ssim) {}
}
