package com.soa.gr6.lms.service.imple;

import com.google.zxing.BarcodeFormat;
import com.google.zxing.ChecksumException;
import com.google.zxing.EncodeHintType;
import com.google.zxing.FormatException;
import com.google.zxing.NotFoundException;
import com.google.zxing.RGBLuminanceSource;
import com.google.zxing.ResultPoint;
import com.google.zxing.WriterException;
import com.google.zxing.common.BitMatrix;
import com.google.zxing.common.HybridBinarizer;
import com.google.zxing.multi.qrcode.detector.MultiDetector;
import com.google.zxing.qrcode.QRCodeWriter;
import com.google.zxing.qrcode.decoder.Decoder;
import com.google.zxing.qrcode.decoder.ErrorCorrectionLevel;
import com.google.zxing.qrcode.decoder.Version;
import com.soa.gr6.lms.dto.BookPreviewAnalysisResponse.Region;

import java.awt.image.BufferedImage;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Pattern;

final class BookPreviewQrMarks {
    private static final String PREFIX = "LMS:";
    private static final Pattern PAYLOAD = Pattern.compile("LMS:([0-9A-F]{12})(?::([1-9][0-9]{0,9}))?");
    private static final int OPACITY_PERCENT = 1;

    private BookPreviewQrMarks() {
    }

    static void draw(BufferedImage image, String fingerprint, Integer pageNumber) throws IOException {
        String payload = PREFIX + fingerprint.toUpperCase(Locale.ROOT);
        if (pageNumber != null) {
            payload += ":" + pageNumber;
        }
        BitMatrix matrix;
        try {
            matrix = new QRCodeWriter().encode(payload,
                    BarcodeFormat.QR_CODE, 1, 1, Map.of(EncodeHintType.ERROR_CORRECTION, ErrorCorrectionLevel.M));
        } catch (WriterException error) {
            throw new IOException("Unable to encode the preview session mark", error);
        }
        int width = image.getWidth();
        int pageHeight = image.getHeight();
        int shortest = Math.min(width, pageHeight);
        if (shortest < matrix.getWidth()) {
            throw new IOException("PDF page is too narrow for the preview session mark");
        }
        int module = Math.clamp(shortest / (matrix.getWidth() * 4), 1, 7);
        int size = matrix.getWidth() * module;
        int columns = Math.max(1, width / (size * 3 / 2));
        int rows = Math.max(1, pageHeight / (size * 3 / 2));

        // Opposite red/blue tints give the QR reader contrast while keeping the page text readable.
        for (int row = 0; row < rows; row++) {
            int top = (2 * row + 1) * pageHeight / (2 * rows) - size / 2;
            for (int column = 0; column < columns; column++) {
                int left = (2 * column + 1) * width / (2 * columns) - size / 2;
                int[] pixels = image.getRGB(left, top, size, size, null, 0, size);
                for (int y = 0; y < size; y++) {
                    for (int x = 0; x < size; x++) {
                        int index = y * size + x;
                        int rgb = pixels[index];
                        int blueTint = matrix.get(x / module, y / module) ? 255 : 0;
                        int red = blend((rgb >>> 16) & 255, 255 - blueTint);
                        int blue = blend(rgb & 255, blueTint);
                        pixels[index] = (red << 16) | (rgb & 0x00ff00) | blue;
                    }
                }
                image.setRGB(left, top, size, size, pixels, 0, size);
            }
        }
    }

    private static int blend(int channel, int tint) {
        return ((100 - OPACITY_PERCENT) * channel + OPACITY_PERCENT * tint + 50) / 100;
    }

    static List<Mark> read(BufferedImage image) {
        return scan(image, null, 0, 0).marks();
    }

