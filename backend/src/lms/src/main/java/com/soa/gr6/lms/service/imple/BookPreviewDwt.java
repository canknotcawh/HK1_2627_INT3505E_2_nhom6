package com.soa.gr6.lms.service.imple;

import com.google.zxing.common.reedsolomon.GenericGF;
import com.google.zxing.common.reedsolomon.ReedSolomonDecoder;
import com.google.zxing.common.reedsolomon.ReedSolomonEncoder;
import com.google.zxing.common.reedsolomon.ReedSolomonException;
import com.soa.gr6.lms.dto.BookPreviewAnalysisResponse.Region;
import com.soa.gr6.lms.dto.BookPreviewAnalysisResponse.Cell;
import com.soa.gr6.lms.dto.BookPreviewAnalysisResponse.Box;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.awt.image.BufferedImage;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HexFormat;
import java.util.List;
import java.util.TreeSet;
import java.util.function.IntUnaryOperator;

final class BookPreviewDwt {
    static final String VERSION = "haar2-hl-qim-rs-v2";
    static final int TILE = 128;
    static final int STEP = 100;
    private static final int SUPPORT = 4;
    private static final int PILOT_BITS = 24;
    private static final int LEGACY_PILOT = 0xD6B429;
    private static final int PILOT = 0xA36E1C;
    private static final int LEGACY_DATA = 10;
    private static final int DATA = 12;
    private static final int TAG = 6;
    private static final int PARITY = 12;
    private static final int WORDS = DATA + TAG + PARITY;
    private static final int MAX_REPORTED_REGIONS = 1024;

    private final SecretKeySpec key;
    private final Slot[] slots;
    private final int tile;
    private final int step;
    private final Kernel kernel;

    BookPreviewDwt(String secret) {
        this(secret, TILE, STEP, Kernel.HAAR_2_HL);
    }

    BookPreviewDwt(String secret, int tile, int step, Kernel kernel) {
        byte[] bytes = secret.getBytes(StandardCharsets.UTF_8);
        if (bytes.length < 32) throw new IllegalArgumentException("Preview DWT key requires at least 32 UTF-8 bytes");
        this.key = new SecretKeySpec(bytes, "HmacSHA256");
        this.tile = tile;
        this.step = step;
        this.kernel = kernel;
        int side = tile / kernel.side;
        int[] indexes = new int[side * side];
        Arrays.setAll(indexes, i -> i);
        // Keyed shuffle supplies a different coefficient layout for each deployment.
        var layout = mac();
        byte[] label = "preview-layout-v1".getBytes(StandardCharsets.US_ASCII);
        var counter = ByteBuffer.allocate(label.length + Integer.BYTES).put(label);
        slots = new Slot[PILOT_BITS + 8 * WORDS];
        for (int i = 0; i < slots.length; i++) {
            counter.putInt(label.length, i);
            int j = i + (int) (Integer.toUnsignedLong(ByteBuffer.wrap(sign(layout, counter.array())).getInt())
                    % (indexes.length - i));
            int index = indexes[j];
            indexes[j] = indexes[i];
            slots[i] = new Slot(index % side * kernel.side, index / side * kernel.side);
        }
    }

    void draw(BufferedImage image, String fingerprint, int page) {
        int width = image.getWidth();
        int height = image.getHeight();
        int[] pixels = image.getRGB(0, 0, width, height, null, 0, width);
        var tagger = mac();
        var encoder = new ReedSolomonEncoder(GenericGF.QR_CODE_FIELD_256);
        for (int y = 0; y + tile <= height; y += tile) {
            for (int x = 0; x + tile <= width; x += tile) {
                int[] words = encode(fingerprint, page, y / tile + 1, x / tile + 1, tagger, encoder);
                for (int i = 0; i < slots.length; i++) {
                    int dataBit = i - PILOT_BITS;
                    int bit = dataBit < 0 ? pilotBit(PILOT, i) : (words[dataBit / 8] >>> (7 - dataBit % 8)) & 1;
                    var slot = slots[i];
                    if (kernel == Kernel.HAAR_2_HL) embed(pixels, width, x + slot.x(), y + slot.y(), bit);
                    else embedWeighted(pixels, width, x + slot.x(), y + slot.y(), bit);
                }
            }
        }
        image.setRGB(0, 0, width, height, pixels, 0, width);
    }

