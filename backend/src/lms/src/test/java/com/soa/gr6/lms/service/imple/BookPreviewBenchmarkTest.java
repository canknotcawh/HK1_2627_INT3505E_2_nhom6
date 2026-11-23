package com.soa.gr6.lms.service.imple;

import com.soa.gr6.lms.dto.BookPreviewAnalysisResponse.Status;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;

import javax.imageio.IIOImage;
import javax.imageio.ImageIO;
import javax.imageio.ImageWriteParam;
import java.awt.Color;
import java.awt.Font;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Random;
import java.util.TreeSet;

import static org.assertj.core.api.Assertions.assertThat;

@EnabledIfSystemProperty(named = "preview.benchmark", matches = "true")
class BookPreviewBenchmarkTest {
    private static final int WIDTH = 960;
    private static final int HEIGHT = 1184;
    private static final int PAGE = 1;
    private static final String[] NAMES = {"text", "illustrated", "scan"};
    private static final String[] TOKENS = {"da307983b1a5", "fa4a4bc68951", "42b221d95e47"};
    private static final String CONFLICT_TOKEN = "a23456789fde";
    private static final BookPreviewDwt DWT = new BookPreviewDwt(BookPreviewDwtTest.KEY);

    @Test
    void benchmark() throws Exception {
        Path out = Files.createDirectories(Path.of("target", "preview-benchmark"));
        var samples = new ArrayList<Sample>();
        for (int i = 0; i < NAMES.length; i++) {
            var clean = fixture(i);
            ImageIO.write(clean, "png", out.resolve(NAMES[i] + "-canonical.png").toFile());
            for (Mode mode : Mode.values()) {
                long start = System.nanoTime();
                byte[] png = BookPreviewImages.distribute(clean, TOKENS[i], PAGE, mode.dwt ? DWT : null, mode.qr);
                double embeddingMs = msSince(start);
                var marked = ImageIO.read(new ByteArrayInputStream(png));
                Files.write(out.resolve(NAMES[i] + "-" + mode + ".png"), png);
                samples.add(new Sample(NAMES[i], TOKENS[i], mode, clean, marked, png.length, embeddingMs));
            }
        }
        boolean screenshots = System.getProperty("preview.benchmark.browser", "false").equals("true");
        if (screenshots) {
            var process = new ProcessBuilder(System.getProperty("preview.benchmark.python", "python"),
                    "../../../dev/preview-watermark/capture-benchmark.py", out.toString()).inheritIO().start();
            assertThat(process.waitFor()).as("browser screenshot capture").isZero();
        }

        var text = new StringBuilder("""
                # Benchmark watermark QR + DWT

                Bộ mẫu cố định gồm ba trang tổng hợp %dx%d (văn bản, minh họa màu và nhiễu kiểu scan),
                mỗi trang dùng cùng một token cho ba chế độ. Kết quả từ một lần chạy cục bộ với Java %s.
                Bảng biến đổi dùng decoder blind và chỉ tính token khớp khi mọi token thu được đều đúng.
                BER DWT đo trên codeword trước ECC ở một vùng có tọa độ gốc đã biết, kể cả khi pilot thất bại.
                PSNR RGB và SSIM độ sáng theo cửa sổ 8×8 đo phần thân trang, loại footer dùng chung.
                Thời gian nhúng gồm xác minh ảnh cuối và mã hóa PNG, thời gian giải mã gồm tìm kiếm offset.

                ## Ảnh phân phối

                | Chế độ | QR blind | QR có Canonical | DWT blind | PSNR (dB) | SSIM | Nhúng (ms) | PNG (KiB) |
                | --- | ---: | ---: | ---: | ---: | ---: | ---: | ---: |
                """.formatted(WIDTH, HEIGHT, Runtime.version().feature()));
        for (Mode mode : Mode.values()) qualityRow(text, samples.stream().filter(s -> s.mode == mode).toList());

        text.append("""

                ## Biến đổi và đối chứng

                Mỗi ô ghi số ảnh khôi phục đúng token trên số ảnh có dữ liệu, thời gian giải mã trung bình,
                và BER nếu có lưới pixel tương ứng. Với ảnh sạch, tử số là số dương tính giả.
                Với ảnh xung đột, tử số là số ảnh trả đúng CONFLICT.

                | Biến đổi | QR_ONLY | DWT_ONLY | HYBRID |
                | --- | --- | --- | --- |
                """);
        addRow(text, "Original", samples, Sample::marked, 0, 0, false, false);
        if (screenshots) {
            addRow(text, "Screenshot Chromium 1:1", samples, sample -> ImageIO.read(
                    out.resolve(sample.name + "-" + sample.mode + "-screenshot.png").toFile()), 0, 0, false, false);
        } else {
            text.append("| Screenshot Chromium | — | — | — |\n");
        }
        for (int quality : new int[] {90, 70, 50}) {
            addRow(text, "JPEG Q" + quality, samples, sample -> jpeg(sample.marked, quality), 0, 0, false, false);
        }
        for (int scale : new int[] {75, 50, 25}) {
            addRow(text, "Resize " + scale + "%", samples, sample -> resize(sample.marked, scale), -1, -1, false, false);
        }
        for (int percent : new int[] {50, 25, 10, 5}) {
            addRow(text, "Crop " + percent + "% diện tích", samples,
                    sample -> crop(sample.marked, percent, 0, 0), 0, 0, false, false);
        }
        addRow(text, "Offset crop 25% tại (73, 59)", samples, sample -> crop(sample.marked, 25, 73, 59),
                55, 69, false, false);
        for (int degrees : new int[] {1, 3, 5}) {
            addRow(text, "Rotate " + degrees + "°", samples, sample -> rotate(sample.marked, degrees), -1, -1, false, false);
        }
        String phoneDir = System.getenv("PREVIEW_BENCH_PHONE_DIRECTORY");
        if (phoneDir == null || phoneDir.isBlank()) {
            text.append("| Phone capture thực tế | — | — | — |\n");
        } else {
            addRow(text, "Phone capture thực tế", samples, sample -> {
                Path image = Path.of(phoneDir, sample.name + "-" + sample.mode + ".jpg");
                return Files.isRegularFile(image) ? ImageIO.read(image.toFile()) : null;
            }, -1, -1, false, false);
        }
        addRow(text, "Negative · ảnh sạch", samples, Sample::clean, -1, -1, true, false);
        addRow(text, "Conflict · QR và DWT khác token", samples, sample -> {
            if (sample.mode != Mode.HYBRID) return null;
            var mixed = copy(sample.clean);
            DWT.draw(mixed, sample.token, PAGE);
            BookPreviewQrMarks.draw(mixed, CONFLICT_TOKEN, PAGE);
            return mixed;
        }, -1, -1, false, true);

        text.append("""

                ## Thử nghiệm wavelet và kích thước vùng

                Cùng khóa, payload và ba trang thử. Ô gốc, offset crop và JPEG ghi số trang đọc đúng.
                Offset crop 25% giữ nguyên mật độ pixel tại (73, 59).

                | Wavelet / băng | Vùng (px) | Bước QIM | Gốc | Offset crop | JPEG Q90 | PSNR (dB) |
                | --- | ---: | ---: | ---: | ---: | ---: | ---: |
                """);
        var waveletSamples = samples.stream().filter(s -> s.mode == Mode.DWT_ONLY).toList();
        for (var kernel : BookPreviewDwt.Kernel.values()) {
            for (int tile : kernel == BookPreviewDwt.Kernel.HAAR_2_HL ? new int[] {128, 256, 512} : new int[] {128}) {
                sweepRow(text, waveletSamples, kernel, tile, 40);
            }
        }
        for (int step : new int[] {60, 80, 100, 120}) {
            sweepRow(text, waveletSamples, BookPreviewDwt.Kernel.HAAR_2_HL, 128, step);
        }
        text.append("""

                Kết quả có tính mô tả cho bộ mẫu này. Độ bền theo thiết bị, trang thật, thay đổi tỷ lệ,
                xoay và phối cảnh cần dữ liệu bổ sung. Ảnh chụp điện thoại phải đến từ thiết bị thật.
                """);
        Files.writeString(out.resolve("report.md"), text);
    }

