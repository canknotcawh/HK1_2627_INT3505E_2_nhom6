package com.soa.gr6.lms.service.imple;

import java.awt.image.BufferedImage;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

final class PageDwtReferenceMatcher {
    private static final int TILE = BookPreviewDwt.TILE;
    private static final int MIN_BLOCKS = 6;
    private static final int MIN_SITES = 64;
    private static final double MIN_SCORE = 5;
    private static final double MIN_MARGIN = 2;

    private PageDwtReferenceMatcher() {}

    static Match match(BookPreviewDwt dwt, BufferedImage luminance, BufferedImage original,
                       int page, List<String> fingerprints) {
        int width = luminance.getWidth();
        int height = luminance.getHeight();
        if (original.getWidth() != width || original.getHeight() != height || fingerprints.isEmpty()) return null;

        var sites = dwt.signatureSites();
        var cells = new ArrayList<Cell>();
        for (int y = 0; y + TILE <= height; y += TILE) {
            for (int x = 0; x + TILE <= width; x += TILE) {
                if (PageDwtDecoder.fullyCovered(luminance, x, y)) cells.add(new Cell(x, y));
            }
        }
        if (cells.size() < MIN_BLOCKS) return null;

        var flat = flatPixels(luminance, original);
        var signal = filter(luminance, flat);
        var expected = new ArrayList<Reference>();
        for (String fingerprint : fingerprints) {
            var words = cells.stream().map(cell -> dwt.expectedBits(fingerprint, page,
                    cell.y() / TILE + 1, cell.x() / TILE + 1)).toList();
            expected.add(new Reference(fingerprint, words));
        }

        var maxima = new Score[expected.size()];
        for (int dy = -1; dy <= 1; dy++) {
            for (int dx = -1; dx <= 1; dx++) {
                var sampled = new ArrayList<float[]>(cells.size());
                for (var cell : cells) sampled.add(sample(cell, dx, dy, width, height, flat, signal, sites));
                for (int i = 0; i < expected.size(); i++) {
                    var score = score(expected.get(i), sampled, sites);
                    if (maxima[i] == null || score.strength() > maxima[i].strength()) maxima[i] = score;
                }
            }
        }
        var ranking = java.util.Arrays.stream(maxima).sorted(Comparator.comparingDouble(Score::strength).reversed()).toList();
        var best = ranking.getFirst();
        if (best.strength() < MIN_SCORE || best.positive() * 4 < best.blocks() * 3
                || ranking.size() > 1 && best.strength() - ranking.get(1).strength() < MIN_MARGIN) return null;
        return new Match(best.fingerprint(), best.positive(), best.blocks());
    }

    private static float[] sample(Cell cell, int dx, int dy, int width, int height, boolean[] flat,
                                  float[] signal, List<BookPreviewDwt.SignatureSite> sites) {
        var measured = new float[sites.size()];
        double energy = 0;
        int count = 0;
        for (int i = 0; i < sites.size(); i++) {
            var site = sites.get(i);
            int x = cell.x() + site.x() + dx;
            int y = cell.y() + site.y() + dy;
            if (x < 0 || y < 0 || x + 3 >= width || y + 3 >= height || !flat[(y + 1) * width + x + 2]) continue;
            float contrast = 0;
            // On the flat white render, a one darkens the right half of the green-channel support.
            for (int row = y; row < y + 4; row++) {
                int offset = row * width + x;
                contrast -= signal[offset + 2] + signal[offset + 3];
            }
            measured[i] = contrast;
            energy += contrast * contrast;
            count++;
        }
        if (count < MIN_SITES || energy < 1e-6) return null;
        float norm = (float) Math.sqrt(energy);
        for (int i = 0; i < measured.length; i++) measured[i] /= norm;
        return measured;
    }

    private static Score score(Reference reference, List<float[]> measurements, List<BookPreviewDwt.SignatureSite> sites) {
        int count = 0;
        int positive = 0;
        double sum = 0;
        double squares = 0;
        for (int cell = 0; cell < measurements.size(); cell++) {
            var values = measurements.get(cell);
            if (values == null) continue;
            var bits = reference.words().get(cell);
            double support = 0;
            for (int i = 0; i < sites.size(); i++) {
                support += bits.charAt(sites.get(i).bit()) == '1' ? values[i] : -values[i];
            }
            if (support > 0) positive++;
            count++;
            sum += support;
            squares += support * support;
        }
        if (count < MIN_BLOCKS) return new Score(reference.fingerprint(), 0, positive, count);
        double variance = (squares - sum * sum / count) / (count - 1);
        double strength = sum / Math.sqrt(count * Math.max(0.49, variance));
        return new Score(reference.fingerprint(), strength, positive, count);
    }

