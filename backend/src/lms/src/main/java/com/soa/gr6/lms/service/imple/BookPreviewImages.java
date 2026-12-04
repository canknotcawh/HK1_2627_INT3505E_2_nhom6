package com.soa.gr6.lms.service.imple;

import com.soa.gr6.lms.exception.ApiException;
import com.soa.gr6.lms.exception.ErrorCode;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.common.PDRectangle;
import org.apache.pdfbox.rendering.ImageType;
import org.apache.pdfbox.rendering.PDFRenderer;

import javax.imageio.ImageIO;
import javax.imageio.ImageReader;
import javax.imageio.stream.MemoryCacheImageInputStream;
import java.awt.Color;
import java.awt.Font;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.Random;

final class BookPreviewImages {
    private static final int PREVIEW_EDGE = 1600;
    static final int FOOTER_HEIGHT = 34;
    private static final int MAX_UPLOAD_BYTES = 10_000_000;
    private static final int MAX_UPLOAD_PIXELS = 12_000_000;
    private static final int MIN_DECODE_PIXELS = 200 * 200;

    private static final int TILE = 64;
    private static final int BITS = 48;
    // Measured on a text page: whole page 0.065, half page 0.020, a clean image 0.0004.
    // Below this the tile is mostly content noise, so report "unreadable" instead of a junk code.
    private static final double MIN_CONFIDENCE = 0.004;
    private static final int[][] PATTERNS = patterns();

    private BookPreviewImages() {
    }

    static byte[] distribute(BufferedImage image, String fingerprint, int pageNumber) throws IOException {
        return distribute(image, fingerprint, pageNumber, BookPreviewQrMarks.Density.STANDARD);
    }

    static byte[] distribute(BufferedImage image, String fingerprint, int pageNumber,
                             BookPreviewQrMarks.Density density) throws IOException {
        if ((long) image.getWidth() * image.getHeight() < MIN_DECODE_PIXELS) {
            throw new IOException("PDF page is too small for its fingerprint");
        }
        var marked = addSessionFooter(image, fingerprint);
        var body = marked.getSubimage(0, 0, image.getWidth(), image.getHeight());
        BookPreviewQrMarks.draw(body, fingerprint, pageNumber, density);
        boolean verified;
        if (density == BookPreviewQrMarks.Density.DENSE) {
            // Ô nhỏ không đọc được bằng bộ dò hình; kiểm tra bằng cách lấy mẫu theo lưới.
            var cells = BookPreviewQrMarks.readGrid(body, pageNumber, density.algorithm(), box -> true);
            verified = !cells.isEmpty() && cells.stream().allMatch(cell -> fingerprint.equals(cell.fingerprint()));
        } else {
            verified = matchesQr(BookPreviewQrMarks.read(marked), fingerprint, pageNumber)
                    || matchesQr(BookPreviewQrMarks.scan(body, image, 0, 0).marks(), fingerprint, pageNumber);
        }
        if (!verified) {
            throw new IOException("QR verification failed on the rendered page");
        }
        return toPng(marked);
    }

    static BufferedImage v6Reference(BufferedImage source) {
        int width = source.getWidth();
        int height = source.getHeight();
        int[] original = source.getRGB(0, 0, width, height, null, 0, width);
        int[] reference = original.clone();
        int headroom = 8;
        for (int y = 0; y < height; y++) {
            for (int x = 0; x < width; x++) {
                int index = y * width + x;
                int gray = original[index] & 255;
                if ((gray < headroom || gray > 255 - headroom)
                        && flatNeutral(original, width, height, x, y, gray)) {
                    reference[index] = Math.clamp(gray, headroom, 255 - headroom) * 0x010101;
                }
            }
        }
        var image = new BufferedImage(width, height, BufferedImage.TYPE_INT_RGB);
        image.setRGB(0, 0, width, height, reference, 0, width);
        return image;
    }

    private static boolean flatNeutral(int[] pixels, int width, int height, int x, int y, int gray) {
        for (int row = Math.max(0, y - 1); row <= Math.min(height - 1, y + 1); row++) {
            for (int col = Math.max(0, x - 1); col <= Math.min(width - 1, x + 1); col++) {
                int rgb = pixels[row * width + col];
                int blue = rgb & 255;
                if (blue != (rgb >>> 8 & 255) || blue != (rgb >>> 16 & 255) || Math.abs(gray - blue) > 16) {
                    return false;
                }
            }
        }
        return true;
    }

