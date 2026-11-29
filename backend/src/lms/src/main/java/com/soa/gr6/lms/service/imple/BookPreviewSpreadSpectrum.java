package com.soa.gr6.lms.service.imple;

import java.awt.image.BufferedImage;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.UUID;

final class BookPreviewSpreadSpectrum {
    static final String VERSION = "V5";
    static final String CONFIG = "haar128-y-l2-1024-1";
    static final int SIZE = SpreadSpectrumHaar.SIZE;
    static final int VECTOR_LENGTH = 1024;
    static final double ROUND_TRIP_THRESHOLD = 0.70;
    private static final int MIN_BLOCK_SITES = 32;
    private static final int MIN_PAGE_SITES = 256;
    private static final int MIN_PAGE_BLOCKS = 2;
    private static final int STRATA = 16;
    private static final int NEUTRAL_HEADROOM = 8;
    private static final double PEAK_SIGMAS = 3.5;
    private static final double MIN_ALPHA = 0.55;
    private static final double MAX_CLIPPING_FRACTION = 0.001;
    private static final int CACHED_PAGES = 8;
    private static final List<Band> BANDS = List.of(
            new Band(2, SIZE / 2, 0, 3, 5), new Band(2, 0, SIZE / 2, 3, 5),
            new Band(4, SIZE / 4, 0, 6, 9), new Band(4, 0, SIZE / 4, 6, 9));

    private final SpreadSpectrumSequence sequence;
    private final String keyId;
    private final LinkedHashMap<LayoutKey, List<Block>> layouts = new LinkedHashMap<>(16, 0.75f, true);

    BookPreviewSpreadSpectrum(String secret, String keyId) {
        byte[] key = secret.getBytes(StandardCharsets.UTF_8);
        if (key.length < 32 || !keyId.matches("[A-Za-z0-9_-]{1,40}")) {
            throw new IllegalArgumentException("Spread spectrum requires at least 32 secret bytes and a valid key ID");
        }
        this.keyId = keyId;
        this.sequence = new SpreadSpectrumSequence(key);
    }

    String configVersion() {
        return VERSION + ":" + CONFIG + ":" + keyId;
    }

    double[] fingerprint(Context context, int row, int column) {
        return SpreadSpectrumSequence.gaussian(sequence.seed("fingerprint", CONFIG, context.book(), context.master(),
                context.session(), context.page(), row, column), VECTOR_LENGTH);
    }

    SpreadSpectrumSequence.NullGenerator nullFingerprints(Context context) {
        return sequence.new NullGenerator(configVersion(), context);
    }

    Embedding embed(BufferedImage canonical, Context context) throws IOException {
        var base = Raster.canonical(canonical);
        var blocks = layout(base, context);
        var marked = new BufferedImage(base.width(), base.height(), BufferedImage.TYPE_INT_RGB);
        int clipped = 0;
        for (Block block : blocks) {
            double[] coefficients = base.tile(block.x(), block.y());
            if (!block.sites().isEmpty()) {
                SpreadSpectrumHaar.forward(coefficients);
                double[] vector = fingerprint(context, block.row(), block.column());
                for (Site site : block.sites()) coefficients[site.coefficient()] += site.alpha() * vector[site.index()];
                SpreadSpectrumHaar.inverse(coefficients);
            }
            clipped += base.writeTile(marked, block.x(), block.y(), coefficients);
        }
        double clipping = (double) clipped / base.pixels().length;
        if (clipping > MAX_CLIPPING_FRACTION) throw new IOException("V5 embedding clipped too many pixels");
        return new Embedding(marked, blocks, clipping);
    }

    List<Block> layout(BufferedImage canonical, Context context) {
        return layout(Raster.canonical(canonical), context);
    }

    static BufferedImage reference(BufferedImage canonical) {
        var raster = Raster.canonical(canonical);
        var image = new BufferedImage(raster.width(), raster.height(), BufferedImage.TYPE_INT_RGB);
        image.setRGB(0, 0, raster.width(), raster.height(), raster.pixels(), 0, raster.width());
        return image;
    }