    static Scan scan(BufferedImage image, BufferedImage canonical, int offsetX, int offsetY) {
        int width = image.getWidth();
        int height = image.getHeight();
        int[] pixels = image.getRGB(0, 0, width, height, null, 0, width);
        int[] reference = canonical == null ? null : canonical.getRGB(offsetX, offsetY, width, height, null, 0, width);
        for (int i = 0; i < pixels.length; i++) {
            int blueMinusRed = reference == null ? chroma(pixels[i])
                    : 100 * chroma(pixels[i]) - (100 - OPACITY_PERCENT) * chroma(reference[i]);
            pixels[i] = blueMinusRed > 0 ? 0 : 0xffffff;
        }
        var source = new RGBLuminanceSource(width, height, pixels);
        var binarizer = new HybridBinarizer(source);
        var marks = new ArrayList<Mark>();
        var regions = new ArrayList<Region>();
        var decoder = new Decoder();
        try {
            var candidates = new MultiDetector(binarizer.getBlackMatrix()).detectMulti(Map.of());
            for (var candidate : candidates) {
                var bounds = bounds(candidate.getPoints(), candidate.getBits().getWidth(), width, height);
                regions.add(bounds);
                try {
                    var bits = candidate.getBits();
                    var result = decoder.decode(bits);
                    var match = PAYLOAD.matcher(result.getText());
                    if (!match.matches()) continue;
                    long page = match.group(2) == null ? 0 : Long.parseLong(match.group(2));
                    if (page > Integer.MAX_VALUE) continue;

                    var version = Version.getProvisionalVersionForDimension(bits.getWidth());
                    var level = ErrorCorrectionLevel.valueOf(result.getECLevel());
                    var blocks = version.getECBlocksForLevel(level);
                    int correctionLimit = (blocks.getECCodewordsPerBlock() / 2) * blocks.getNumBlocks();
                    Integer corrected = result.getErrorsCorrected();
                    Double confidence = corrected == null ? null : 100.0 * Math.max(0, correctionLimit - corrected) / correctionLimit;
                    marks.add(new Mark(match.group(1).toLowerCase(Locale.ROOT), page, confidence));
                    regions.set(regions.size() - 1, new Region(bounds.x(), bounds.y(), bounds.width(), bounds.height(),
                            match.group(1).toLowerCase(Locale.ROOT), page == 0 ? null : (int) page, corrected));
                } catch (FormatException | ChecksumException unreadable) {
                    // Another copy of the same QR may still be readable.
                }
            }
        } catch (NotFoundException absent) {
            // No QR candidates.
        }
        return new Scan(List.copyOf(marks), List.copyOf(regions));
    }

    private static int chroma(int rgb) {
        return (rgb & 255) - ((rgb >>> 16) & 255);
    }

    private static Region bounds(ResultPoint[] points, int dimension, int width, int height) {
        var bottomLeft = points[0];
        var topLeft = points[1];
        var topRight = points[2];
        float ux = (topRight.getX() - topLeft.getX()) / (dimension - 7);
        float uy = (topRight.getY() - topLeft.getY()) / (dimension - 7);
        float vx = (bottomLeft.getX() - topLeft.getX()) / (dimension - 7);
        float vy = (bottomLeft.getY() - topLeft.getY()) / (dimension - 7);
        double left = topLeft.getX() - 3.5 * (ux + vx);
        double top = topLeft.getY() - 3.5 * (uy + vy);
        int x = Math.clamp((int) Math.floor(left + dimension * (Math.min(0, ux) + Math.min(0, vx))), 0, width - 1);
        int y = Math.clamp((int) Math.floor(top + dimension * (Math.min(0, uy) + Math.min(0, vy))), 0, height - 1);
        int right = Math.clamp((int) Math.ceil(left + dimension * (Math.max(0, ux) + Math.max(0, vx))), x + 1, width);
        int bottom = Math.clamp((int) Math.ceil(top + dimension * (Math.max(0, uy) + Math.max(0, vy))), y + 1, height);
        return new Region(x, y, right - x, bottom - y, null, null, null);
    }

    record Scan(List<Mark> marks, List<Region> regions) {}

    record Mark(String fingerprint, long pageNumber, Double confidencePercent) {
    }
}
