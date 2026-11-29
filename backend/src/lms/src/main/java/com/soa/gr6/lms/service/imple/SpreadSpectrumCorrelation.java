package com.soa.gr6.lms.service.imple;

import com.soa.gr6.lms.service.imple.BookPreviewSpreadSpectrum.Block;
import com.soa.gr6.lms.service.imple.BookPreviewSpreadSpectrum.Raster;
import org.slf4j.LoggerFactory;

import java.awt.image.BufferedImage;
import java.util.ArrayList;
import java.util.BitSet;
import java.util.List;

final class SpreadSpectrumCorrelation {
    private static final org.slf4j.Logger log = LoggerFactory.getLogger(SpreadSpectrumCorrelation.class);
    private static final double MIN_ENERGY = 1e-10;
    private static final int LENGTH = BookPreviewSpreadSpectrum.VECTOR_LENGTH;
    private static final int SIZE = SpreadSpectrumHaar.SIZE;

    private SpreadSpectrumCorrelation() {}

    static List<Branch> extractLayouts(String name, double weight, BufferedImage suspect, BufferedImage reference,
            List<List<Block>> layouts, int erosion, int minimumSites, double maxBlockError) {
        var source = Raster.observed(suspect);
        var target = Raster.observed(reference);
        var visibility = visibilityIntegral(source, erosion);
        var photometry = photometry(source, target);
        var vectors = layouts.stream().map(_ -> new ArrayList<Vector>()).toList();
        boolean raw = name.equals("raw");
        var grid = layouts.getFirst();
        for (int position = 0; position < grid.size(); position++) {
            var block = grid.get(position);
            double quality = quality(source, target, block, photometry, maxBlockError);
            if (quality <= 0) continue;
            var measured = source.tile(block.x(), block.y());
            SpreadSpectrumHaar.forward(measured);
            var baseline = raw ? null : target.tile(block.x(), block.y());
            if (baseline != null) SpreadSpectrumHaar.forward(baseline);
            for (int i = 0; i < layouts.size(); i++) {
                var layoutBlock = layouts.get(i).get(position);
                var vector = extractVector(layoutBlock, position, measured, baseline, visibility, source.width(),
                        photometry.gain(), quality, minimumSites);
                if (vector != null) vectors.get(i).add(vector);
            }
        }
        return vectors.stream().map(blocks -> new Branch(name, weight, List.copyOf(blocks))).toList();
    }

    private static Vector extractVector(Block block, int position, double[] measured, double[] baseline,
            int[] visibility, int width, double gain, double quality, int minimumSites) {
        var indices = new int[block.sites().size()];
        var signals = new double[indices.length];
        double energy = 0;
        int count = 0;
        for (var site : block.sites()) {
            int x = block.x() + site.x(), y = block.y() + site.y(), size = site.support();
            if (!observed(visibility, width, x, y, size)) continue;
            double original = baseline == null ? site.original() : baseline[site.coefficient()];
            double value = (measured[site.coefficient()] * gain - original) / site.alpha();
            if (!Double.isFinite(value)) continue;
            indices[count] = site.index();
            signals[count++] = value;
            energy += value * value;
        }
        return count >= minimumSites && energy > MIN_ENERGY
                ? new Vector(position, block.row(), block.column(), indices, signals, count,
                        Math.sqrt(energy), count * quality)
                : null;
    }

    static Prepared prepare(List<Branch> branches) {
        var valid = branches.stream().filter(branch -> !branch.blocks().isEmpty()).toList();
        var coefficients = new BitSet();
        var blocks = new java.util.TreeMap<Integer, Vector>();
        for (var branch : valid) {
            for (var block : branch.blocks()) {
                blocks.putIfAbsent(block.position(), block);
                for (int i = 0; i < block.count(); i++) coefficients.set(block.position() * LENGTH + block.indices()[i]);
            }
        }
        return new Prepared(valid, List.copyOf(blocks.values()), coefficients.cardinality());
    }

    record Prepared(List<Branch> branches, List<Vector> blocks, int coefficients) {
        List<String> branchNames() {
            return branches.stream().map(Branch::name).toList();
        }

        Scorer scorer() {
            return new Scorer(this);
        }
    }

    static final class Scorer {
        private final Prepared prepared;
        private final double[][] vectors;

        Scorer(Prepared prepared) {
            this.prepared = prepared;
            int length = prepared.blocks().isEmpty() ? 0 : prepared.blocks().getLast().position() + 1;
            vectors = new double[length][];
            for (var block : prepared.blocks()) vectors[block.position()] = new double[LENGTH];
        }

