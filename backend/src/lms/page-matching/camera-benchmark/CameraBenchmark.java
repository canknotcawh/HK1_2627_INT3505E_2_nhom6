package com.soa.gr6.lms.service.imple;

import java.awt.image.BufferedImage;
import java.lang.management.ManagementFactory;
import java.lang.management.MemoryType;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import javax.imageio.ImageIO;

public class CameraBenchmark {
    private static final int NULLS = 100;
    private static final String[] FILTERS = {"raw", "notch", "color", "gamma", "contrast", "wiener", "median", "deblock"};
    private static final int[] EROSION = {1, 3, 1, 1, 1, 12, 6, 2};
    private static final double[] WEIGHTS = {1, .06, .08, .08, .08, .05, .04, .06};

    public static void main(String[] args) throws Exception {
        var source = Path.of(args[1]);
        var root = Path.of(args[2]);
        var rows = Files.readAllLines(Path.of(args[3])).stream().filter(line -> !line.isBlank())
                .map(line -> line.split("\\|")).toList();
        String secret = System.getenv("APP_BOOK_PREVIEW_SPREAD_SPECTRUM_SECRET");
        if (secret == null) throw new IllegalArgumentException("Set the matching local V5 key in the environment");
        for (var group : rows.stream().map(row -> row[0]).distinct().toList()) {
            var entries = rows.stream().filter(row -> row[0].equals(group)).toList();
            var first = entries.getFirst();
            var encoder = new BookPreviewSpreadSpectrum(secret, first[6].substring(first[6].lastIndexOf(':') + 1));
            var contexts = new ArrayList<BookPreviewSpreadSpectrum.Context>();
            for (var row : entries) {
                if (!encoder.configVersion().equals(row[6]) || !first[2].equals(row[2]) || !first[3].equals(row[3])
                        || !first[4].equals(row[4]) || !first[5].equals(row[5])) {
                    throw new IllegalArgumentException("A benchmark group must share canonical and encoder configuration");
                }
                contexts.add(new BookPreviewSpreadSpectrum.Context(UUID.fromString(row[2]), row[3],
                        row[1], Integer.parseInt(row[0]), UUID.fromString(row[4])));
            }
            var canonical = read(source.resolve(first[5]));
            var context = contexts.getFirst();
            var layout = encoder.layout(canonical, context);
            var generator = encoder.nullFingerprints(context);
            var page = root.resolve(group);
            if (args[0].equals("export")) {
                Files.createDirectories(page.resolve("templates"));
                write(BookPreviewSpreadSpectrum.reference(canonical), page.resolve("reference.png"));
                Files.write(page.resolve("sessions.txt"), contexts.stream().map(BookPreviewSpreadSpectrum.Context::session).toList());
                for (var candidate : contexts) {
                    write(encoder.embed(canonical, candidate).image(), page.resolve("templates").resolve(candidate.session() + ".png"));
                }
                var base = BookPreviewSpreadSpectrum.Raster.canonical(canonical);
                for (int i = 0; i < NULLS; i++) {
                    int sample = i;
                    write(embedNull(base, layout, (r, c, v) -> generator.fill(sample, r, c, v)),
                            page.resolve("templates").resolve("null-" + i + ".png"));
                }
            } else if (args[0].equals("baseline")) {
                try (var cases = Files.list(page.resolve("cases"))) {
                    for (var path : cases.sorted().toList()) {
                        baseline(path, encoder, contexts, layout, generator);
                    }
                }
            } else {
                throw new IllegalArgumentException("Expected export or baseline");
            }
        }
    }

    private static BufferedImage embedNull(BookPreviewSpreadSpectrum.Raster base,
            List<BookPreviewSpreadSpectrum.Block> layout, SpreadSpectrumCorrelation.Fingerprint fingerprint) throws Exception {
        var marked = new BufferedImage(base.width(), base.height(), BufferedImage.TYPE_INT_RGB);
        var vector = new double[BookPreviewSpreadSpectrum.VECTOR_LENGTH];
        int clipped = 0;
        for (var block : layout) {
            var tile = base.tile(block.x(), block.y());
            if (!block.sites().isEmpty()) {
                fingerprint.fill(block.row(), block.column(), vector);
                SpreadSpectrumHaar.forward(tile);
                for (var site : block.sites()) tile[site.coefficient()] += site.alpha() * vector[site.index()];
                SpreadSpectrumHaar.inverse(tile);
            }
            clipped += base.writeTile(marked, block.x(), block.y(), tile);
        }
        if (clipped > (long) base.width() * base.height() * .001) {
            throw new IllegalStateException("Null embedding exceeds V5 clipping limit");
        }
        return marked;
    }

    private static void baseline(Path path, BookPreviewSpreadSpectrum encoder,
            List<BookPreviewSpreadSpectrum.Context> contexts, List<BookPreviewSpreadSpectrum.Block> layout,
            SpreadSpectrumSequence.NullGenerator generator) throws Exception {
        var pools = ManagementFactory.getMemoryPoolMXBeans().stream()
                .filter(pool -> pool.getType() == MemoryType.HEAP).toList();
        pools.forEach(pool -> pool.resetPeakUsage());
        long start = System.nanoTime();
        var branches = new ArrayList<SpreadSpectrumCorrelation.Branch>();
        for (int i = 0; i < FILTERS.length; i++) {
            String filter = FILTERS[i];
            var suspect = path.resolve(filter + "-suspect.png");
            if (Files.exists(suspect)) {
                branches.addAll(SpreadSpectrumCorrelation.extractLayouts(filter, WEIGHTS[i], read(suspect),
                        read(path.resolve(filter + "-reference.png")), List.of(layout), EROSION[i], 48, 32));
            }
        }
        var prepared = SpreadSpectrumCorrelation.prepare(branches);
        var scorer = prepared.scorer();
        var lines = new ArrayList<String>();
        for (var context : contexts) {
            double score = scorer.score((r, c, v) -> System.arraycopy(encoder.fingerprint(context, r, c), 0, v, 0, v.length), null);
            lines.add(context.session() + "\t" + score);
        }
        for (int i = 0; i < NULLS; i++) {
            int sample = i;
            double score = scorer.score((r, c, v) -> generator.fill(sample, r, c, v), null);
            lines.add("null-" + i + "\t" + score);
        }
        Files.write(path.resolve("baseline.tsv"), lines);
        Files.writeString(path.resolve("baseline-ms.txt"), Double.toString((System.nanoTime() - start) / 1e6));
        Files.writeString(path.resolve("baseline-heap.txt"),
                Long.toString(pools.stream().mapToLong(pool -> pool.getPeakUsage().getUsed()).sum()));
    }

    private static BufferedImage read(Path path) throws Exception {
        var image = ImageIO.read(path.toFile());
        if (image == null) throw new IllegalArgumentException("Invalid image " + path);
        return image;
    }

    private static void write(BufferedImage image, Path path) throws Exception {
        ImageIO.write(image, "png", path.toFile());
    }
}