    Read read(BufferedImage image, boolean searchOffsets) {
        if (image.getWidth() < tile || image.getHeight() < tile) return new Read(List.of(), 0);
        var coefficients = coefficients(image);
        var regions = new ArrayList<Region>();
        var tokens = new TreeSet<String>();
        int checked = readGrid(coefficients, 0, 0, regions, tokens);
        // A translation changes the grid phase. Search pixel offsets with the pilot before decoding ECC.
        if (searchOffsets) {
            var tagger = mac();
            var decoder = new ReedSolomonDecoder(GenericGF.QR_CODE_FIELD_256);
            for (int y = 0; y + tile <= coefficients.height(); y++) {
                for (int x = 0; x + tile <= coefficients.width(); x++) {
                    if (x % tile == 0 && y % tile == 0) continue;
                    checked++;
                    int dataLength = pilotDataLength(coefficients, x, y);
                    if (dataLength != 0) {
                        var mark = decode(coefficients, x, y, dataLength, decoder, tagger);
                        if (mark != null) {
                            tokens.add(mark.fingerprint());
                            addRegion(regions, mark);
                        }
                    }
                }
            }
        }
        return new Read(List.copyOf(regions), checked, List.copyOf(tokens));
    }

    private int readGrid(Coefficients coefficients, int left, int top, List<Region> regions, TreeSet<String> tokens) {
        var tagger = mac();
        var decoder = new ReedSolomonDecoder(GenericGF.QR_CODE_FIELD_256);
        int checked = 0;
        for (int y = top; y + tile <= coefficients.height(); y += tile) {
            for (int x = left; x + tile <= coefficients.width(); x += tile) {
                checked++;
                int dataLength = pilotDataLength(coefficients, x, y);
                var mark = dataLength == 0 ? null : decode(coefficients, x, y, dataLength, decoder, tagger);
                if (mark != null) tokens.add(mark.fingerprint());
                addRegion(regions, mark == null ? new Region(x, y, tile, tile, null, null, null) : mark);
            }
        }
        return checked;
    }

    private static void addRegion(List<Region> regions, Region region) {
        if (regions.size() < MAX_REPORTED_REGIONS || region.fingerprint() != null) regions.add(region);
    }

    private int pilotDataLength(Coefficients coefficients, int x, int y) {
        return pilotDataLength(i -> readBit(coefficients, x, y, slots[i]));
    }

    private int pilotDataLength(IntUnaryOperator bits) {
        int mismatches = 0;
        int legacyMismatches = 0;
        for (int i = 0; i < PILOT_BITS; i++) {
            int bit = bits.applyAsInt(i);
            if (bit != pilotBit(PILOT, i)) mismatches++;
            if (bit != pilotBit(LEGACY_PILOT, i)) legacyMismatches++;
            if (mismatches > 2 && legacyMismatches > 2) return 0;
        }
        return mismatches <= 2 ? DATA : LEGACY_DATA;
    }

    private Region decode(Coefficients coefficients, int x, int y, int dataLength, ReedSolomonDecoder decoder, Mac tagger) {
        int[] words = rawWords(coefficients, x, y, dataLength + TAG + PARITY);
        return decodeWords(words, x, y, dataLength, decoder, tagger);
    }

    private Region decodeWords(int[] words, int x, int y, int dataLength, ReedSolomonDecoder decoder, Mac tagger) {
        try {
            int corrected = decoder.decodeWithECCount(words, PARITY);
            byte[] payload = new byte[dataLength + TAG];
            for (int i = 0; i < payload.length; i++) payload[i] = (byte) words[i];
            byte[] expected = Arrays.copyOf(sign(tagger, Arrays.copyOf(payload, dataLength)), TAG);
            int page = ByteBuffer.wrap(payload).getInt(6);
            if (page < 1 || !MessageDigest.isEqual(expected, Arrays.copyOfRange(payload, dataLength, payload.length))) return null;
            Cell cell = dataLength == DATA ? new Cell(Byte.toUnsignedInt(payload[10]), Byte.toUnsignedInt(payload[11])) : null;
            if (cell != null && (cell.row() == 0 || cell.column() == 0)) return null;
            return new Region(x, y, tile, tile, HexFormat.of().formatHex(payload, 0, 6), page, corrected, cell, null, true);
        } catch (ReedSolomonException | IllegalArgumentException invalid) {
            return null;
        }
    }