    private static void qualityRow(StringBuilder report, List<Sample> samples) {
        int qr = 0, referenced = 0, wavelet = 0;
        double psnr = 0, ssim = 0, runtime = 0, size = 0;
        for (var sample : samples) {
            var body = sample.marked.getSubimage(0, 0, WIDTH, HEIGHT);
            if (qrTokens(sample.marked).equals(List.of(sample.token))) qr++;
            if (BookPreviewQrMarks.scan(body, sample.clean, 0, 0).marks().stream()
                    .map(BookPreviewQrMarks.Mark::fingerprint).distinct().toList().equals(List.of(sample.token))) referenced++;
            if (DWT.read(body, false).tokens().equals(List.of(sample.token))) wavelet++;
            double[] scores = quality(sample.clean, body);
            psnr += scores[0];
            ssim += scores[1];
            runtime += sample.embeddingMs;
            size += sample.bytes / 1024.0;
        }
        int n = samples.size();
        row(report, "| %s | %d/%d | %d/%d | %d/%d | %.2f | %.5f | %.1f | %.1f |%n",
                samples.getFirst().mode, qr, n, referenced, n, wavelet, n, psnr / n, ssim / n, runtime / n, size / n);
    }

    private static void addRow(StringBuilder report, String name, List<Sample> samples, Transform transform,
                               int tileX, int tileY, boolean negative, boolean conflict) throws Exception {
        report.append("| ").append(name).append(" |");
        for (Mode mode : Mode.values()) {
            int correct = 0, count = 0, errorBits = 0, totalBits = 0;
            double elapsed = 0;
            for (var sample : samples) {
                if (sample.mode != mode) continue;
                var image = transform.apply(sample);
                if (image == null) continue;
                count++;
                long start = System.nanoTime();
                var qr = mode.qr ? qrTokens(image) : List.<String>of();
                var wavelet = mode.dwt ? DWT.read(image, true).tokens() : List.<String>of();
                elapsed += msSince(start);
                var tokens = new TreeSet<>(qr);
                tokens.addAll(wavelet);
                if (negative ? !tokens.isEmpty() : conflict
                        ? BookPreviewServiceImpl.verificationStatus(qr, wavelet) == Status.CONFLICT
                        : tokens.size() == 1 && tokens.contains(sample.token)) correct++;
                if (mode.dwt && tileX >= 0 && tileX + BookPreviewDwt.TILE <= image.getWidth()
                        && tileY + BookPreviewDwt.TILE <= image.getHeight()) {
                    int sourceRow = tileY == 0 ? 1 : 2;
                    int sourceColumn = tileX == 0 ? 1 : 2;
                    errorBits += DWT.bitErrors(image, tileX, tileY, sample.token, PAGE, sourceRow, sourceColumn);
                    totalBits += BookPreviewDwt.encodedBits();
                }
            }
            if (count == 0) report.append(" — |");
            else {
                row(report, " %d/%d · %.1f ms", correct, count, elapsed / count);
                if (totalBits > 0) row(report, " · BER %.1f%%", 100.0 * errorBits / totalBits);
                report.append(" |");
            }
        }
        report.append('\n');
    }

