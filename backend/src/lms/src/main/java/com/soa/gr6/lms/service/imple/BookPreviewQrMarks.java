package com.soa.gr6.lms.service.imple;

import com.google.zxing.BarcodeFormat;
import com.google.zxing.ChecksumException;
import com.google.zxing.EncodeHintType;
import com.google.zxing.FormatException;
import com.google.zxing.NotFoundException;
import com.google.zxing.RGBLuminanceSource;
import com.google.zxing.WriterException;
import com.google.zxing.common.BitMatrix;
import com.google.zxing.common.HybridBinarizer;
import com.google.zxing.multi.qrcode.detector.MultiDetector;
import com.google.zxing.qrcode.QRCodeWriter;
import com.google.zxing.qrcode.decoder.Decoder;
import com.google.zxing.qrcode.decoder.ErrorCorrectionLevel;
import com.google.zxing.qrcode.decoder.Version;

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
        int width = image.getWidth();
        int height = image.getHeight();
        int[] pixels = image.getRGB(0, 0, width, height, null, 0, width);
        for (int i = 0; i < pixels.length; i++) {
            int rgb = pixels[i];
            int blueMinusRed = (rgb & 255) - ((rgb >>> 16) & 255);
            pixels[i] = blueMinusRed > 0 ? 0 : 0xffffff;
        }
        var source = new RGBLuminanceSource(width, height, pixels);
        var binarizer = new HybridBinarizer(source);
        var marks = new ArrayList<Mark>();
        var decoder = new Decoder();
        try {
            var candidates = new MultiDetector(binarizer.getBlackMatrix()).detectMulti(Map.of());
            for (var candidate : candidates) {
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
                } catch (FormatException | ChecksumException unreadable) {
                    // Another copy of the same QR may still be readable.
                }
            }
        } catch (NotFoundException absent) {
            return List.of();
        }
        return marks;
    }

    record Mark(String fingerprint, long pageNumber, Double confidencePercent) {
    }
}