    VotePlane votePlane(BufferedImage image, double weight) {
        return new VotePlane(coefficients(image), weight);
    }

    VotedBlock voteBlock(List<VotePlane> planes, int x, int y) {
        if (planes.isEmpty()) return null;
        double totalWeight = planes.stream().mapToDouble(VotePlane::weight).sum();
        var weightsForOne = new double[slots.length];
        for (var plane : planes) {
            for (int i = 0; i < slots.length; i++) {
                weightsForOne[i] += plane.weight() * readBit(plane.coefficients(), x, y, slots[i]);
            }
        }
        IntUnaryOperator bits = i -> {
            double difference = weightsForOne[i] * 2 - totalWeight;
            if (Math.abs(difference) < 1e-9) return -1;
            return difference > 0 ? 1 : 0;
        };
        int dataLength = pilotDataLength(bits);
        if (dataLength == 0) return null;
        var words = new int[dataLength + TAG + PARITY];
        int bitCount = PILOT_BITS + 8 * words.length;
        for (int i = PILOT_BITS; i < bitCount; i++) {
            int bit = bits.applyAsInt(i);
            if (bit < 0) return null;
            int word = (i - PILOT_BITS) / 8;
            words[word] = words[word] * 2 + bit;
        }
        var region = decodeWords(words, x, y, dataLength, new ReedSolomonDecoder(GenericGF.QR_CODE_FIELD_256), mac());
        if (region == null) return null;
        double support = 0;
        for (int i = 0; i < bitCount; i++) {
            int p = i - PILOT_BITS;
            int expected = p < 0 ? pilotBit(dataLength == DATA ? PILOT : LEGACY_PILOT, i)
                    : (words[p / 8] >>> (7 - p % 8)) & 1;
            support += expected == 1 ? weightsForOne[i] : totalWeight - weightsForOne[i];
        }
        return new VotedBlock(region, Math.min(1, support / (bitCount * totalWeight)));
    }

    record VotePlane(Coefficients coefficients, double weight) {}

    record VotedBlock(Region region, double agreement) {}

    private int[] rawWords(Coefficients coefficients, int x, int y, int length) {
        int[] words = new int[length];
        for (int i = 0; i < 8 * length; i++) {
            words[i / 8] = (words[i / 8] << 1) | readBit(coefficients, x, y, slots[PILOT_BITS + i]);
        }
        return words;
    }

    int bitErrors(BufferedImage image, int x, int y, String fingerprint, int page, int row, int column) {
        int[] measured = rawWords(coefficients(image), x, y, WORDS);
        int[] expected = encode(fingerprint, page, row, column, mac(), new ReedSolomonEncoder(GenericGF.QR_CODE_FIELD_256));
        int errors = 0;
        for (int i = 0; i < WORDS; i++) errors += Integer.bitCount(measured[i] ^ expected[i]);
        return errors;
    }

    String expectedBits(String fingerprint, int page, int row, int column) {
        return bitString(encode(fingerprint, page, row, column, mac(), new ReedSolomonEncoder(GenericGF.QR_CODE_FIELD_256)));
    }

    List<SignatureSite> signatureSites() {
        var sites = new ArrayList<SignatureSite>();
        for (int bit = 0; bit < 8 * WORDS; bit++) {
            // Exclude the page and cell fields, which are shared by every session at this location.
            if (bit >= 48 && bit < DATA * 8) continue;
            var slot = slots[PILOT_BITS + bit];
            sites.add(new SignatureSite(bit, slot.x(), slot.y()));
        }
        return List.copyOf(sites);
    }

    record SignatureSite(int bit, int x, int y) {}

    private static String bitString(int[] words) {
        var bits = new StringBuilder(8 * words.length);
        for (int word : words) {
            for (int bit = 7; bit >= 0; bit--) bits.append((word >>> bit) & 1);
        }
        return bits.toString();
    }

    static int encodedBits() {
        return 8 * WORDS;
    }

