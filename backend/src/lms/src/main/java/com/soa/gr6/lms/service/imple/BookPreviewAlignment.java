package com.soa.gr6.lms.service.imple;

import com.soa.gr6.lms.dto.BookPreviewAnalysisResponse.Alignment;
import com.soa.gr6.lms.dto.BookPreviewAnalysisResponse.Region;

import java.awt.image.BufferedImage;
import java.util.List;

final class BookPreviewAlignment {
    private static final int GRID = BookPreviewDwt.TILE;

    private BookPreviewAlignment() {}

    static Alignment find(BufferedImage suspect, BufferedImage canonical, int page, List<Region> recovered) {
        int dx = canonical.getWidth() - suspect.getWidth();
        int dy = canonical.getHeight() - suspect.getHeight();
        if (dx < 0 || dy < 0) return null;
        if (dx == 0 && dy == 0) return score(suspect, canonical, 0, 0) <= 10 ? new Alignment(page, 0, 0) : null;

        var mark = recovered.stream().filter(region -> region.pageNumber() != null && region.pageNumber() == page)
                .findFirst();
        if (mark.isEmpty()) return null;
        int startX = Math.floorMod(-mark.get().x(), GRID);
        int startY = Math.floorMod(-mark.get().y(), GRID);
        Alignment best = null;
        double minimum = Double.POSITIVE_INFINITY;
        double runnerUp = Double.POSITIVE_INFINITY;
        for (int y = startY; y <= dy; y += GRID) {
            for (int x = startX; x <= dx; x += GRID) {
                double score = score(suspect, canonical, x, y);
                if (score < minimum) {
                    runnerUp = minimum;
                    minimum = score;
                    best = new Alignment(page, x, y);
                } else {
                    runnerUp = Math.min(runnerUp, score);
                }
            }
        }
        return minimum <= 10 && runnerUp - minimum >= 2 ? best : null;
    }

    private static double score(BufferedImage suspect, BufferedImage canonical, int left, int top) {
        // QR uses red/blue and DWT uses green. Compare the less perturbed red/blue mean.
        long error = 0;
        for (int row = 0; row < 48; row++) {
            int y = (2 * row + 1) * suspect.getHeight() / 96;
            for (int column = 0; column < 48; column++) {
                int x = (2 * column + 1) * suspect.getWidth() / 96;
                error += Math.abs(tone(suspect.getRGB(x, y)) - tone(canonical.getRGB(x + left, y + top)));
            }
        }
        return error / (48.0 * 48);
    }

    private static int tone(int pixel) {
        return (((pixel >>> 16) & 255) + (pixel & 255)) / 2;
    }
}