    private static boolean[] flatPixels(BufferedImage luminance, BufferedImage original) {
        int width = original.getWidth();
        int height = original.getHeight();
        int[] canonical = original.getRGB(0, 0, width, height, null, 0, width);
        int[] observed = luminance.getRGB(0, 0, width, height, null, 0, width);
        int stride = width + 1;
        int[] blocked = new int[stride * (height + 1)];
        for (int y = 0; y < height; y++) {
            int row = 0;
            for (int x = 0; x < width; x++) {
                int pixel = canonical[y * width + x];
                if (((pixel >>> 16) & 255) < 248 || ((pixel >>> 8) & 255) < 248 || (pixel & 255) < 248
                        || observed[y * width + x] >>> 24 != 255) row++;
                blocked[(y + 1) * stride + x + 1] = blocked[y * stride + x + 1] + row;
            }
        }
        var flat = new boolean[width * height];
        int radius = 5;
        for (int y = radius; y + radius < height; y++) {
            int top = (y - radius) * stride;
            int bottom = (y + radius + 1) * stride;
            for (int x = radius; x + radius < width; x++) {
                int left = x - radius, right = x + radius + 1;
                flat[y * width + x] = blocked[bottom + right] - blocked[bottom + left]
                        - blocked[top + right] + blocked[top + left] == 0;
            }
        }
        return flat;
    }

    private static float[] filter(BufferedImage image, boolean[] flat) {
        int width = image.getWidth(), height = image.getHeight();
        int[] pixels = image.getRGB(0, 0, width, height, null, 0, width);
        var signal = new float[pixels.length];
        for (int i = 0; i < pixels.length; i++) signal[i] = (pixels[i] >>> 8) & 255;
        var square = blur(signal, width, height, 2);
        for (int i = 0; i < signal.length; i++) {
            signal[i] -= square[i];
            square[i] = signal[i] * signal[i];
        }
        var variance = blur(square, width, height, 4);
        for (int i = 0; i < signal.length; i++) {
            signal[i] = flat[i] ? (float) Math.clamp(signal[i] / (Math.sqrt(variance[i]) + .5), -2, 2) : 0;
        }
        var smooth = blur(signal, width, height, 1);
        var low = blur(smooth, width, height, 2);
        for (int i = 0; i < smooth.length; i++) smooth[i] -= low[i];
        return smooth;
    }

    private static float[] blur(float[] source, int width, int height, int sigma) {
        int radius = 3 * sigma;
        var weights = new float[2 * radius + 1];
        float sum = 0;
        for (int i = -radius; i <= radius; i++) {
            weights[i + radius] = (float) Math.exp(-0.5 * i * i / (sigma * sigma));
            sum += weights[i + radius];
        }
        for (int i = 0; i < weights.length; i++) weights[i] /= sum;
        var horizontal = new float[source.length];
        var result = new float[source.length];
        for (int y = 0; y < height; y++) {
            int row = y * width;
            for (int x = 0; x < width; x++) {
                float value = 0;
                for (int j = -radius; j <= radius; j++) {
                    value += weights[j + radius] * source[row + Math.clamp(x + j, 0, width - 1)];
                }
                horizontal[row + x] = value;
            }
        }
        for (int y = 0; y < height; y++) {
            int row = y * width;
            for (int j = -radius; j <= radius; j++) {
                int near = Math.clamp(y + j, 0, height - 1) * width;
                float weight = weights[j + radius];
                for (int x = 0; x < width; x++) result[row + x] += weight * horizontal[near + x];
            }
        }
        return result;
    }

    private record Cell(int x, int y) {}
    private record Reference(String fingerprint, List<String> words) {}
    private record Score(String fingerprint, double strength, int positive, int blocks) {}
    record Match(String fingerprint, int positive, int blocks) {}
}
