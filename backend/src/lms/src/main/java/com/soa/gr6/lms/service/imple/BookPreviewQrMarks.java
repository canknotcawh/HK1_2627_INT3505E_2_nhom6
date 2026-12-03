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
import com.soa.gr6.lms.dto.BookPreviewAnalysisResponse.Box;
import com.soa.gr6.lms.dto.BookPreviewAnalysisResponse.Cell;

import java.awt.image.BufferedImage;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.Predicate;
import java.util.regex.Pattern;
import java.util.stream.IntStream;

final class BookPreviewQrMarks {
    static final String VERSION = "qr-v2";
    private static final String PREFIX = "LMS:";
    private static final Pattern PAYLOAD = Pattern.compile("LMS:([0-9A-F]{12})(?::([1-9][0-9]{0,9})(?::([1-9][0-9]{0,2}):([1-9][0-9]{0,2}))?)?");
    private static final int OPACITY_PERCENT = 1;
    private static final int LOCATION_VERSION = 2;
    private static final int MARGIN = 4;
    private static final int LOCATION_MODULES = Version.getVersionForNumber(LOCATION_VERSION).getDimensionForVersion() + 2 * MARGIN;

    private BookPreviewQrMarks() {
    }

    static void draw(BufferedImage image, String fingerprint, Integer pageNumber) throws IOException {
        String payload = PREFIX + fingerprint.toUpperCase(Locale.ROOT);
        BitMatrix legacy = pageNumber == null ? encode(payload, false) : null;
        var layout = layout(image.getWidth(), image.getHeight(), legacy == null ? LOCATION_MODULES : legacy.getWidth());
        if (layout == null) throw new IOException("PDF page is too narrow for the preview session mark");

        // Opposite red/blue tints give the QR reader contrast while keeping the page text readable.
        for (int row = 1; row <= layout.rows(); row++) {
            for (int column = 1; column <= layout.columns(); column++) {
                BitMatrix matrix = legacy == null ? encode(payload + ":" + pageNumber + ":" + row + ":" + column, true) : legacy;
                var box = layout.box(row, column);
                int size = box.width();
                int left = box.x();
                int top = box.y();
                int[] pixels = image.getRGB(left, top, size, size, null, 0, size);
                for (int y = 0; y < size; y++) {
                    for (int x = 0; x < size; x++) {
                        int index = y * size + x;
                        int rgb = pixels[index];
                        int blueTint = matrix.get(x / layout.module(), y / layout.module()) ? 255 : 0;
                        int red = blend((rgb >>> 16) & 255, 255 - blueTint);
                        int blue = blend(rgb & 255, blueTint);
                        pixels[index] = (red << 16) | (rgb & 0x00ff00) | blue;
                    }
                }
                image.setRGB(left, top, size, size, pixels, 0, size);
            }
        }
    }

    private static BitMatrix encode(String payload, boolean withLocation) throws IOException {
        var hints = withLocation ? Map.of(EncodeHintType.ERROR_CORRECTION, ErrorCorrectionLevel.M,
                EncodeHintType.QR_VERSION, LOCATION_VERSION, EncodeHintType.MARGIN, MARGIN)
                : Map.of(EncodeHintType.ERROR_CORRECTION, ErrorCorrectionLevel.M);
        try {
            return new QRCodeWriter().encode(payload, BarcodeFormat.QR_CODE, 1, 1, hints);
        } catch (WriterException error) {
            throw new IOException("Unable to encode the preview session mark", error);
        }
    }

    static Box originalBox(int width, int height, Cell cell) {
        var layout = layout(width, height, LOCATION_MODULES);
        if (layout == null || cell.row() < 1 || cell.column() < 1
                || cell.row() > layout.rows() || cell.column() > layout.columns()) return null;
        return layout.box(cell.row(), cell.column());
    }

    static List<Box> embeddingBoxes(int width, int height) {
        var layout = layout(width, height, LOCATION_MODULES);
        if (layout == null) return List.of();
        var boxes = new ArrayList<Box>();
        for (int row = 1; row <= layout.rows(); row++) {
            for (int column = 1; column <= layout.columns(); column++) {
                boxes.add(layout.box(row, column));
            }
        }
        return List.copyOf(boxes);
    }

    static Box symbolBox(Box embedding) {
        int margin = MARGIN * (embedding.width() / LOCATION_MODULES);
        return new Box(embedding.x() + margin, embedding.y() + margin,
                embedding.width() - 2 * margin, embedding.height() - 2 * margin);
    }