    private static void sweepRow(StringBuilder report, List<Sample> samples, BookPreviewDwt.Kernel kernel, int tile, int step) throws Exception {
        var trial = new BookPreviewDwt(BookPreviewDwtTest.KEY, tile, step, kernel);
        int intact = 0, cropped = 0, compressed = 0;
        double psnr = 0;
        for (var sample : samples) {
            var marked = copy(sample.clean);
            trial.draw(marked, sample.token, PAGE);
            if (trial.read(marked, false).tokens().equals(List.of(sample.token))) intact++;
            if (trial.read(crop(marked, 25, 73, 59), true).tokens().equals(List.of(sample.token))) cropped++;
            if (trial.read(jpeg(marked, 90), true).tokens().equals(List.of(sample.token))) compressed++;
            psnr += quality(sample.clean, marked)[0];
        }
        row(report, "| %s | %d | %d | %d/%d | %d/%d | %d/%d | %.2f |%n",
                kernel, tile, step, intact, samples.size(), cropped, samples.size(), compressed, samples.size(), psnr / samples.size());
    }

    private static BufferedImage fixture(int kind) {
        var image = BookPreviewDwtTest.page(WIDTH, HEIGHT);
        if (kind == 2) {
            var random = new Random(707);
            for (int y = 0; y < HEIGHT; y++) {
                for (int x = 0; x < WIDTH; x++) {
                    int gray = 239 + random.nextInt(15);
                    image.setRGB(x, y, gray * 0x010101);
                }
            }
        }
        var graphics = image.createGraphics();
        graphics.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
        graphics.setColor(Color.DARK_GRAY);
        graphics.setFont(new Font(Font.SERIF, Font.BOLD, 36));
        graphics.drawString("Preview benchmark · " + NAMES[kind], 60, 88);
        graphics.setFont(new Font(Font.SERIF, Font.PLAIN, 20));
        var words = List.of("A library lends collections to its readers.", "The second chapter revisits the earlier notes.",
                "Every sample includes text and margins.", "The catalogue describes the scope of the source.",
                "A footnote explains how the index was made.");
        for (int line = 0; line < 39; line++) {
            graphics.drawString(words.get((line + kind) % words.size()) + " " + (line + 1), 70, 125 + line * 25);
        }
        if (kind == 1) {
            Color[] colors = {new Color(45, 115, 170), new Color(170, 54, 63), new Color(226, 169, 54), new Color(48, 117, 86)};
            for (int i = 0; i < 7; i++) {
                graphics.setColor(colors[i % colors.length]);
                graphics.fillRoundRect(600 + 23 * (i % 2), 134 + 133 * i, 226, 112, 28, 28);
            }
        }
        graphics.dispose();
        return image;
    }