    private static int[] encode(String fingerprint, int page, int row, int column, Mac tagger, ReedSolomonEncoder encoder) {
        byte[] data = ByteBuffer.allocate(DATA).put(HexFormat.of().parseHex(fingerprint)).putInt(page)
                .put((byte) row).put((byte) column).array();
        byte[] tag = sign(tagger, data);
        int[] words = new int[WORDS];
        for (int i = 0; i < DATA; i++) words[i] = data[i] & 255;
        for (int i = 0; i < TAG; i++) words[DATA + i] = tag[i] & 255;
        encoder.encode(words, PARITY);
        return words;
    }

    private static int pilotBit(int pilot, int index) {
        return (pilot >>> index) & 1;
    }

    static Box originalBox(int width, int height, Cell cell) {
        if (cell.row() < 1 || cell.column() < 1 || cell.row() > height / TILE || cell.column() > width / TILE) return null;
        return new Box((cell.column() - 1) * TILE, (cell.row() - 1) * TILE, TILE, TILE);
    }

    Region bestAlignedTile(BufferedImage image, List<Region> candidates) {
        var coefficients = coefficients(image);
        Region best = candidates.getFirst();
        double minimum = Double.POSITIVE_INFINITY;
        int fewestNegativePilot = Integer.MAX_VALUE;
        for (var mark : candidates) {
            double residual = 0;
            int negativePilot = 0;
            for (int i = 0; i < slots.length; i++) {
                var slot = slots[i];
                double value = coefficients.at(mark.x() + slot.x(), mark.y() + slot.y());
                residual += Math.abs(value - quantize(value) * step);
                if (i < PILOT_BITS && pilotBit(PILOT, i) == 1 && value < 0) negativePilot++;
            }
            // On flat areas the embedder resolves a zero coefficient to the positive odd bin.
            if (residual < minimum || residual == minimum && negativePilot < fewestNegativePilot) {
                minimum = residual;
                fewestNegativePilot = negativePilot;
                best = mark;
            }
        }
        return best;
    }

    private int readBit(Coefficients coefficients, int x, int y, Slot slot) {
        return quantize(coefficients.at(x + slot.x(), y + slot.y())) & 1;
    }

    private int quantize(double coefficient) {
        return (int) Math.floor(coefficient / step + 0.5);
    }

    private void embedWeighted(int[] pixels, int width, int x, int y, int bit) {
        double coefficient = kernel.coefficient(pixels, width, x, y);
        int bin = quantize(coefficient);
        if ((bin & 1) != bit) bin += coefficient < bin * step ? -1 : 1;
        double target = bin * step;
        if (target > kernel.maximum || target < -kernel.maximum) target -= Math.copySign(2.0 * step, target);
        double residual = target - coefficient;
        int direction = residual < 0 ? -1 : 1;
        while (Math.abs(residual) > kernel.maxTap) {
            for (int row = 0; row < kernel.side && Math.abs(residual) > kernel.maxTap; row++) {
                for (int column = 0; column < kernel.side && Math.abs(residual) > kernel.maxTap; column++) {
                    int index = (y + row) * width + x + column;
                    double tap = kernel.taps[row * kernel.side + column];
                    int delta = tap < 0 ? -direction : direction;
                    int adjusted = green(pixels[index]) + delta;
                    if (adjusted < 0 || adjusted > 255) continue;
                    pixels[index] = (pixels[index] & 0xffff00ff) | (adjusted << 8);
                    residual -= tap * delta;
                }
            }
        }
    }

    private Coefficients coefficients(BufferedImage image) {
        if (kernel == Kernel.HAAR_2_HL) return new Coefficients(image.getWidth(), image.getHeight(), integralGreen(image), null, kernel);
        return new Coefficients(image.getWidth(), image.getHeight(), null,
                image.getRGB(0, 0, image.getWidth(), image.getHeight(), null, 0, image.getWidth()), kernel);
    }

