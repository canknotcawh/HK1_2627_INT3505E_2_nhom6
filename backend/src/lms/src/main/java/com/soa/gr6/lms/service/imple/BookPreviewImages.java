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
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.Locale;
import java.util.Random;

final class BookPreviewImages {
    private static final int PREVIEW_EDGE = 1600;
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

    static byte[] render(PDDocument pdf, int pageIndex, String fingerprint) throws IOException {
        PDRectangle crop = pdf.getPage(pageIndex).getCropBox();
        float shortest = Math.min(crop.getWidth(), crop.getHeight());
        float longest = Math.max(crop.getWidth(), crop.getHeight());
        if (shortest <= 0 || !Float.isFinite(longest) || longest <= 0) {
            throw new IOException("Invalid PDF page dimensions");
        }
        PDFRenderer renderer = new PDFRenderer(pdf);
        renderer.setSubsamplingAllowed(true);
        BufferedImage image = renderer.renderImage(pageIndex, PREVIEW_EDGE / longest, ImageType.RGB);
        if ((long) image.getWidth() * image.getHeight() < MIN_DECODE_PIXELS) {
            throw new IOException("PDF page is too small for its fingerprint");
        }
        BookPreviewQrMarks.draw(image, fingerprint);
        ByteArrayOutputStream png = new ByteArrayOutputStream();
        ImageIO.write(image, "png", png);
        return png.toByteArray();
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

    static String readFingerprint(InputStream png) {
        try {
            byte[] bytes = png.readNBytes(MAX_UPLOAD_BYTES + 1);
            if (bytes.length > MAX_UPLOAD_BYTES) {
                throw new ApiException(ErrorCode.PREVIEW_IMAGE_TOO_LARGE);
            }
            try (MemoryCacheImageInputStream input = new MemoryCacheImageInputStream(new ByteArrayInputStream(bytes))) {
                var readers = ImageIO.getImageReaders(input);
                if (!readers.hasNext()) {
                    throw new ApiException(ErrorCode.PREVIEW_IMAGE_INVALID);
                }
                ImageReader reader = readers.next();
                try {
                    if (!"png".equalsIgnoreCase(reader.getFormatName())) {
                        throw new ApiException(ErrorCode.PREVIEW_IMAGE_INVALID);
                    }
                    reader.setInput(input, true, true);
                    long pixels = (long) reader.getWidth(0) * reader.getHeight(0);
                    if (pixels > MAX_UPLOAD_PIXELS) {
                        throw new ApiException(ErrorCode.PREVIEW_IMAGE_TOO_LARGE);
                    }
                    BufferedImage image = reader.read(0);
                    var codes = BookPreviewQrMarks.read(image);
                    if (codes.size() > 1) {
                        throw new ApiException(ErrorCode.PREVIEW_IMAGE_AMBIGUOUS);
                    }
                    if (!codes.isEmpty()) {
                        return codes.getFirst();
                    }
                    if (pixels < MIN_DECODE_PIXELS) {
                        throw new ApiException(ErrorCode.PREVIEW_IMAGE_INVALID);
                    }
                    Mark mark = decodeLegacyMark(image);
                    if (mark.confidence() < MIN_CONFIDENCE) {
                        throw new ApiException(ErrorCode.PREVIEW_IMAGE_INVALID);
                    }
                    return mark.code();
                } finally {
                    reader.dispose();
                }
            }
        } catch (IOException | IllegalArgumentException error) {
            throw new ApiException(ErrorCode.PREVIEW_IMAGE_INVALID);
        }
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