    Score verify(BufferedImage raster, List<Block> blocks, Context context) throws IOException {
        var observed = Raster.observed(raster);
        int validBlocks = 0;
        int validSites = 0;
        double weighted = 0;
        for (Block block : blocks) {
            if (block.sites().size() < MIN_BLOCK_SITES) continue;
            double[] coefficients = observed.tile(block.x(), block.y());
            SpreadSpectrumHaar.forward(coefficients);
            double[] vector = fingerprint(context, block.row(), block.column());
            double dot = 0;
            double observedEnergy = 0;
            double expectedEnergy = 0;
            for (Site site : block.sites()) {
                double signal = (coefficients[site.coefficient()] - site.original()) / site.alpha();
                double expected = vector[site.index()];
                dot += signal * expected;
                observedEnergy += signal * signal;
                expectedEnergy += expected * expected;
            }
            if (observedEnergy < 1e-12 || expectedEnergy < 1e-12) continue;
            int count = block.sites().size();
            weighted += count * dot / StrictMath.sqrt(observedEnergy * expectedEnergy);
            validBlocks++;
            validSites += count;
        }
        double cosine = weighted / validSites;
        if (validBlocks < MIN_PAGE_BLOCKS || validSites < MIN_PAGE_SITES || !(cosine >= ROUND_TRIP_THRESHOLD)) {
            throw new IOException("V5 round-trip verification failed (blocks=%d, coefficients=%d, cosine=%.4f)"
                    .formatted(validBlocks, validSites, cosine));
        }
        return new Score(cosine, validBlocks, validSites);
    }

    private List<Block> layout(Raster base, Context context) {
        var key = new LayoutKey(context.book(), context.master(), context.page(), context.canonical());
        synchronized (layouts) {
            var existing = layouts.get(key);
            if (existing != null) return existing;
        }
        var blocks = new ArrayList<Block>();
        boolean[] excluded = new boolean[base.pixels().length];
        for (var box : BookPreviewQrMarks.embeddingBoxes(base.width(), base.height())) {
            for (int y = box.y(); y < box.y() + box.height(); y++) {
                java.util.Arrays.fill(excluded, y * base.width() + box.x(), y * base.width() + box.x() + box.width(), true);
            }
        }
        for (int y = 0; y < base.height(); y += SIZE) {
            for (int x = 0; x < base.width(); x += SIZE) {
                blocks.add(block(base, excluded, context, x, y));
            }
        }
        var result = List.copyOf(blocks);
        synchronized (layouts) {
            layouts.put(key, result);
            if (layouts.size() > CACHED_PAGES) layouts.pollFirstEntry();
        }
        return result;
    }

    private Block block(Raster base, boolean[] excluded, Context context, int x, int y) {
        int row = y / SIZE;
        int column = x / SIZE;
        var locations = new SpreadSpectrumSequence.Stream(sequence.seed("positions", CONFIG, context.book(),
                context.master(), "", context.page(), row, column));
        double[] coefficients = base.tile(x, y);
        SpreadSpectrumHaar.forward(coefficients);
        var sites = new ArrayList<Site>();
        for (int bandIndex = 0; bandIndex < BANDS.size(); bandIndex++) {
            Band band = BANDS.get(bandIndex);
            int stratumWidth = SIZE / band.support() / STRATA;
            int stratumArea = stratumWidth * stratumWidth;
            for (int slot = 0; slot < STRATA * STRATA; slot++) {
                int start = (int) Long.remainderUnsigned(locations.next(), stratumArea);
                int sx = (slot % STRATA) * stratumWidth;
                int sy = (slot / STRATA) * stratumWidth;
                Site best = null;
                for (int offset = 0; offset < stratumArea; offset++) {
                    int choice = (start + offset) % stratumArea;
                    int cx = sx + choice % stratumWidth;
                    int cy = sy + choice / stratumWidth;
                    double alpha = base.alpha(excluded, x + cx * band.support(), y + cy * band.support(), band);
                    if (alpha >= MIN_ALPHA && (best == null || alpha > best.alpha())) {
                        int coefficient = (band.dy() + cy) * SIZE + band.dx() + cx;
                        best = new Site(bandIndex * STRATA * STRATA + slot, coefficient, alpha, coefficients[coefficient]);
                    }
                }
                if (best != null) sites.add(best);
            }
        }
        return new Block(row, column, List.copyOf(sites));
    }

    record Context(UUID book, String master, String session, int page, UUID canonical) {}
    record Embedding(BufferedImage image, List<Block> blocks, double clipping) {}
    record Score(double cosine, int blocks, int coefficients) {}
    record Site(int index, int coefficient, double alpha, double original) {
        int support() { return index < VECTOR_LENGTH / 2 ? 2 : 4; }
        int x() { return coefficient % (SIZE / support()) * support(); }
        int y() { return coefficient / SIZE % (SIZE / support()) * support(); }
    }
    record Block(int row, int column, List<Site> sites) {
        int x() { return column * SIZE; }
        int y() { return row * SIZE; }
    }
    private record LayoutKey(UUID book, String master, int page, UUID canonical) {}
    private record Band(int support, int dx, int dy, double beta, double maxAlpha) {}