    static Box visibleBounds(int width, int height, Box crop) {
        var layout = layout(width, height, LOCATION_MODULES);
        if (layout == null) return null;
        Box bounds = null;
        for (int row = 1; row <= layout.rows(); row++) {
            for (int column = 1; column <= layout.columns(); column++) {
                var visible = layout.box(row, column).intersection(crop);
                if (visible != null) bounds = bounds == null ? visible : bounds.union(visible);
            }
        }
        return bounds;
    }

    private static Layout layout(int width, int height, int modules) {
        int shortest = Math.min(width, height);
        if (shortest < modules) return null;
        int module = Math.clamp(shortest / (modules * 4), 1, 7);
        int size = modules * module;
        int columns = Math.max(1, width / (size * 3 / 2));
        int rows = Math.max(1, height / (size * 3 / 2));
        return new Layout(width, height, module, size, rows, columns);
    }

    private record Layout(int width, int height, int module, int size, int rows, int columns) {
        Box box(int row, int column) {
            return new Box((2 * column - 1) * width / (2 * columns) - size / 2,
                    (2 * row - 1) * height / (2 * rows) - size / 2, size, size);
        }
    }

    private static int blend(int channel, int tint) {
        return ((100 - OPACITY_PERCENT) * channel + OPACITY_PERCENT * tint + 50) / 100;
    }

    static List<Mark> read(BufferedImage image) {
        return scan(image, null, 0, 0).marks();
    }

    static List<Region> readAligned(BufferedImage image, BufferedImage canonical, int page,
                                    Predicate<Box> visible) {
        int width = image.getWidth();
        var layout = layout(width, image.getHeight(), LOCATION_MODULES);
        if (layout == null) return List.of();
        int[] pixels = image.getRGB(0, 0, width, image.getHeight(), null, 0, width);
        int[] reference = canonical.getRGB(0, 0, width, image.getHeight(), null, 0, width);
        var recovered = new ArrayList<Region>();
        var decoder = new Decoder();
        for (int row = 1; row <= layout.rows(); row++) {
            for (int column = 1; column <= layout.columns(); column++) {
                var symbol = symbolBox(layout.box(row, column));
                if (!visible.test(symbol)) continue;
                var region = readAlignedSymbol(decoder, pixels, reference, width, layout.module(), symbol, page, row, column);
                if (region != null) recovered.add(region);
            }
        }
        return List.copyOf(recovered);
    }

    private static Region readAlignedSymbol(Decoder decoder, int[] pixels, int[] reference, int width,
                                            int module, Box box, int page, int row, int column) {
        int dimension = box.width() / module;
        int shift = Math.min(module / 2, 2);
        int[] offsets = shift == 0 ? new int[]{0} : new int[]{0, -shift, shift};
        for (int dy : offsets) {
            for (int dx : offsets) {
                for (int threshold : new int[]{0, -60, 60}) {
                    var matrix = new BitMatrix(dimension);
                    for (int y = 0; y < dimension; y++) {
                        for (int x = 0; x < dimension; x++) {
                            int index = (box.y() + y * module + module / 2 + dy) * width
                                    + box.x() + x * module + module / 2 + dx;
                            int tint = 100 * chroma(pixels[index]) - (100 - OPACITY_PERCENT) * chroma(reference[index]);
                            if (tint > threshold) matrix.set(x, y);
                        }
                    }
                    try {
                        var decoded = decoder.decode(matrix);
                        var payload = PAYLOAD.matcher(decoded.getText());
                        if (payload.matches() && Integer.toString(page).equals(payload.group(2))
                                && Integer.toString(row).equals(payload.group(3)) && Integer.toString(column).equals(payload.group(4))) {
                            return new Region(box.x(), box.y(), box.width(), box.height(),
                                    payload.group(1).toLowerCase(Locale.ROOT), page, decoded.getErrorsCorrected(),
                                    new Cell(row, column), null, true);
                        }
                    } catch (FormatException | ChecksumException unreadable) {
                        // A subpixel registration error can move the sample across a module edge.
                    }
                }
            }
        }
        return null;
    }

    static Scan scan(BufferedImage image, BufferedImage canonical, int offsetX, int offsetY) {
        return scan(image, canonical, offsetX, offsetY, () -> {});
    }

    static Scan scan(BufferedImage image, BufferedImage canonical, int offsetX, int offsetY, Runnable checkpoint) {
        int width = image.getWidth();
        int height = image.getHeight();
        int[] pixels = image.getRGB(0, 0, width, height, null, 0, width);
        int[] reference = canonical == null ? null : canonical.getRGB(offsetX, offsetY, width, height, null, 0, width);
        return scan(pixels, width, height, reference, 0, checkpoint);
    }

