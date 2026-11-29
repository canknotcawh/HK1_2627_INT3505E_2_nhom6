package com.soa.gr6.lms.service.imple;

import com.soa.gr6.lms.dto.PreviewTraceResponse;
import com.soa.gr6.lms.dto.PreviewTraceResponse.Candidate;
import com.soa.gr6.lms.dto.PreviewTraceResponse.PageMatch;
import com.soa.gr6.lms.dto.PreviewTraceResponse.Ranking;
import com.soa.gr6.lms.dto.PreviewTraceResponse.Status;
import com.soa.gr6.lms.dto.PreviewTraceResponse.Thresholds;
import com.soa.gr6.lms.dto.PreviewTraceResponse.Validation;
import com.soa.gr6.lms.dto.AnalysisJobResponse.PageOption;
import com.soa.gr6.lms.dto.AnalysisJobResponse.Selection;
import com.soa.gr6.lms.service.PageMatchingService;
import org.slf4j.LoggerFactory;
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
import java.time.Duration;
import java.util.ArrayList;
import java.util.Base64;
import java.util.Arrays;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.Semaphore;
import java.util.concurrent.TimeUnit;
import java.util.stream.Collectors;

@Service
public class SpreadSpectrumDecoder {
    private static final String METHOD = "DWT_SPREAD_SPECTRUM";
    private static final int CANDIDATE_LIMIT = 64;
    private static final String TEST_VERSION = "D8-1";
    private static final double MIN_Z = 6.0;
    private static final double MIN_Z_MARGIN = 3.0;
    private static final double MAX_ADJUSTED_P = 1e-6;
    private static final double MIN_INLIER_RATIO = .45;
    private static final List<Filter> FILTERS = List.of(
            new Filter("notch", .06, 3), new Filter("color", .08, 1), new Filter("gamma", .08, 1),
            new Filter("contrast", .08, 1), new Filter("wiener", .05, 12), new Filter("median", .04, 6),
            new Filter("deblock", .06, 2));

    private final PageMatchingService matching;
    private final PreviewQrDecoder qr;
    private final BookPreviewForensicsStore storage;
    private final BookPreviewServiceImpl previews;
    private final Thresholds thresholds;
    private final long timeoutNanos;
    private final Set<String> nullModelApprovals;
    private final Set<String> singleCandidateApprovals;
    private final Semaphore slots = new Semaphore(1);

    SpreadSpectrumDecoder(PageMatchingService matching, PreviewQrDecoder qr, BookPreviewForensicsStore storage,
            BookPreviewServiceImpl previews,
            @Value("${app.book-preview.trace.null-samples:1000}") int nullSamples,
            @Value("${app.book-preview.trace.timeout-seconds:180}") int timeoutSeconds,
            @Value("${app.book-preview.trace.null-model-approvals:}") String nullModelApprovals,
            @Value("${app.book-preview.trace.single-candidate-approvals:}") String singleCandidateApprovals,
            @Value("${app.book-preview.trace.min-block-sites:48}") int minBlockSites,
            @Value("${app.book-preview.trace.min-blocks:4}") int minBlocks,
            @Value("${app.book-preview.trace.min-sites:512}") int minSites,
            @Value("${app.book-preview.trace.max-alignment-error:2.5}") double maxAlignmentError,
            @Value("${app.book-preview.trace.max-block-error:32}") double maxBlockError) {
        if (nullSamples < 2 || nullSamples > 100_000 || timeoutSeconds < 1
                || minBlockSites < 2 || minBlockSites > BookPreviewSpreadSpectrum.VECTOR_LENGTH
                || minBlocks < 1 || minSites < minBlockSites
                || !(maxAlignmentError > 0 && maxAlignmentError <= 10 && maxBlockError > 0 && maxBlockError <= 255)) {
            throw new IllegalArgumentException("Invalid V5 trace thresholds");
        }
        this.matching = matching;
        this.qr = qr;
        this.storage = storage;
        this.previews = previews;
        this.thresholds = new Thresholds(MIN_Z, MIN_Z_MARGIN, MAX_ADJUSTED_P, nullSamples, minBlocks, minSites,
                minBlockSites, maxAlignmentError, MIN_INLIER_RATIO, maxBlockError);
        this.timeoutNanos = TimeUnit.SECONDS.toNanos(timeoutSeconds);
        this.nullModelApprovals = approvalScopes(nullModelApprovals);
        this.singleCandidateApprovals = approvalScopes(singleCandidateApprovals);
    }

