package com.soa.gr6.lms.service.imple;

import com.soa.gr6.lms.dto.BookPreviewAnalysisResponse.Alignment;

import java.awt.image.BufferedImage;

final class BookPreviewAlignment {
    private BookPreviewAlignment() {}

    static Alignment find(BufferedImage suspect, BufferedImage canonical, int page) {
        if (suspect.getWidth() != canonical.getWidth() || suspect.getHeight() != canonical.getHeight()) return null;
        return score(suspect, canonical, 0, 0) <= 10 ? new Alignment(page, 0, 0) : null;
    }

    static double score(BufferedImage suspect, BufferedImage canonical, int left, int top) {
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

    static int tone(int pixel) {
        return (((pixel >>> 16) & 255) + (pixel & 255)) / 2;
    }
}