    static List<Region> scanWithChromaCompensation(BufferedImage image) {
        return scanWithChromaCompensation(image, () -> {});
    }

    static List<Region> scanWithChromaCompensation(BufferedImage image, Runnable checkpoint) {
        int width = image.getWidth();
        int height = image.getHeight();
        int[] pixels = image.getRGB(0, 0, width, height, null, 0, width);
        int[] histogram = new int[511];
        for (int pixel : pixels) {
            int red = (pixel >>> 16) & 255;
            int green = (pixel >>> 8) & 255;
            int blue = pixel & 255;
            if (Math.min(red, Math.min(green, blue)) >= 160) histogram[255 + blue - red]++;
        }
        // Reader overlays can tint only part of a screenshot. Try the predominant bright backgrounds.
        return IntStream.range(0, histogram.length).filter(i -> i != 255 && histogram[i] >= pixels.length / 100)
                .boxed().sorted(Comparator.<Integer>comparingInt(i -> histogram[i]).reversed()).limit(3)
                .flatMap(i -> scan(pixels.clone(), width, height, null, i - 255, checkpoint).regions().stream())
                .filter(region -> region.fingerprint() != null).toList();
    }

    private static Scan scan(int[] pixels, int width, int height, int[] reference, int threshold, Runnable checkpoint) {
        for (int i = 0; i < pixels.length; i++) {
            if ((i & 65535) == 0) checkpoint.run();
            int blueMinusRed = reference == null ? chroma(pixels[i])
                    : 100 * chroma(pixels[i]) - (100 - OPACITY_PERCENT) * chroma(reference[i]);
            pixels[i] = blueMinusRed > threshold ? 0 : 0xffffff;
        }
        var source = new RGBLuminanceSource(width, height, pixels);
        var binarizer = new HybridBinarizer(source);
        var marks = new ArrayList<Mark>();
        var regions = new ArrayList<Region>();
        var decoder = new Decoder();
        try {
            checkpoint.run();
            var candidates = new MultiDetector(binarizer.getBlackMatrix()).detectMulti(Map.of());
            for (var candidate : candidates) {
                checkpoint.run();
                var bounds = bounds(candidate.getPoints(), candidate.getBits().getWidth(), width, height);
                regions.add(bounds);
                try {
                    var bits = candidate.getBits();
                    var result = decoder.decode(bits);
                    var match = PAYLOAD.matcher(result.getText());
                    if (!match.matches()) continue;
                    long page = match.group(2) == null ? 0 : Long.parseLong(match.group(2));
                    if (page > Integer.MAX_VALUE) continue;
                    Cell cell = match.group(3) == null ? null
                            : new Cell(Integer.parseInt(match.group(3)), Integer.parseInt(match.group(4)));

                    var version = Version.getProvisionalVersionForDimension(bits.getWidth());
                    if (cell != null && version.getVersionNumber() != LOCATION_VERSION) continue;
                    Integer corrected = result.getErrorsCorrected();
                    Double confidence = confidence(version, ErrorCorrectionLevel.valueOf(result.getECLevel()), corrected);
                    marks.add(new Mark(match.group(1).toLowerCase(Locale.ROOT), page, confidence));
                    regions.set(regions.size() - 1, new Region(bounds.x(), bounds.y(), bounds.width(), bounds.height(),
                            match.group(1).toLowerCase(Locale.ROOT), page == 0 ? null : (int) page, corrected, cell, null,
                            upright(candidate.getPoints())));
                } catch (FormatException | ChecksumException unreadable) {
                    // Another copy of the same QR may still be readable.
                }
            }
        } catch (NotFoundException absent) {
            // No QR candidates.
        }
        return new Scan(List.copyOf(marks), List.copyOf(regions));
    }

    static double locatedConfidence(int corrections) {
        return confidence(Version.getVersionForNumber(LOCATION_VERSION), ErrorCorrectionLevel.M, corrections);
    }

    private static Double confidence(Version version, ErrorCorrectionLevel level, Integer corrections) {
        var blocks = version.getECBlocksForLevel(level);
        int limit = (blocks.getECCodewordsPerBlock() / 2) * blocks.getNumBlocks();
        return corrections == null ? null : 100.0 * Math.max(0, limit - corrections) / limit;
    }

    private static boolean upright(ResultPoint[] points) {
        var bottomLeft = points[0];
        var topLeft = points[1];
        var topRight = points[2];
        return topRight.getX() > topLeft.getX() && bottomLeft.getY() > topLeft.getY()
                && Math.abs(topRight.getY() - topLeft.getY()) <= 2
                && Math.abs(bottomLeft.getX() - topLeft.getX()) <= 2;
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