        double score(Fingerprint fingerprint, String session) {
            for (var block : prepared.blocks()) {
                fingerprint.fill(block.row(), block.column(), vectors[block.position()]);
            }
            double weighted = 0, weight = 0;
            for (var branch : prepared.branches()) {
                double blockSum = 0, blockWeight = 0;
                for (var block : branch.blocks()) {
                    double score = block.cosine(vectors[block.position()]);
                    if (!Double.isFinite(score)) return Double.NaN;
                    if (session != null) {
                        log.debug("V5 session {} branch {} block ({}, {}): cosine={}, sites={}", session,
                                branch.name(), block.row(), block.column(), score, block.count());
                    }
                    blockSum += score * block.weight();
                    blockWeight += block.weight();
                }
                if (blockWeight > 0) {
                    double branchWeight = branch.weight() * blockWeight;
                    weighted += branch.weight() * blockSum;
                    weight += branchWeight;
                    if (session != null) {
                        log.debug("V5 session {} branch {}: cosine={}", session, branch.name(), blockSum / blockWeight);
                    }
                }
            }
            return weight > 0 ? weighted / weight : Double.NaN;
        }
    }

    interface Fingerprint {
        void fill(int row, int column, double[] destination);
    }

    private static int[] visibilityIntegral(Raster raster, int erosion) {
        int width = raster.width(), height = raster.height(), stride = width + 1;
        int[] invalid = new int[stride * (height + 1)];
        for (int y = 0; y < height; y++) {
            int row = 0;
            for (int x = 0; x < width; x++) {
                row += raster.pixels()[y * width + x] >>> 24 == 255 ? 0 : 1;
                invalid[(y + 1) * stride + x + 1] = invalid[y * stride + x + 1] + row;
            }
        }
        if (erosion == 0) return invalid;
        var result = new int[invalid.length];
        for (int y = 0; y < height; y++) {
            int row = 0;
            for (int x = 0; x < width; x++) {
                row += x >= erosion && y >= erosion && x + erosion < width && y + erosion < height
                        && observed(invalid, width, x - erosion, y - erosion, 2 * erosion + 1) ? 0 : 1;
                result[(y + 1) * stride + x + 1] = result[y * stride + x + 1] + row;
            }
        }
        return result;
    }

    private static boolean observed(int[] integral, int width, int x, int y, int size) {
        int stride = width + 1;
        int top = y * stride, bottom = (y + size) * stride;
        return integral[bottom + x + size] - integral[bottom + x] == integral[top + x + size] - integral[top + x];
    }

    private static Photometry photometry(Raster source, Raster target) {
        var a = new int[256];
        var b = new int[256];
        int count = 0;
        for (int y = 0; y < source.height(); y += 4) {
            for (int x = 0; x < source.width(); x += 4) {
                int i = y * source.width() + x;
                if (source.pixels()[i] >>> 24 != 255) continue;
                a[(int) source.y()[i]]++;
                b[(int) target.y()[i]]++;
                count++;
            }
        }
        int ar = quantile(a, count, .95) - quantile(a, count, .05);
        int br = quantile(b, count, .95) - quantile(b, count, .05);
        double gain = Math.min(ar, br) >= 24 ? Math.clamp((double) br / ar, .65, 1.55) : 1;
        return new Photometry(gain, quantile(b, count, .5) - gain * quantile(a, count, .5));
    }

    private static int quantile(int[] histogram, int count, double fraction) {
        int rank = Math.max(1, (int) Math.ceil(count * fraction));
        for (int i = 0; i < histogram.length; i++) {
            rank -= histogram[i];
            if (rank <= 0) return i;
        }
        return 0;
    }

    private static double quality(Raster source, Raster target, Block block, Photometry photometry, double maxError) {
        double error = 0, sharpness = 0, expectedSharpness = 0;
        int count = 0, clipped = 0;
        for (int y = block.y(); y < Math.min(source.height(), block.y() + SIZE); y += 4) {
            for (int x = block.x(); x + 1 < Math.min(source.width(), block.x() + SIZE); x += 4) {
                int i = y * source.width() + x;
                if (source.pixels()[i] >>> 24 != 255 || source.pixels()[i + 1] >>> 24 != 255) continue;
                error += Math.abs(source.y()[i] * photometry.gain() + photometry.offset() - target.y()[i]);
                sharpness += Math.abs(source.y()[i + 1] - source.y()[i]) * photometry.gain();
                expectedSharpness += Math.abs(target.y()[i + 1] - target.y()[i]);
                if ((source.y()[i] >= 254 && target.y()[i] < 250) || (source.y()[i] <= 1 && target.y()[i] > 5)) {
                    clipped++;
                }
                count++;
            }
        }
        if (count == 0 || error / count >= maxError) return 0;
        double clarity = expectedSharpness < count ? 1 : Math.clamp(
                Math.min(sharpness / expectedSharpness, expectedSharpness / Math.max(sharpness, 1)), .2, 1);
        return (1 - error / count / maxError) * clarity * (1 - (double) clipped / count);
    }

    record Branch(String name, double weight, List<Vector> blocks) {}
    private record Photometry(double gain, double offset) {}

    record Vector(int position, int row, int column, int[] indices, double[] signals,
                          int count, double norm, double weight) {
        double cosine(double[] expected) {
            double dot = 0, energy = 0;
            for (int i = 0; i < count; i++) {
                double value = expected[indices[i]];
                dot += signals[i] * value;
                energy += value * value;
            }
            return energy <= MIN_ENERGY ? Double.NaN : Math.clamp(dot / (norm * Math.sqrt(energy)), -1, 1);
        }
    }
}