    public PreviewTraceResponse analyze(MediaType type, InputStream image) throws IOException {
        return analyze(type, image, null, UUID.randomUUID(), (stage, timings) -> {}, true);
    }

    public List<PageOption> analysisPages() {
        return storage.analysisPages(null);
    }

    public PreviewTraceResponse analyze(MediaType type, InputStream image, Selection selection,
                                        UUID analysisId, Progress progress) throws IOException {
        return analyze(type, image, selection, analysisId, progress, false);
    }

    private PreviewTraceResponse analyze(MediaType type, InputStream image, Selection selection,
                                         UUID analysisId, Progress progress, boolean legacy) throws IOException {
        if (!slots.tryAcquire()) throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "TRACE_BUSY");
        var run = new TraceRun(analysisId, timeoutNanos, progress, legacy);
        String outcome = "PROCESSING_ERROR";
        try {
            run.stage("IMAGE_DECODE");
            byte[] bytes = BookPreviewImages.readEvidence(image);
            var input = BookPreviewImages.readImage(bytes, MediaType.IMAGE_JPEG.includes(type));
            run.stage("QR");
            var qrResult = qr.decodeQr(input, () -> checkDeadline(run.deadline));
            checkDeadline(run.deadline);
            run.metric("qrMatched", qrResult.fingerprint() != null);
            if (qrResult.fingerprint() != null) {
                boolean conflict = selection != null && (!storage.qrMatchesSelection(qrResult.fingerprint(), selection)
                        || qrResult.regions().stream().noneMatch(region -> region.pageNumber() != null
                        && region.pageNumber() == selection.pageNumber()));
                outcome = "MATCHED";
                return new PreviewTraceResponse(Status.MATCHED, "QR", BookPreviewQrMarks.VERSION,
                        qrResult.fingerprint(), null, null, List.of(), qrResult.regions(),
                        conflict ? List.of("QR_SELECTION_CONFLICT") : List.of());
            }
            if (selection != null) {
                run.stage("VALIDATE_SELECTION");
                if (storage.analysisPages(selection).isEmpty()) {
                    throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_CONTENT, "INVALID_PAGE_SELECTION");
                }
            }
            var result = analyzeV5(type, bytes, selection, run);
            outcome = result.status().name();
            return result;
        } catch (ResponseStatusException error) {
            if (error.getStatusCode() == HttpStatus.GATEWAY_TIMEOUT) {
                outcome = "TIMEOUT";
                if (!(error instanceof PageMatchingService.WorkerTimeout)
                        && ("PAGE_MATCHING".equals(run.stage) || "PREPROCESSING".equals(run.stage))
                        && !Thread.currentThread().isInterrupted()) {
                    try {
                        matching.cancelAnalysis(analysisId);
                    } catch (ResponseStatusException cancellation) {
                        run.metric("workerCancellationAcknowledged", false);
                    }
                }
            }
            if (Thread.currentThread().isInterrupted()) outcome = "CANCELLED";
            throw error;
        } finally {
            try {
                run.finish(outcome);
            } finally {
                slots.release();
            }
        }
    }

    PreviewTraceResponse analyzeV5(MediaType type, byte[] bytes) throws IOException {
        return analyzeV5(type, bytes, null, new TraceRun(null, timeoutNanos, (stage, timings) -> {}, true));
    }

    private PreviewTraceResponse analyzeV5(MediaType type, byte[] bytes, Selection selection, TraceRun run)
            throws IOException {
        long deadline = run.deadline;
        run.stage("PAGE_MATCHING");
        var match = run.id == null ? matching.alignPreview(type, bytes, remaining(deadline))
                : matching.alignPreview(type, bytes, remaining(deadline), run.id,
                        selection == null ? null : selection.pdfVersion(), selection == null ? null : selection.pageNumber());
        checkDeadline(deadline);
        if ("invalid_selection".equals(match.status())) {
            throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_CONTENT, "INVALID_PAGE_SELECTION");
        }
        if (!"matched".equals(match.status())) {
            Status status = switch (match.status()) {
                case "ambiguous" -> Status.AMBIGUOUS_PAGE;
                case "alignment_failed" -> Status.ALIGNMENT_FAILED;
                default -> Status.PAGE_NOT_FOUND;
            };
            if (run.legacy) return insufficient(null, List.of(),
                    status == Status.AMBIGUOUS_PAGE ? "AMBIGUOUS_PAGE" : "NO_PAGE_MATCH");
            return rejected(status, null, status.name());
        }
        String pdf = match.documentId();
        int page = match.pageNumber();
        if (selection != null && (!selection.pdfVersion().equals(pdf) || selection.pageNumber() != page)) {
            throw new IOException("Worker returned a different manual page");
        }
        run.stage("ISSUANCE");
        var rows = selection == null ? storage.spreadIssuances(pdf, page, CANDIDATE_LIMIT + 1)
                : storage.spreadIssuances(pdf, page, selection.bookId(), CANDIDATE_LIMIT + 1);
        if (rows.size() > CANDIDATE_LIMIT) {
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "TRACE_CANDIDATE_LIMIT");
        }
        UUID book = rows.stream().map(BookPreviewForensicsStore.SpreadIssuance::book).distinct().count() == 1
                ? rows.getFirst().book() : null;
        var align = match.alignment();
        var pageMatch = new PageMatch(book, pdf, page, match.method(),
                align == null ? null : align.medianError(), align == null ? null : align.inlierRatio(),
                align == null ? null : align.validFraction());
        boolean hasRaster = align != null && align.alignedImagePng() != null && align.validMaskPng() != null;
        boolean alignmentPassed = hasRaster && align.medianError() != null && align.inlierRatio() != null
                && align.medianError() >= 0 && align.medianError() <= thresholds.maximumAlignmentError()
                && align.inlierRatio() <= 1 && align.inlierRatio() >= thresholds.minimumInlierRatio();
        if (!alignmentPassed && !run.legacy) return rejected(Status.ALIGNMENT_FAILED, pageMatch, "LOW_ALIGNMENT");
        if (rows.isEmpty()) return insufficient(pageMatch, List.of(), "NO_CANDIDATE");
        run.stage("VISIBILITY_MASK");
        var raw = hasRaster ? readPng(align.alignedImagePng()) : null;
        var mask = hasRaster ? readPng(align.validMaskPng()) : null;
        var groups = rows.stream().collect(Collectors.groupingBy(row -> new Group(row.book(), row.canonical(), row.config()),
                LinkedHashMap::new, Collectors.toList()));
        var rankings = new ArrayList<Ranking>();
        var byCanonical = groups.keySet().stream().collect(Collectors.groupingBy(group -> group.canonical().path(),
                LinkedHashMap::new, Collectors.toList()));
        for (var entry : byCanonical.entrySet()) {
            var scoringGroups = new ArrayList<ScoringGroup>();
            for (Group group : entry.getValue()) {
                var encoder = previews.spreadEncoder(group.config());
                if (encoder == null) {
                    throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "TRACE_KEY_UNAVAILABLE");
                }
                var contexts = groups.get(group).stream().map(row -> new BookPreviewSpreadSpectrum.Context(
                        row.book(), pdf, row.session(), page, row.canonical().id())).toList();
                scoringGroups.add(new ScoringGroup(group, encoder, contexts, new ArrayList<>()));
            }
            if (hasRaster) {
                var canonical = storage.image(entry.getValue().getFirst().canonical());
                if (!sameSize(raw, canonical) || !sameSize(raw, mask)) {
                    throw new IOException("Worker preview raster dimensions differ from the issued canonical");
                }
                var pair = maskedPair(raw, mask, BookPreviewSpreadSpectrum.reference(canonical));
                excludeOcclusions(pair);
                prepareBranches(pair, canonical, scoringGroups, run);
            }
            for (var group : scoringGroups) {
                var prepared = SpreadSpectrumCorrelation.prepare(group.branches());
                run.metric("validBlocks", prepared.blocks().size());
                run.metric("validCoefficients", prepared.coefficients());
                rankings.add(ranking(group.group(), group.encoder(), group.contexts(), prepared, rows.size(),
                        alignmentPassed, groups.size() == 1, run));
            }
        }
        checkDeadline(deadline);
        if (rankings.size() != 1) {
            return insufficient(pageMatch, rankings, rankings.stream()
                    .flatMap(ranking -> rejectionReasons(ranking).stream()).distinct().toArray(String[]::new));
        }
        Ranking ranking = rankings.getFirst();
        var reasons = rejectionReasons(ranking);
        if (reasons.isEmpty()) {
            return new PreviewTraceResponse(Status.MATCHED, METHOD, BookPreviewSpreadSpectrum.VERSION,
                    ranking.candidates().getFirst().sessionId(), pageMatch, thresholds, rankings, List.of(), List.of());
        }
        return insufficient(pageMatch, rankings, reasons.toArray(String[]::new));
    }

    static List<String> rejectionReasons(Ranking ranking) {
        var validation = ranking.validation();
        var reasons = new ArrayList<String>();
        if (!validation.comparableGroups()) reasons.add("INCOMPARABLE_CONFIGURATIONS");
        if (!validation.alignmentPassed()) reasons.add("LOW_ALIGNMENT");
        if (!validation.issuancePassed()) reasons.add("INVALID_ISSUANCE");
        if (!validation.evidencePassed()) reasons.add("INSUFFICIENT_COEFFICIENTS");
        if (!validation.nullStatisticsPassed()) reasons.add("INVALID_NULL_STATISTICS");
        if (ranking.candidates().stream().anyMatch(candidate -> candidate.score() == null
                || (validation.nullStatisticsPassed() && candidate.zScore() == null))) {
            reasons.add("MISSING_CANDIDATE_SCORE");
        }
        if (!validation.tieFree()) reasons.add("TIED_SCORE");
        if (ranking.top1ZScore() != null && !validation.thresholdPassed()) reasons.add("LOW_Z_SCORE");
        if (Boolean.FALSE.equals(validation.marginPassed())) reasons.add("LOW_Z_MARGIN");
        if (ranking.top1ZScore() != null && !validation.adjustedPValuePassed()) reasons.add("HIGH_ADJUSTED_P_VALUE");
        if (!validation.nullModelValidated()) reasons.add("NULL_MODEL_NOT_VALIDATED");
        if (ranking.candidates().size() == 1 && !validation.singleCandidateValidated()) {
            reasons.add("SINGLE_CANDIDATE_NOT_VALIDATED");
        }
        return reasons;
    }

    private void prepareBranches(RasterPair pair, BufferedImage canonical, List<ScoringGroup> groups,
            TraceRun run) throws IOException {
        var layouts = groups.stream().map(group -> group.encoder().layout(canonical, group.contexts().getFirst())).toList();
        run.stage("FINGERPRINT");
        addBranch(pair, groups, layouts, new Filter("raw", 1, 1));
        var suspect = BookPreviewImages.toPng(pair.suspect());
        var reference = BookPreviewImages.toPng(pair.reference());
        for (Filter filter : FILTERS) {
            run.stage("PREPROCESSING");
            var branch = run.id == null
                    ? matching.preprocessPreview(filter.id(), suspect, reference, remaining(run.deadline))
                    : matching.preprocessPreview(filter.id(), suspect, reference, remaining(run.deadline), run.id);
            if (!branch.usable()) continue;
            run.stage("FINGERPRINT");
            var a = readPng(branch.suspectPng());
            var b = readPng(branch.referencePng());
            if (!sameSize(a, pair.suspect()) || !sameSize(a, b)) throw new IOException("Invalid preprocessing dimensions");
            addBranch(maskedPair(a, pair.suspect(), b), groups, layouts, filter);
        }
    }

    private void addBranch(RasterPair pair, List<ScoringGroup> groups,
            List<List<BookPreviewSpreadSpectrum.Block>> layouts, Filter filter) {
        var branches = SpreadSpectrumCorrelation.extractLayouts(filter.id(), filter.weight(), pair.suspect(),
                pair.reference(), layouts, filter.erosion(), thresholds.minimumBlockCoefficients(),
                thresholds.maximumBlockError());
        for (int i = 0; i < groups.size(); i++) groups.get(i).branches().add(branches.get(i));
    }

    private Ranking ranking(Group group, BookPreviewSpreadSpectrum encoder,
            List<BookPreviewSpreadSpectrum.Context> contexts, SpreadSpectrumCorrelation.Prepared prepared,
            int hypotheses, boolean alignmentPassed, boolean comparableGroups, TraceRun run) {
        run.stage("D7");
        var scorer = prepared.scorer();
        var observed = new double[contexts.size()];
        for (int i = 0; i < contexts.size(); i++) {
            checkDeadline(run.deadline);
            var context = contexts.get(i);
            observed[i] = scorer.score((row, column, vector) ->
                    System.arraycopy(encoder.fingerprint(context, row, column), 0, vector, 0, vector.length),
                    context.session());
        }
        run.stage("D8");
        var generator = encoder.nullFingerprints(contexts.getFirst());
        var samples = new double[thresholds.nullSamples()];
        int completed = 0;
        try {
            while (completed < samples.length) {
                checkDeadline(run.deadline);
                int index = completed;
                samples[completed] = scorer.score(
                        (row, column, vector) -> generator.fill(index, row, column, vector), null);
                completed++;
            }
        } finally {
            run.metric("nullSamplesCompleted", completed);
        }
        var statistics = SpreadSpectrumStatistics.summarize(samples, hypotheses);
        var scores = new ArrayList<Candidate>();
        for (int i = 0; i < contexts.size(); i++) {
            checkDeadline(run.deadline);
            scores.add(SpreadSpectrumStatistics.candidate(contexts.get(i).session(), observed[i], samples, statistics));
        }
        scores.sort(Comparator.comparing(Candidate::zScore, Comparator.nullsLast(Comparator.reverseOrder()))
                .thenComparing(Candidate::score, Comparator.nullsLast(Comparator.reverseOrder()))
                .thenComparing(Candidate::sessionId));
        Candidate first = scores.getFirst();
        Candidate second = scores.size() > 1 ? scores.get(1) : null;
        Double top2 = second == null ? null : second.score();
        Double top2Z = second == null ? null : second.zScore();
        Double margin = first.score() == null || top2 == null ? null : first.score() - top2;
        Double zMargin = first.zScore() == null || top2Z == null ? null : first.zScore() - top2Z;
        String scope = validationScope(group.config());
        var validation = new Validation(first.zScore() != null && first.zScore() >= thresholds.minimumZScore(),
                zMargin == null ? null : zMargin >= thresholds.minimumZMargin(),
                prepared.blocks().size() >= thresholds.minimumBlocks()
                        && prepared.coefficients() >= thresholds.minimumCoefficients(),
                alignmentPassed, true,
                first.logAdjustedPValue() != null && first.logAdjustedPValue() <= Math.log(thresholds.maximumAdjustedPValue()),
                SpreadSpectrumStatistics.usable(statistics), nullModelApprovals.contains(scope),
                singleCandidateApprovals.contains(scope), (margin == null || margin != 0) && (zMargin == null || zMargin != 0),
                comparableGroups);
        return new Ranking(group.book(), group.config(), List.copyOf(scores), first.score(), top2, margin,
                prepared.blocks().size(), prepared.coefficients(), prepared.branchNames(), validation,
                first.zScore(), top2Z, zMargin, statistics, scope);
    }

    private String validationScope(String embeddingConfig) {
        return String.join("|", BookPreviewSpreadSpectrum.VERSION, embeddingConfig, TEST_VERSION,
                String.valueOf(thresholds.nullSamples()), String.valueOf(thresholds.minimumZScore()),
                String.valueOf(thresholds.minimumZMargin()), String.valueOf(thresholds.maximumAdjustedPValue()),
                String.valueOf(thresholds.minimumBlockCoefficients()), String.valueOf(thresholds.minimumBlocks()),
                String.valueOf(thresholds.minimumCoefficients()), String.valueOf(thresholds.maximumAlignmentError()),
                String.valueOf(thresholds.minimumInlierRatio()), String.valueOf(thresholds.maximumBlockError()),
                String.valueOf(CANDIDATE_LIMIT));
    }

    private static Set<String> approvalScopes(String approvals) {
        return Arrays.stream(approvals.split(",")).map(String::strip).filter(scope -> !scope.isEmpty())
                .collect(Collectors.toUnmodifiableSet());
    }

    private static void checkDeadline(long deadline) {
        if (Thread.currentThread().isInterrupted() || System.nanoTime() - deadline >= 0) {
            throw new ResponseStatusException(HttpStatus.GATEWAY_TIMEOUT, "TRACE_TIMEOUT");
        }
    }

    private static Duration remaining(long deadline) {
        checkDeadline(deadline);
        return Duration.ofNanos(Math.max(1_000_000, deadline - System.nanoTime()));
    }

    private PreviewTraceResponse insufficient(PageMatch page, List<Ranking> rankings, String... reasons) {
        return new PreviewTraceResponse(Status.INSUFFICIENT_EVIDENCE, METHOD, BookPreviewSpreadSpectrum.VERSION,
                null, page, thresholds, List.copyOf(rankings), List.of(), List.of(reasons));
    }

    private PreviewTraceResponse rejected(Status status, PageMatch page, String reason) {
        return new PreviewTraceResponse(status, METHOD, BookPreviewSpreadSpectrum.VERSION,
                null, page, thresholds, List.of(), List.of(), List.of(reason));
    }

    @FunctionalInterface
    public interface Progress {
        void changed(String stage, Map<String, Long> timingsMs);
    }

    private static final class TraceRun {
        private final UUID id;
        private final long started = System.nanoTime();
        private final long deadline;
        private final Progress progress;
        private final boolean legacy;
        private final Map<String, Long> timings = new LinkedHashMap<>();
        private String stage;
        private long stageStart;

        private TraceRun(UUID id, long budget, Progress progress, boolean legacy) {
            this.id = id;
            this.deadline = started + budget;
            this.progress = progress;
            this.legacy = legacy;
        }

        private void stage(String next) {
            checkDeadline(deadline);
            if (next.equals(stage)) return;
            closeStage();
            stage = next;
            stageStart = System.nanoTime();
            progress.changed(stage, Map.copyOf(timings));
        }

        private void metric(String key, Object value) {
            if (id != null) LoggerFactory.getLogger(SpreadSpectrumDecoder.class).atInfo()
                    .addKeyValue("analysisId", id).addKeyValue("stage", stage).addKeyValue(key, value)
                    .log("Analysis metric");
        }

        private void closeStage() {
            if (stage == null) return;
            long duration = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - stageStart);
            timings.merge(stage, duration, Long::sum);
            metric("durationMs", duration);
        }

        private void finish(String outcome) {
            closeStage();
            timings.put("TOTAL", TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - started));
            progress.changed(stage, Map.copyOf(timings));
            metric("outcome", outcome);
        }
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
    private record ScoringGroup(Group group, BookPreviewSpreadSpectrum encoder,
                                List<BookPreviewSpreadSpectrum.Context> contexts,
                                List<SpreadSpectrumCorrelation.Branch> branches) {}
    private record Filter(String id, double weight, int erosion) {}
    private record RasterPair(BufferedImage suspect, BufferedImage reference) {}
}