    private static BufferedImage copy(BufferedImage image) {
        var copy = new BufferedImage(image.getWidth(), image.getHeight(), BufferedImage.TYPE_INT_RGB);
        copy.setData(image.getData());
        return copy;
    }

    private static BufferedImage crop(BufferedImage image, int percent, int x, int y) {
        double scale = Math.sqrt(percent / 100.0);
        return image.getSubimage(x, y, (int) (WIDTH * scale), (int) (HEIGHT * scale));
    }

    private static BufferedImage resize(BufferedImage source, int percent) {
        int width = source.getWidth() * percent / 100;
        int height = source.getHeight() * percent / 100;
        var result = new BufferedImage(width, height, BufferedImage.TYPE_INT_RGB);
        var graphics = result.createGraphics();
        graphics.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
        graphics.drawImage(source, 0, 0, width, height, null);
        graphics.dispose();
        return result;
    }

    private static BufferedImage rotate(BufferedImage source, int degrees) {
        var result = BookPreviewDwtTest.page(source.getWidth(), source.getHeight());
        var graphics = result.createGraphics();
        graphics.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
        graphics.rotate(Math.toRadians(degrees), result.getWidth() / 2.0, result.getHeight() / 2.0);
        graphics.drawImage(source, 0, 0, null);
        graphics.dispose();
        return result;
    }

    private static BufferedImage jpeg(BufferedImage source, int quality) throws Exception {
        var writer = ImageIO.getImageWritersByFormatName("jpeg").next();
        var bytes = new ByteArrayOutputStream();
        try (var output = ImageIO.createImageOutputStream(bytes)) {
            writer.setOutput(output);
            var settings = writer.getDefaultWriteParam();
            settings.setCompressionMode(ImageWriteParam.MODE_EXPLICIT);
            settings.setCompressionQuality(quality / 100f);
            writer.write(null, new IIOImage(source, null, null), settings);
        } finally {
            writer.dispose();
        }
        return ImageIO.read(new ByteArrayInputStream(bytes.toByteArray()));
    }

    private static double[] quality(BufferedImage first, BufferedImage second) {
        int width = first.getWidth();
        int height = first.getHeight();
        long squared = 0;
        double ssim = 0;
        int windows = 0;
        double c1 = Math.pow(0.01 * 255, 2);
        double c2 = Math.pow(0.03 * 255, 2);
        var luminance = new double[] {0.0722, 0.7152, 0.2126};
        for (int top = 0; top + 8 <= height; top += 8) {
            for (int left = 0; left + 8 <= width; left += 8) {
                double x = 0, y = 0, xx = 0, yy = 0, xy = 0;
                for (int row = top; row < top + 8; row++) {
                    for (int column = left; column < left + 8; column++) {
                        int a = first.getRGB(column, row);
                        int b = second.getRGB(column, row);
                        double lx = 0, ly = 0;
                        for (int channel = 0; channel < 3; channel++) {
                            int ca = (a >>> (channel * 8)) & 255;
                            int cb = (b >>> (channel * 8)) & 255;
                            squared += (ca - cb) * (ca - cb);
                            lx += ca * luminance[channel];
                            ly += cb * luminance[channel];
                        }
                        x += lx; y += ly; xx += lx * lx; yy += ly * ly; xy += lx * ly;
                    }
                }
                x /= 64; y /= 64;
                double vx = xx / 64 - x * x;
                double vy = yy / 64 - y * y;
                double cov = xy / 64 - x * y;
                ssim += ((2 * x * y + c1) * (2 * cov + c2)) / ((x * x + y * y + c1) * (vx + vy + c2));
                windows++;
            }
        }
        return new double[] {10 * Math.log10(255 * 255 * (3.0 * width * height) / squared), ssim / windows};
    }

    private static List<String> qrTokens(BufferedImage image) {
        return BookPreviewQrMarks.read(image).stream().map(BookPreviewQrMarks.Mark::fingerprint).distinct().toList();
    }

    private static double msSince(long start) {
        return (System.nanoTime() - start) / 1_000_000.0;
    }

    private static void row(StringBuilder report, String format, Object... args) {
        report.append(String.format(Locale.ROOT, format, args));
    }

    private interface Transform {
        BufferedImage apply(Sample sample) throws Exception;
    }

    private record Sample(String name, String token, Mode mode, BufferedImage clean, BufferedImage marked,
                          int bytes, double embeddingMs) {}

    private enum Mode {
        QR_ONLY(true, false), DWT_ONLY(false, true), HYBRID(true, true);

        private final boolean qr;
        private final boolean dwt;

        Mode(boolean qr, boolean dwt) {
            this.qr = qr;
            this.dwt = dwt;
        }
    }
}
