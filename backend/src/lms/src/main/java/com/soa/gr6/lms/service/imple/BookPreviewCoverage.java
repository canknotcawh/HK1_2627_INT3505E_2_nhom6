package com.soa.gr6.lms.service.imple;

import com.soa.gr6.lms.dto.BookPreviewAnalysisResponse.Box;
import com.soa.gr6.lms.dto.BookPreviewAnalysisResponse.Coverage;
import com.soa.gr6.lms.dto.BookPreviewAnalysisResponse.Distribution;
import com.soa.gr6.lms.dto.BookPreviewAnalysisResponse.Region;

import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.util.List;

final class BookPreviewCoverage {
    private static final int QR_TOLERANCE = 2;
    private static final int DWT_TOLERANCE = 2;
    private static final List<Integer> QR_ADJUSTMENTS = List.of(0, -1, 1, -2, 2);

    private BookPreviewCoverage() {}

    static Coverage find(BufferedImage suspect, BufferedImage original, Distribution page, List<Region> qr, List<Region> dwt,
                         BookPreviewDwt engine) {
        Box crop = !dwt.isEmpty() ? dwtCrop(suspect, page, dwt, engine) : qrCrop(suspect, original, page, qr);
        if (crop == null) return null;

        Box visible = null;
        if (!dwt.isEmpty() || page.algorithmVersion().endsWith(BookPreviewDwt.VERSION)) {
            visible = visibleDwt(page, crop);
        }
        if (!qr.isEmpty() && (dwt.isEmpty() || qrFits(qr, crop.x(), crop.y()))) {
            var visibleQr = BookPreviewQrMarks.visibleBounds(page.width(), page.height(), crop);
            visible = union(visible, visibleQr);
        }
        for (var mark : qr) {
            visible = union(visible, mark.original().intersection(crop));
        }
        if (visible == null) return null;
        return new Coverage(page.pageNumber(),
                new Box(visible.x() - crop.x(), visible.y() - crop.y(), visible.width(), visible.height()), visible);
    }

    private static Box visibleDwt(Distribution page, Box crop) {
        int tile = BookPreviewDwt.TILE;
        return new Box(0, 0, page.width() / tile * tile, page.height() / tile * tile).intersection(crop);
    }

    private static Box union(Box first, Box second) {
        if (first == null) return second;
        return second == null ? first : first.union(second);
    }

    static boolean hasScaledQr(List<Region> marks) {
        return marks.stream().anyMatch(mark -> {
            var symbol = BookPreviewQrMarks.symbolBox(mark.original());
            return mark.upright() && Math.abs(mark.width() - mark.height()) <= 3
                    && Math.abs(mark.width() - symbol.width()) > QR_TOLERANCE;
        });
    }

    static ScaledCrop findScaled(BufferedImage suspect, BufferedImage original, Distribution page, List<Region> marks) {
        if (original == null || marks.isEmpty()) return null;
        var anchor = marks.getFirst();
        if (!anchor.upright()) return null;
        var symbol = BookPreviewQrMarks.symbolBox(anchor.original());
        double measuredWidth = (anchor.width() + anchor.height()) / 2.0;
        ScaledCrop best = null;
        double bestScore = Double.POSITIVE_INFINITY;
        // Finder bounds are rounded to whole pixels. Refine the scale and offset against the page.
        for (int i = 0; i <= 16; i++) {
            int adjustment = (i + 1) / 2 * (i % 2 == 0 ? 1 : -1);
            double scale = (measuredWidth + adjustment / 4.0) / symbol.width();
            if (scale < 0.25 || scale > 4) continue;
            double left = symbol.x() - anchor.x() / scale;
            double top = symbol.y() - anchor.y() / scale;
            for (int dy : QR_ADJUSTMENTS) {
                for (int dx : QR_ADJUSTMENTS) {
                    var candidate = new ScaledCrop(left + dx, top + dy, scale);
                    if (!candidate.fits(suspect, page, marks)) continue;
                    double score = candidate.score(suspect, original);
                    if (score < bestScore) {
                        bestScore = score;
                        best = candidate;
                    }
                }
            }
        }
        return bestScore <= 10 ? best : null;
    }

    record ScaledCrop(double x, double y, double scale) {
        private boolean fits(BufferedImage suspect, Distribution page, List<Region> marks) {
            if (x < 0 || y < 0 || x + suspect.getWidth() / scale > page.width() + 1
                    || y >= page.height() || y + suspect.getHeight() / scale > page.height() + BookPreviewImages.FOOTER_HEIGHT + 1) {
                return false;
            }
            for (var mark : marks) {
                var symbol = BookPreviewQrMarks.symbolBox(mark.original());
                if (!mark.upright() || Math.abs((symbol.x() - x) * scale - mark.x()) > 3
                        || Math.abs((symbol.y() - y) * scale - mark.y()) > 3
                        || Math.abs(symbol.width() * scale - mark.width()) > 3
                        || Math.abs(symbol.height() * scale - mark.height()) > 3) return false;
            }
            return true;
        }

        private double score(BufferedImage suspect, BufferedImage original) {
            int height = Math.min(suspect.getHeight(), (int) ((original.getHeight() - y) * scale));
            if (height < 1) return Double.POSITIVE_INFINITY;
            long error = 0;
            for (int row = 0; row < 48; row++) {
                int sy = (2 * row + 1) * height / 96;
                int oy = (int) (y + (sy + 0.5) / scale);
                for (int column = 0; column < 48; column++) {
                    int sx = (2 * column + 1) * suspect.getWidth() / 96;
                    int ox = Math.min(original.getWidth() - 1, (int) (x + (sx + 0.5) / scale));
                    error += Math.abs(BookPreviewAlignment.tone(suspect.getRGB(sx, sy))
                            - BookPreviewAlignment.tone(original.getRGB(ox, oy)));
                }
            }
            return error / (48.0 * 48);
        }