    record Raster(int width, int height, int[] pixels, double[] y) {
        static Raster canonical(BufferedImage image) {
            Raster raster = observed(image);
            var base = new Raster(raster.width(), raster.height(), raster.pixels().clone(), raster.y());
            for (int py = 0; py < raster.height(); py++) {
                for (int px = 0; px < raster.width(); px++) {
                    int index = py * raster.width() + px;
                    int gray = raster.pixels()[index] & 255;
                    if ((gray < NEUTRAL_HEADROOM || gray > 255 - NEUTRAL_HEADROOM)
                            && raster.flatNeutral(px, py, gray)) {
                        int value = Math.clamp(gray, NEUTRAL_HEADROOM, 255 - NEUTRAL_HEADROOM);
                        base.pixels()[index] = value * 0x010101;
                        base.y()[index] = value;
                    }
                }
            }
            return base;
        }

        static Raster observed(BufferedImage image) {
            int width = image.getWidth(), height = image.getHeight();
            int[] pixels = image.getRGB(0, 0, width, height, null, 0, width);
            double[] y = new double[pixels.length];
            for (int i = 0; i < pixels.length; i++) {
                int rgb = pixels[i];
                y[i] = (299 * (rgb >>> 16 & 255) + 587 * (rgb >>> 8 & 255) + 114 * (rgb & 255)) / 1000.0;
            }
            return new Raster(width, height, pixels, y);
        }

        private boolean flatNeutral(int px, int py, int gray) {
            for (int row = Math.max(0, py - 1); row <= Math.min(height - 1, py + 1); row++) {
                for (int col = Math.max(0, px - 1); col <= Math.min(width - 1, px + 1); col++) {
                    int rgb = pixels[row * width + col];
                    int blue = rgb & 255;
                    if (blue != (rgb >>> 8 & 255) || blue != (rgb >>> 16 & 255) || Math.abs(gray - blue) > 16) {
                        return false;
                    }
                }
            }
            return true;
        }

        double[] tile(int left, int top) {
            var tile = new double[SIZE * SIZE];
            int w = Math.min(SIZE, width - left), h = Math.min(SIZE, height - top);
            for (int ty = 0; ty < SIZE; ty++) {
                int start = (top + reflect(ty, h)) * width + left;
                for (int tx = 0; tx < SIZE; tx++) tile[ty * SIZE + tx] = y[start + reflect(tx, w)];
            }
            return tile;
        }

        private static int reflect(int index, int length) {
            int period = index % (2 * length);
            return Math.min(period, 2 * length - 1 - period);
        }

        double alpha(boolean[] excluded, int left, int top, Band band) {
            int size = band.support();
            if (left + size > width || top + size > height) return 0;
            int headroom = 255;
            double lo = 255, hi = 0;
            for (int py = top; py < top + size; py++) {
                for (int px = left; px < left + size; px++) {
                    int index = py * width + px;
                    if (excluded[index]) return 0;
                    lo = Math.min(lo, y[index]);
                    hi = Math.max(hi, y[index]);
                    int rgb = pixels[index];
                    for (int shift = 0; shift < 24; shift += 8) {
                        int channel = rgb >>> shift & 255;
                        headroom = Math.min(headroom, Math.min(channel, 255 - channel));
                    }
                }
            }
            double range = hi - lo;
            double texture = range > 50 ? 0.35 : 0.8 + range / 100;
            double limit = headroom * size / (4 * PEAK_SIGMAS);
            return Math.min(limit, Math.clamp(band.beta() * texture, MIN_ALPHA, band.maxAlpha()));
        }

        int writeTile(BufferedImage marked, int left, int top, double[] tile) {
            int clipped = 0;
            int w = Math.min(SIZE, width - left), h = Math.min(SIZE, height - top);
            for (int ty = 0; ty < h; ty++) {
                for (int tx = 0; tx < w; tx++) {
                    int index = (top + ty) * width + left + tx;
                    int delta = (int) Math.round(tile[ty * SIZE + tx] - y[index]);
                    int rgb = pixels[index];
                    int red = (rgb >>> 16 & 255) + delta;
                    int green = (rgb >>> 8 & 255) + delta;
                    int blue = (rgb & 255) + delta;
                    if (Math.min(red, Math.min(green, blue)) < 0 || Math.max(red, Math.max(green, blue)) > 255) clipped++;
                    marked.setRGB(left + tx, top + ty, Math.clamp(red, 0, 255) << 16
                            | Math.clamp(green, 0, 255) << 8 | Math.clamp(blue, 0, 255));
                }
            }
            return clipped;
        }
    }
}