    private void embed(int[] pixels, int width, int x, int y, int bit) {
        int coefficient = 0;
        for (int row = 0; row < SUPPORT; row++) {
            for (int column = 0; column < SUPPORT; column++) {
                int green = (pixels[(y + row) * width + x + column] >>> 8) & 255;
                coefficient += column < SUPPORT / 2 ? green : -green;
            }
        }
        int bin = quantize(coefficient);
        if ((bin & 1) != bit) bin += coefficient < bin * step ? -1 : 1;
        int target = bin * step;
        if (Math.abs(target) > 8 * 255) target -= Integer.signum(target) * 2 * step;
        // Update the two halves with opposite signs, distributing the residual across unclipped pixels.
        int residual = target - coefficient;
        int direction = Integer.signum(residual);
        while (residual != 0) {
            for (int row = 0; row < SUPPORT && residual != 0; row++) {
                for (int column = 0; column < SUPPORT && residual != 0; column++) {
                    int index = (y + row) * width + x + column;
                    int green = (pixels[index] >>> 8) & 255;
                    int adjusted = green + (column < SUPPORT / 2 ? direction : -direction);
                    if (adjusted < 0 || adjusted > 255) continue;
                    pixels[index] = (pixels[index] & 0xffff00ff) | (adjusted << 8);
                    residual -= direction;
                }
            }
        }
    }

    private Mac mac() {
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(key);
            return mac;
        } catch (GeneralSecurityException error) {
            throw new IllegalStateException("HMAC-SHA256 is required", error);
        }
    }

    private static byte[] sign(Mac mac, byte[] data) {
        return mac.doFinal(data);
    }

    // A summed-area table evaluates the level-two horizontal Haar detail at any pixel phase.
    private static int[] integralGreen(BufferedImage image) {
        int width = image.getWidth();
        int stride = width + 1;
        int[] sums = new int[stride * (image.getHeight() + 1)];
        int[] row = new int[width];
        for (int y = 0; y < image.getHeight(); y++) {
            image.getRGB(0, y, width, 1, row, 0, width);
            int total = 0;
            for (int x = 0; x < width; x++) {
                total += green(row[x]);
                sums[(y + 1) * stride + x + 1] = sums[y * stride + x + 1] + total;
            }
        }
        return sums;
    }

    private record Coefficients(int width, int height, int[] sums, int[] pixels, Kernel kernel) {
        double at(int x, int y) {
            if (sums == null) return kernel.coefficient(pixels, width, x, y);
            int stride = width + 1;
            int top = y * stride + x;
            int bottom = top + SUPPORT * stride;
            return 2 * (sums[bottom + 2] - sums[top + 2])
                    - (sums[bottom] - sums[top]) - (sums[bottom + 4] - sums[top + 4]);
        }
    }

    private static int green(int pixel) {
        return (pixel >>> 8) & 255;
    }

    enum Kernel {
        HAAR_1_HL(new double[] {2, -2, 2, -2}, 2),
        HAAR_2_HL(new double[] {1, 1, -1, -1, 1, 1, -1, -1, 1, 1, -1, -1, 1, 1, -1, -1}, 4),
        HAAR_2_LH(new double[] {1, 1, 1, 1, 1, 1, 1, 1, -1, -1, -1, -1, -1, -1, -1, -1}, 4),
        DB2_1_HL(db2Taps(), 4);

        private final int side;
        private final double[] taps;
        private final double maximum;
        private final double maxTap;

        Kernel(double[] taps, int side) {
            this.side = side;
            this.taps = taps;
            this.maximum = Arrays.stream(taps).filter(tap -> tap > 0).sum() * 255;
            this.maxTap = Arrays.stream(taps).map(Math::abs).max().orElseThrow();
        }

        private double coefficient(int[] pixels, int width, int x, int y) {
            double value = 0;
            for (int row = 0; row < side; row++) {
                for (int column = 0; column < side; column++) {
                    value += taps[row * side + column] * green(pixels[(y + row) * width + x + column]);
                }
            }
            return value;
        }

        private static double[] db2Taps() {
            double root3 = Math.sqrt(3);
            double denominator = 4 * Math.sqrt(2);
            double[] low = { (1 + root3) / denominator, (3 + root3) / denominator,
                    (3 - root3) / denominator, (1 - root3) / denominator };
            double[] high = { low[3], -low[2], low[1], -low[0] };
            double[] taps = new double[16];
            Arrays.setAll(taps, i -> 4 * low[i / 4] * high[i % 4]);
            return taps;
        }
    }

    private record Slot(int x, int y) {}

    record Read(List<Region> regions, int checked, List<String> tokens) {
        Read(List<Region> regions, int checked) {
            this(regions, checked, List.of());
        }
    }
}
