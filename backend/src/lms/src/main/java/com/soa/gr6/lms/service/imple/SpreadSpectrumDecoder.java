package com.soa.gr6.lms.service.imple;

import com.soa.gr6.lms.dto.PreviewTraceResponse;
import com.soa.gr6.lms.dto.PreviewTraceResponse.PageMatch;
import com.soa.gr6.lms.dto.PreviewTraceResponse.Ranking;
import com.soa.gr6.lms.dto.PreviewTraceResponse.Status;
import com.soa.gr6.lms.dto.PreviewTraceResponse.Thresholds;
import com.soa.gr6.lms.dto.PreviewTraceResponse.Validation;
import com.soa.gr6.lms.service.PageMatchingService;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.Semaphore;
import java.util.stream.Collectors;

@Service
public class SpreadSpectrumDecoder {
    private static final String METHOD = "DWT_SPREAD_SPECTRUM";
    private static final int CANDIDATE_LIMIT = 64;
    private static final List<Filter> FILTERS = List.of(
            new Filter("notch", .06, 3), new Filter("color", .08, 1), new Filter("gamma", .08, 1),
            new Filter("contrast", .08, 1), new Filter("wiener", .05, 12), new Filter("median", .04, 6),
            new Filter("deblock", .06, 2));

    private final PageMatchingService matching;
    private final PreviewQrDecoder qr;
    private final BookPreviewForensicsStore storage;
    private final BookPreviewServiceImpl previews;
    private final Thresholds thresholds;
    private final int minBlockSites;
    private final int minBlocks;
    private final int minSites;
    private final double maxAlignmentError;
    private final double maxBlockError;
    private final Semaphore slots = new Semaphore(1);

    SpreadSpectrumDecoder(PageMatchingService matching, PreviewQrDecoder qr, BookPreviewForensicsStore storage,
            BookPreviewServiceImpl previews,
            @Value("${app.book-preview.trace.detection-threshold:0.70}") double detection,
            @Value("${app.book-preview.trace.minimum-margin:0.30}") double margin,
            @Value("${app.book-preview.trace.min-block-sites:48}") int minBlockSites,
            @Value("${app.book-preview.trace.min-blocks:4}") int minBlocks,
            @Value("${app.book-preview.trace.min-sites:512}") int minSites,
            @Value("${app.book-preview.trace.max-alignment-error:2.5}") double maxAlignmentError,
            @Value("${app.book-preview.trace.max-block-error:32}") double maxBlockError) {
        if (!(detection > 0 && detection <= 1 && margin > 0 && margin <= 2)
                || minBlockSites < 2 || minBlockSites > BookPreviewSpreadSpectrum.VECTOR_LENGTH
                || minBlocks < 1 || minSites < minBlockSites
                || !(maxAlignmentError > 0 && maxAlignmentError <= 10 && maxBlockError > 0 && maxBlockError <= 255)) {
            throw new IllegalArgumentException("Invalid V5 trace thresholds");
        }
        this.matching = matching;
        this.qr = qr;
        this.storage = storage;
        this.previews = previews;
        this.thresholds = new Thresholds(detection, margin);
        this.minBlockSites = minBlockSites;
        this.minBlocks = minBlocks;
        this.minSites = minSites;
        this.maxAlignmentError = maxAlignmentError;
        this.maxBlockError = maxBlockError;
    }

