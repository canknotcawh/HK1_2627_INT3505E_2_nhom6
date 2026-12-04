package com.soa.gr6.lms.service.imple;

import com.soa.gr6.lms.dto.BookPreviewAnalysisResponse.Box;
import com.soa.gr6.lms.dto.BookPreviewAnalysisResponse.Coverage;
import com.soa.gr6.lms.dto.BookPreviewAnalysisResponse.Distribution;
import com.soa.gr6.lms.dto.BookPreviewAnalysisResponse.Region;

import java.awt.image.BufferedImage;
import java.util.List;

final class BookPreviewCoverage {
    private static final int QR_TOLERANCE = 2;
    private static final List<Integer> QR_ADJUSTMENTS = List.of(0, -1, 1, -2, 2);

    private BookPreviewCoverage() {}

    static Coverage find(BufferedImage suspect, BufferedImage original, Distribution page, List<Region> qr) {
        Box crop = qrCrop(suspect, original, page, qr);
        if (crop == null) return null;
        Box visible = BookPreviewQrMarks.visibleBounds(page.width(), page.height(), crop, page.algorithmVersion());
        for (var mark : qr) {
            var intersection = mark.original().intersection(crop);
            if (intersection != null) visible = visible == null ? intersection : visible.union(intersection);
        }
        if (visible == null) return null;
        return new Coverage(page.pageNumber(),
                new Box(visible.x() - crop.x(), visible.y() - crop.y(), visible.width(), visible.height()), visible);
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
