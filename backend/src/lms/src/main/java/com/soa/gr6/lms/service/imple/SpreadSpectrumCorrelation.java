package com.soa.gr6.lms.service.imple;

import com.soa.gr6.lms.dto.PreviewTraceResponse.Candidate;
import com.soa.gr6.lms.service.imple.BookPreviewSpreadSpectrum.Block;
import com.soa.gr6.lms.service.imple.BookPreviewSpreadSpectrum.Context;
import com.soa.gr6.lms.service.imple.BookPreviewSpreadSpectrum.Raster;
import org.slf4j.LoggerFactory;

import java.awt.image.BufferedImage;
import java.util.ArrayList;
import java.util.BitSet;
import java.util.Comparator;
import java.util.List;

final class SpreadSpectrumCorrelation {
    private static final org.slf4j.Logger log = LoggerFactory.getLogger(SpreadSpectrumCorrelation.class);
    private static final double MIN_ENERGY = 1e-10;
    private static final int LENGTH = BookPreviewSpreadSpectrum.VECTOR_LENGTH;
    private static final int SIZE = SpreadSpectrumHaar.SIZE;

    private SpreadSpectrumCorrelation() {}

    static Branch extract(String name, double weight, BufferedImage suspect, BufferedImage reference, List<Block> layout,
                          int erosion, int minimumSites, double maxBlockError) {
        var source = Raster.observed(suspect);
        var target = Raster.observed(reference);
        var visibility = visibilityIntegral(source, erosion);
        var photometry = photometry(source, target);
        var blocks = new ArrayList<Vector>();
        for (int i = 0; i < layout.size(); i++) {
            var block = layout.get(i);
            double quality = quality(source, target, block, photometry, maxBlockError);
            if (quality <= 0) continue;
            var measured = source.tile(block.x(), block.y());
            var baseline = target.tile(block.x(), block.y());
            SpreadSpectrumHaar.forward(measured);
            if (!name.equals("raw")) SpreadSpectrumHaar.forward(baseline);
            var indices = new int[block.sites().size()];
            var signals = new double[indices.length];
            double energy = 0;
            int count = 0;
            for (var site : block.sites()) {
                int x = block.x() + site.x(), y = block.y() + site.y(), size = site.support();
                if (!observed(visibility, source.width(), x, y, size)) continue;
                double original = name.equals("raw") ? site.original() : baseline[site.coefficient()];
                double value = (measured[site.coefficient()] * photometry.gain() - original) / site.alpha();
                if (!Double.isFinite(value)) continue;
                indices[count] = site.index();
                signals[count++] = value;
                energy += value * value;
            }
            if (count >= minimumSites && energy > MIN_ENERGY) {
                blocks.add(new Vector(i, block.row(), block.column(), indices, signals, count,
                        Math.sqrt(energy), count * quality));
            }
        }
        return new Branch(name, weight, List.copyOf(blocks));
    }

    static Scores rank(BookPreviewSpreadSpectrum encoder, List<Context> candidates, List<Branch> branches) {
        var valid = branches.stream().filter(branch -> !branch.blocks().isEmpty()).toList();
        var coefficients = new BitSet();
        var blocks = new BitSet();
        for (var branch : valid) {
            for (var block : branch.blocks()) {
                blocks.set(block.position());
                for (int i = 0; i < block.count(); i++) coefficients.set(block.position() * LENGTH + block.indices()[i]);
            }
        }
        var scores = new ArrayList<Candidate>();
        for (Context candidate : candidates) {
            double weighted = 0, weight = 0;
            var vectors = new java.util.HashMap<Integer, double[]>();
            for (var branch : valid) {
                double blockSum = 0, blockWeight = 0;
                for (var block : branch.blocks()) {
                    double[] expected = vectors.computeIfAbsent(block.position(),
                            ignored -> encoder.fingerprint(candidate, block.row(), block.column()));
                    double score = block.cosine(expected);
                    if (!Double.isFinite(score)) continue;
                    if (log.isDebugEnabled()) {
                        log.debug("V5 session {} branch {} block ({}, {}): cosine={}, sites={}", candidate.session(),
                                branch.name(), block.row(), block.column(), score, block.count());
                    }
                    blockSum += score * block.weight();
                    blockWeight += block.weight();
                }
                if (blockWeight > 0) {
                    double branchWeight = branch.weight() * blockWeight;
                    weighted += branch.weight() * blockSum;
                    weight += branchWeight;
                    log.debug("V5 session {} branch {}: cosine={}", candidate.session(), branch.name(), blockSum / blockWeight);
                }
            }
            if (weight > 0) scores.add(new Candidate(candidate.session(), weighted / weight));
        }
        scores.sort(Comparator.comparingDouble(Candidate::score).reversed().thenComparing(Candidate::sessionId));
        return new Scores(List.copyOf(scores), blocks.cardinality(), coefficients.cardinality(),
                valid.stream().map(Branch::name).toList());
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
    record Scores(List<Candidate> candidates, int blocks, int coefficients, List<String> branches) {}
    private record Photometry(double gain, double offset) {}

    private record Vector(int position, int row, int column, int[] indices, double[] signals,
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