        BookPreviewDwt.Read readDwt(BufferedImage suspect, BookPreviewDwt engine) {
            int width = (int) Math.round(suspect.getWidth() / scale);
            int height = (int) Math.round(suspect.getHeight() / scale);
            var nativeSize = new BufferedImage(width, height, BufferedImage.TYPE_INT_RGB);
            var graphics = nativeSize.createGraphics();
            try {
                graphics.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
                graphics.drawImage(suspect, 0, 0, width, height, null);
            } finally {
                graphics.dispose();
            }
            var read = engine.read(nativeSize, true);
            var projected = read.regions().stream().map(region -> new Region(
                    (int) Math.round(region.x() * scale), (int) Math.round(region.y() * scale),
                    (int) Math.round(region.width() * scale), (int) Math.round(region.height() * scale),
                    region.fingerprint(), region.pageNumber(), region.correctedCodewords(), region.cell(), region.original(),
                    region.upright())).toList();
            return new BookPreviewDwt.Read(projected, read.checked(), read.tokens());
        }

        Coverage coverage(BufferedImage suspect, Distribution page) {
            int left = (int) Math.floor(x);
            int top = (int) Math.floor(y);
            int right = Math.min(page.width(), (int) Math.ceil(x + suspect.getWidth() / scale));
            int bottom = Math.min(page.height(), (int) Math.ceil(y + suspect.getHeight() / scale));
            var crop = new Box(left, top, right - left, bottom - top);
            Box visible = BookPreviewQrMarks.visibleBounds(page.width(), page.height(), crop);
            if (page.algorithmVersion().endsWith(BookPreviewDwt.VERSION)) visible = union(visible, visibleDwt(page, crop));
            if (visible == null) return null;

            int sx = Math.max(0, (int) Math.floor((visible.x() - x) * scale));
            int sy = Math.max(0, (int) Math.floor((visible.y() - y) * scale));
            int sr = Math.min(suspect.getWidth(), (int) Math.ceil((visible.x() + visible.width() - x) * scale));
            int sb = Math.min(suspect.getHeight(), (int) Math.ceil((visible.y() + visible.height() - y) * scale));
            if (sr <= sx || sb <= sy) return null;
            return new Coverage(page.pageNumber(), new Box(sx, sy, sr - sx, sb - sy), visible);
        }
    }

    private static Box dwtCrop(BufferedImage suspect, Distribution page, List<Region> marks, BookPreviewDwt engine) {
        var first = marks.getFirst();
        int initialLeft = first.original().x() - first.x();
        int initialTop = first.original().y() - first.y();
        boolean samePhase = marks.stream().allMatch(mark ->
                mark.original().x() - mark.x() == initialLeft && mark.original().y() - mark.y() == initialTop);
        if (samePhase) return cropInsidePage(suspect, page, initialLeft, initialTop);
        // Neighboring pixel phases can decode the same tile. The QIM centers resolve small shifts.
        var best = engine.bestAlignedTile(suspect, marks);
        int left = best.original().x() - best.x();
        int top = best.original().y() - best.y();
        for (var mark : marks) {
            int deltaX = Math.abs(mark.original().x() - mark.x() - left);
            int deltaY = Math.abs(mark.original().y() - mark.y() - top);
            if (deltaX > DWT_TOLERANCE || deltaY > DWT_TOLERANCE) return null;
        }
        return cropInsidePage(suspect, page, left, top);
    }

    private static Box qrCrop(BufferedImage suspect, BufferedImage original, Distribution page, List<Region> marks) {
        if (original == null || marks.isEmpty()) return null;
        var first = marks.getFirst();
        var symbol = BookPreviewQrMarks.symbolBox(first.original());
        int left = symbol.x() - first.x();
        int top = symbol.y() - first.y();
        Box best = null;
        double bestScore = Double.POSITIVE_INFINITY;
        for (int dy : QR_ADJUSTMENTS) {
            for (int dx : QR_ADJUSTMENTS) {
                var candidate = cropInsidePage(suspect, page, left + dx, top + dy);
                if (candidate == null || !qrFits(marks, candidate.x(), candidate.y())) continue;
                var body = suspect.getSubimage(0, 0, candidate.width(), candidate.height());
                double score = BookPreviewAlignment.score(body, original, candidate.x(), candidate.y());
                if (score < bestScore) {
                    bestScore = score;
                    best = candidate;
                }
            }
        }
        return bestScore <= 10 ? best : null;
    }

    private static boolean qrFits(List<Region> marks, int left, int top) {
        for (var mark : marks) {
            var symbol = BookPreviewQrMarks.symbolBox(mark.original());
            if (!mark.upright() || Math.abs(mark.width() - symbol.width()) > QR_TOLERANCE
                    || Math.abs(mark.height() - symbol.height()) > QR_TOLERANCE
                    || Math.abs(left + mark.x() - symbol.x()) > QR_TOLERANCE
                    || Math.abs(top + mark.y() - symbol.y()) > QR_TOLERANCE) return false;
        }
        return true;
    }

    private static Box cropInsidePage(BufferedImage suspect, Distribution page, int x, int y) {
        if (x < 0 || y < 0 || x + suspect.getWidth() > page.width() || y >= page.height()
                || y + suspect.getHeight() > page.height() + BookPreviewImages.FOOTER_HEIGHT) return null;
        return new Box(x, y, suspect.getWidth(), Math.min(suspect.getHeight(), page.height() - y));
    }
}