    private static boolean matchesQr(List<BookPreviewQrMarks.Mark> marks, String fingerprint, int page) {
        return marks.stream().anyMatch(mark -> fingerprint.equals(mark.fingerprint()) && mark.pageNumber() == page)
                && marks.stream().allMatch(mark -> fingerprint.equals(mark.fingerprint()));
    }

    static BufferedImage renderPage(PDDocument pdf, int pageIndex) throws IOException {
        PDRectangle crop = pdf.getPage(pageIndex).getCropBox();
        float shortest = Math.min(crop.getWidth(), crop.getHeight());
        float longest = Math.max(crop.getWidth(), crop.getHeight());
        if (shortest <= 0 || !Float.isFinite(longest) || longest <= 0) {
            throw new IOException("Invalid PDF page dimensions");
        }
        PDFRenderer renderer = new PDFRenderer(pdf);
        renderer.setSubsamplingAllowed(true);
        return renderer.renderImage(pageIndex, PREVIEW_EDGE / longest, ImageType.RGB);
    }

    static byte[] toPng(BufferedImage image) throws IOException {
        ByteArrayOutputStream png = new ByteArrayOutputStream();
        if (!ImageIO.write(image, "png", png)) throw new IOException("PNG writer unavailable");
        return png.toByteArray();
    }

    private static BufferedImage addSessionFooter(BufferedImage page, String text) {
        int width = page.getWidth();
        int height = page.getHeight();
        var image = new BufferedImage(width, height + FOOTER_HEIGHT, BufferedImage.TYPE_INT_RGB);
        var graphics = image.createGraphics();
        try {
            graphics.drawImage(page, 0, 0, null);
            graphics.setColor(Color.WHITE);
            graphics.fillRect(0, height, width, FOOTER_HEIGHT);
            graphics.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
            graphics.setFont(new Font(Font.MONOSPACED, Font.PLAIN, Math.min(18, width / text.length())));
            graphics.setColor(new Color(0xA3A3A3));
            var metrics = graphics.getFontMetrics();
            int x = (width - metrics.stringWidth(text)) / 2;
            int y = height + (FOOTER_HEIGHT - metrics.getHeight()) / 2 + metrics.getAscent();
            graphics.drawString(text, x, y);
        } finally {
            graphics.dispose();
        }
        return image;
    }

    private static int[][] patterns() {
        Random random = new Random(0x4C4D5332L);
        int[][] patterns = new int[BITS][TILE * TILE];
        for (int[] pattern : patterns) {
            for (int cell = 0; cell < pattern.length; cell++) {
                pattern[cell] = random.nextBoolean() ? 1 : -1;
            }
        }
        return patterns;
    }

    static Trace readTrace(InputStream png) {
        BufferedImage image = readImage(png, false);
        var marks = BookPreviewQrMarks.read(image);
        var codes = marks.stream().map(BookPreviewQrMarks.Mark::fingerprint).distinct().toList();
        if (codes.size() > 1) throw new ApiException(ErrorCode.PREVIEW_IMAGE_AMBIGUOUS);
        if (!codes.isEmpty()) {
            var pageNumbers = marks.stream().filter(mark -> mark.pageNumber() > 0)
                    .map(mark -> (int) mark.pageNumber()).distinct().sorted().toList();
            Double confidence = marks.stream().map(BookPreviewQrMarks.Mark::confidencePercent)
                    .filter(Objects::nonNull).max(Double::compareTo).orElse(null);
            return new Trace(codes.getFirst(), pageNumbers, confidence);
        }
        if ((long) image.getWidth() * image.getHeight() < MIN_DECODE_PIXELS) {
            throw new ApiException(ErrorCode.PREVIEW_IMAGE_INVALID);
        }
        Mark mark = decodeLegacyMark(image);
        if (mark.confidence() < MIN_CONFIDENCE) throw new ApiException(ErrorCode.PREVIEW_IMAGE_INVALID);
        return new Trace(mark.code(), List.of(), null);
    }

    static BufferedImage readImage(InputStream imageStream, boolean allowJpeg) {
        return readImage(readEvidence(imageStream), allowJpeg);
    }

    static byte[] readEvidence(InputStream imageStream) {
        try {
            byte[] bytes = imageStream.readNBytes(MAX_UPLOAD_BYTES + 1);
            if (bytes.length > MAX_UPLOAD_BYTES) {
                throw new ApiException(ErrorCode.PREVIEW_IMAGE_TOO_LARGE);
            }
            return bytes;
        } catch (IOException error) {
            throw new ApiException(ErrorCode.PREVIEW_IMAGE_INVALID);
        }
    }