    public PreviewTraceResponse analyze(MediaType type, InputStream image) throws IOException {
        if (!slots.tryAcquire()) throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "TRACE_BUSY");
        try {
            byte[] bytes = BookPreviewImages.readEvidence(image);
            var input = BookPreviewImages.readImage(bytes, MediaType.IMAGE_JPEG.includes(type));
            var qrResult = qr.decodeQr(input);
            if (qrResult.fingerprint() != null) {
                return new PreviewTraceResponse(Status.MATCHED, "QR", BookPreviewQrMarks.VERSION,
                        qrResult.fingerprint(), null, null, List.of(), qrResult.regions(), List.of());
            }
            return analyzeV5(type, bytes);
        } finally {
            slots.release();
        }
    }

    PreviewTraceResponse analyzeV5(MediaType type, byte[] bytes) throws IOException {
        var match = matching.alignPreview(type, bytes);
        if (!"matched".equals(match.status())) {
            return insufficient(null, List.of(), "ambiguous".equals(match.status()) ? "AMBIGUOUS_PAGE" : "NO_PAGE_MATCH");
        }
        String pdf = match.documentId();
        int page = match.pageNumber();
        var rows = storage.spreadIssuances(pdf, page, CANDIDATE_LIMIT + 1);
        if (rows.size() > CANDIDATE_LIMIT) {
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "TRACE_CANDIDATE_LIMIT");
        }
        UUID book = rows.stream().map(BookPreviewForensicsStore.SpreadIssuance::book).distinct().count() == 1
                ? rows.getFirst().book() : null;
        var align = match.alignment();
        var pageMatch = new PageMatch(book, pdf, page, match.method(),
                align == null ? null : align.medianError(), align == null ? null : align.inlierRatio(),
                align == null ? null : align.validFraction());
        if (rows.isEmpty()) return insufficient(pageMatch, List.of(), "NO_CANDIDATE");
        if (align == null || align.medianError() == null || align.inlierRatio() == null
                || !(align.medianError() <= maxAlignmentError && align.inlierRatio() >= .45)) {
            return insufficient(pageMatch, List.of(), "LOW_ALIGNMENT");
        }
        var raw = readPng(align.alignedImagePng());
        var mask = readPng(align.validMaskPng());
        var groups = rows.stream().collect(Collectors.groupingBy(row -> new Group(row.book(), row.canonical(), row.config()),
                LinkedHashMap::new, Collectors.toList()));
        var rankings = new ArrayList<Ranking>();
        for (var entry : groups.entrySet()) {
            Group group = entry.getKey();
            var encoder = previews.spreadEncoder(group.config());
            if (encoder == null) throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "TRACE_KEY_UNAVAILABLE");
            var canonical = storage.image(group.canonical());
            if (!sameSize(raw, canonical) || !sameSize(raw, mask)) {
                throw new IOException("Worker preview raster dimensions differ from the issued canonical");
            }
            var contexts = entry.getValue().stream().map(row -> new BookPreviewSpreadSpectrum.Context(
                    row.book(), pdf, row.session(), page, row.canonical().id())).toList();
            var layout = encoder.layout(canonical, contexts.getFirst());
            var baseline = BookPreviewSpreadSpectrum.reference(canonical);
            var pair = maskedPair(raw, mask, baseline);
            excludeOcclusions(pair);
            var branches = branches(pair, layout);
            var scores = SpreadSpectrumCorrelation.rank(encoder, contexts, branches);
            rankings.add(ranking(group, scores));
        }
        if (rankings.size() != 1) return insufficient(pageMatch, rankings, "INCOMPARABLE_CONFIGURATIONS");
        Ranking ranking = rankings.getFirst();
        var reasons = new ArrayList<String>();
        if (rows.size() == 1) reasons.add("SINGLE_CANDIDATE");
        if (!ranking.validation().evidencePassed()) reasons.add("INSUFFICIENT_COEFFICIENTS");
        if (ranking.top1Score() != null && !ranking.validation().thresholdPassed()) reasons.add("LOW_SCORE");
        if (ranking.margin() != null && !ranking.validation().marginPassed()) reasons.add("LOW_MARGIN");
        if (reasons.isEmpty() && ranking.validation().thresholdPassed() && ranking.validation().marginPassed()) {
            return new PreviewTraceResponse(Status.MATCHED, METHOD, BookPreviewSpreadSpectrum.VERSION,
                    ranking.candidates().getFirst().sessionId(), pageMatch, thresholds, rankings, List.of(), List.of());
        }
        if (reasons.isEmpty()) reasons.add("INSUFFICIENT_COEFFICIENTS");
        return insufficient(pageMatch, rankings, reasons.toArray(String[]::new));
    }

    private List<SpreadSpectrumCorrelation.Branch> branches(RasterPair pair,
            List<BookPreviewSpreadSpectrum.Block> layout) throws IOException {
        var result = new ArrayList<SpreadSpectrumCorrelation.Branch>();
        result.add(SpreadSpectrumCorrelation.extract("raw", 1, pair.suspect(), pair.reference(),
                layout, 1, minBlockSites, maxBlockError));
        var suspect = BookPreviewImages.toPng(pair.suspect());
        var reference = BookPreviewImages.toPng(pair.reference());
        for (Filter filter : FILTERS) {
            var branch = matching.preprocessPreview(filter.id(), suspect, reference);
            if (!branch.usable()) continue;
            var a = readPng(branch.suspectPng());
            var b = readPng(branch.referencePng());
            if (!sameSize(a, pair.suspect()) || !sameSize(a, b)) throw new IOException("Invalid preprocessing dimensions");
            var masked = maskedPair(a, pair.suspect(), b);
            result.add(SpreadSpectrumCorrelation.extract(filter.id(), filter.weight(), masked.suspect(), masked.reference(),
                    layout, filter.erosion(), minBlockSites, maxBlockError));
        }
        return result;
    }

    private Ranking ranking(Group group, SpreadSpectrumCorrelation.Scores result) {
        var scores = result.candidates();
        Double top1 = scores.isEmpty() ? null : scores.getFirst().score();
        Double top2 = scores.size() < 2 ? null : scores.get(1).score();
        Double margin = top2 == null ? null : top1 - top2;
        var validation = new Validation(top1 != null && top1 >= thresholds.detection(),
                margin != null && margin >= thresholds.minimumMargin(),
                result.blocks() >= minBlocks && result.coefficients() >= minSites, true, true);
        return new Ranking(group.book(), group.config(), scores, top1, top2, margin, result.blocks(),
                result.coefficients(), result.branches(), validation);
    }

    private PreviewTraceResponse insufficient(PageMatch page, List<Ranking> rankings, String... reasons) {
        return new PreviewTraceResponse(Status.INSUFFICIENT_EVIDENCE, METHOD, BookPreviewSpreadSpectrum.VERSION,
                null, page, thresholds, List.copyOf(rankings), List.of(), List.of(reasons));
    }

    private static BufferedImage readPng(String encoded) throws IOException {
        if (encoded == null || encoded.length() > 26_000_000) throw new IOException("Invalid worker image");
        try (var stream = new ByteArrayInputStream(Base64.getDecoder().decode(encoded))) {
            var image = ImageIO.read(stream);
            if (image == null || (long) image.getWidth() * image.getHeight() > 6_000_000) {
                throw new IOException("Invalid worker image");
            }
            return image;
        } catch (IllegalArgumentException error) {
            throw new IOException("Invalid worker image", error);
        }
    }

    private static RasterPair maskedPair(BufferedImage suspect, BufferedImage mask, BufferedImage reference) {
        int width = suspect.getWidth(), height = suspect.getHeight();
        var a = new BufferedImage(width, height, BufferedImage.TYPE_INT_ARGB);
        var b = new BufferedImage(width, height, BufferedImage.TYPE_INT_ARGB);
        boolean binaryMask = !mask.getColorModel().hasAlpha();
        for (int y = 0; y < height; y++) {
            for (int x = 0; x < width; x++) {
                int observed = suspect.getRGB(x, y);
                int support = mask.getRGB(x, y);
                boolean visible = binaryMask ? (support & 255) == 255 : support >>> 24 == 255;
                if (!visible || observed >>> 24 != 255) continue;
                a.setRGB(x, y, observed);
                b.setRGB(x, y, 0xff000000 | reference.getRGB(x, y));
            }
        }
        return new RasterPair(a, b);
    }

    private static boolean sameSize(BufferedImage a, BufferedImage b) {
        return a.getWidth() == b.getWidth() && a.getHeight() == b.getHeight();
    }

    private static void excludeOcclusions(RasterPair pair) {
        var suspect = BookPreviewSpreadSpectrum.Raster.observed(pair.suspect());
        var reference = BookPreviewSpreadSpectrum.Raster.observed(pair.reference());
        int width = suspect.width(), height = suspect.height();
        for (int top = 0; top < height; top += 16) {
            for (int left = 0; left < width; left += 16) {
                int bottom = Math.min(height, top + 16), right = Math.min(width, left + 16);
                double low = 255, high = 0;
                int visible = 0, white = 0, black = 0, disagreement = 0;
                for (int y = top; y < bottom; y++) {
                    for (int x = left; x < right; x++) {
                        int i = y * width + x;
                        if (suspect.pixels()[i] >>> 24 != 255) continue;
                        double observed = suspect.y()[i], expected = reference.y()[i];
                        low = Math.min(low, expected);
                        high = Math.max(high, expected);
                        if (observed >= 252) white++;
                        if (observed <= 3) black++;
                        if (Math.abs(observed - expected) > 35) disagreement++;
                        visible++;
                    }
                }
                if (visible >= 32 && high - low >= 45 && Math.max(white, black) >= visible * .95
                        && disagreement >= visible * .3) {
                    for (int y = top; y < bottom; y++) {
                        for (int x = left; x < right; x++) {
                            pair.suspect().setRGB(x, y, 0);
                            pair.reference().setRGB(x, y, 0);
                        }
                    }
                }
            }
        }
    }

    private record Group(UUID book, BookPreviewForensicsStore.Canonical canonical, String config) {}
    private record Filter(String id, double weight, int erosion) {}
    private record RasterPair(BufferedImage suspect, BufferedImage reference) {}
}