    static BufferedImage readImage(byte[] bytes, boolean allowJpeg) {
        try {
            try (MemoryCacheImageInputStream input = new MemoryCacheImageInputStream(new ByteArrayInputStream(bytes))) {
                var readers = ImageIO.getImageReaders(input);
                if (!readers.hasNext()) {
                    throw new ApiException(ErrorCode.PREVIEW_IMAGE_INVALID);
                }
                ImageReader reader = readers.next();
                try {
                    String format = reader.getFormatName();
                    if (!"png".equalsIgnoreCase(format) && !(allowJpeg && "jpeg".equalsIgnoreCase(format))) {
                        throw new ApiException(ErrorCode.PREVIEW_IMAGE_INVALID);
                    }
                    reader.setInput(input, true, true);
                    long pixels = (long) reader.getWidth(0) * reader.getHeight(0);
                    if (pixels > MAX_UPLOAD_PIXELS) {
                        throw new ApiException(ErrorCode.PREVIEW_IMAGE_TOO_LARGE);
                    }
                    return reader.read(0);
                } finally {
                    reader.dispose();
                }
            }
        } catch (IOException | IllegalArgumentException error) {
            throw new ApiException(ErrorCode.PREVIEW_IMAGE_INVALID);
        }
    }

    record Trace(String fingerprint, List<Integer> pageNumbers, Double confidencePercent) {
    }

    private record Mark(String code, double confidence) {
    }

    private static Mark decodeLegacyMark(BufferedImage image) {
        int width = image.getWidth();
        int height = image.getHeight();
        int[] pixels = image.getRGB(0, 0, width, height, null, 0, width);
        double[] accumulator = new double[TILE * TILE];
        int[] counts = new int[TILE * TILE];
        int radius = 16;
        int[] prefix = new int[width + 1];
        for (int y = 0; y < height; y++) {
            int rowStart = y * width;
            prefix[0] = 0;
            for (int x = 0; x < width; x++) {
                prefix[x + 1] = prefix[x] + ((pixels[rowStart + x] >>> 8) & 0xFF);
            }
            int tileRow = (y % TILE) * TILE;
            for (int x = 0; x < width; x++) {
                int from = Math.max(x - radius, 0);
                int to = Math.min(x + radius + 1, width);
                int mean = (prefix[to] - prefix[from]) / (to - from);
                int cell = tileRow + x % TILE;
                accumulator[cell] += ((pixels[rowStart + x] >>> 8) & 0xFF) - mean;
                counts[cell]++;
            }
        }
        for (int cell = 0; cell < accumulator.length; cell++) {
            if (counts[cell] > 0) {
                accumulator[cell] /= counts[cell];
            }
        }
        return bestMatch(accumulator);
    }

    // A crop moves the tile grid, so the phase has to be recovered before the bits can be read.
    // The first pattern is a sync marker: its autocorrelation has one sharp peak, unlike a
    // periodic pattern which would also peak half a period away.
    private static Mark bestMatch(double[] accumulator) {
        int phase = syncPhase(accumulator);
        int dx = phase / TILE;
        int dy = phase % TILE;
        double energy = 0;
        for (double cell : accumulator) {
            energy += cell * cell;
        }
        double norm = Math.sqrt(energy) * TILE;
        long value = 0;
        double confidence = norm == 0 ? 0 : 1;
        for (int bit = 0; bit < BITS; bit++) {
            int[] pattern = PATTERNS[bit];
            double sum = 0;
            for (int i = 0; i < TILE; i++) {
                int row = ((i + dx) % TILE) * TILE;
                for (int j = 0; j < TILE; j++) {
                    sum += accumulator[row + (j + dy) % TILE] * pattern[i * TILE + j];
                }
            }
            if (norm > 0) {
                confidence = Math.min(confidence, Math.abs(sum) / norm);
            }
            if (sum > 0) {
                value |= 1L << (BITS - 1 - bit);
            }
        }
        return new Mark(String.format(Locale.ROOT, "%012x", value), confidence);
    }

    private static int syncPhase(double[] accumulator) {
        int[] pattern = PATTERNS[0];
        int best = 0;
        double bestScore = -1;
        for (int dx = 0; dx < TILE; dx++) {
            for (int dy = 0; dy < TILE; dy++) {
                double sum = 0;
                for (int i = 0; i < TILE; i++) {
                    int row = ((i + dx) % TILE) * TILE;
                    for (int j = 0; j < TILE; j++) {
                        sum += accumulator[row + (j + dy) % TILE] * pattern[i * TILE + j];
                    }
                }
                if (Math.abs(sum) > bestScore) {
                    bestScore = Math.abs(sum);
                    best = dx * TILE + dy;
                }
            }
        }
        return best;
    }
}
