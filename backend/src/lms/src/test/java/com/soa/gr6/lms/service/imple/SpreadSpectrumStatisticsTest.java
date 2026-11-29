package com.soa.gr6.lms.service.imple;

import com.soa.gr6.lms.dto.PreviewTraceResponse.Status;
import com.soa.gr6.lms.service.PageMatchingService;
import com.soa.gr6.lms.service.imple.BookPreviewForensicsStore.Canonical;
import com.soa.gr6.lms.service.imple.BookPreviewForensicsStore.SpreadIssuance;
import com.soa.gr6.lms.service.imple.BookPreviewSpreadSpectrum.Context;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.web.server.ResponseStatusException;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.awt.image.BufferedImage;
import java.nio.ByteBuffer;
import java.util.Base64;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.data.Offset.offset;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class SpreadSpectrumStatisticsTest {
    private static final String KEY = "v5-statistics-test-key-0123456789";
    private static final UUID BOOK = new UUID(1, 2);
    private static final String MASTER = "a".repeat(64);
    private static final String SESSION = "a".repeat(12);
    private static final String OTHER = "b".repeat(12);
    private static final Canonical CANONICAL = new Canonical(new UUID(3, 4), "canonical.png");
    private static final Context SOURCE = new Context(BOOK, MASTER, SESSION, 1, CANONICAL.id());
    private static final byte[] INPUT = {1};

    @Test
    void reproducesNullVectorsWithSeparateDomainAndNoSessionDependency() {
        var encoder = new BookPreviewSpreadSpectrum(KEY, "test");
        var first = new double[BookPreviewSpreadSpectrum.VECTOR_LENGTH];
        var next = first.clone();
        var generator = encoder.nullFingerprints(SOURCE);
        generator.fill(7, 2, 5, first);
        var differentSession = new Context(BOOK, MASTER, OTHER, 1, CANONICAL.id());
        new BookPreviewSpreadSpectrum(KEY, "test").nullFingerprints(differentSession).fill(7, 2, 5, next);
        assertThat(next).isEqualTo(first).isNotEqualTo(encoder.fingerprint(SOURCE, 2, 5));
        generator.fill(8, 2, 5, next);
        assertThat(next).isNotEqualTo(first);
        generator.fill(7, 2, 6, next);
        assertThat(next).isNotEqualTo(first);
        generator.fill(7, 2, 5, next);
        assertThat(next).isEqualTo(first);
    }

    @Test
    void bufferedCounterStreamMatchesTheJcaHmacProvider() throws Exception {
        var stream = new SpreadSpectrumSequence.Stream(new byte[32]);
        for (int length : new int[]{32, 65, 32}) {
            byte[] seed = new byte[length];
            for (int i = 0; i < length; i++) seed[i] = (byte) (i * 101);
            stream.reset(seed);
            var mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(seed, "HmacSHA256"));
            for (int counter = 0; counter < 256; counter++) {
                var expected = ByteBuffer.wrap(mac.doFinal(ByteBuffer.allocate(8).putLong(counter).array()));
                while (expected.hasRemaining()) assertThat(stream.next()).isEqualTo(expected.getLong());
            }
        }
    }

    @Test
    void usesSampleDeviationEmpiricalTiesAndRequestWideBonferroni() {
        double[] samples = {1, 2, 3, 4, 5};
        var stats = SpreadSpectrumStatistics.summarize(samples, 7);
        assertThat(stats.mean()).isEqualTo(3);
        assertThat(stats.standardDeviation()).isCloseTo(Math.sqrt(2.5), offset(1e-15));
        var candidate = SpreadSpectrumStatistics.candidate(SESSION, 5, samples, stats);
        assertThat(candidate.zScore()).isCloseTo(2 / Math.sqrt(2.5), offset(1e-15));
        assertThat(candidate.empiricalPValue()).isEqualTo(2.0 / 6);
        assertThat(candidate.adjustedPValue()).isCloseTo(7 * candidate.normalPValue(), offset(1e-15));
        assertThat(SpreadSpectrumStatistics.candidate(SESSION, 1, samples, stats).adjustedPValue()).isEqualTo(1);
        assertThat(SpreadSpectrumStatistics.candidate(SESSION, Double.NaN, samples, stats).score()).isNull();
        for (double[] invalid : new double[][]{{0, Double.NaN}, {0, Double.POSITIVE_INFINITY}, {0, 1e-13}, {0}}) {
            var unusable = SpreadSpectrumStatistics.summarize(invalid, 1);
            assertThat(SpreadSpectrumStatistics.usable(unusable)).isFalse();
            assertThat(SpreadSpectrumStatistics.candidate(SESSION, 1, invalid, unusable).zScore()).isNull();
        }
    }

    @Test
    void keepsTheOneSidedTailInLogSpace() {
        assertThat(SpreadSpectrumStatistics.logSurvival(0)).isCloseTo(Math.log(.5), offset(1e-15));
        assertThat(SpreadSpectrumStatistics.logSurvival(2)).isCloseTo(-3.783184333682032, offset(1e-12));
        assertThat(SpreadSpectrumStatistics.logSurvival(2.001)).isCloseTo(-3.7855579920851956, offset(1e-9));
        assertThat(SpreadSpectrumStatistics.logSurvival(6)).isCloseTo(-20.73676894997471, offset(1e-12));
        assertThat(SpreadSpectrumStatistics.logSurvival(40)).isCloseTo(-804.6084420137539, offset(1e-10));
        assertThat(Math.exp(SpreadSpectrumStatistics.logSurvival(-6))).isCloseTo(.9999999990134123, offset(1e-15));
    }

    @Test
    void sharesOneVectorAcrossBranchesAndKeepsD7AggregationOrder() {
        var first = new SpreadSpectrumCorrelation.Vector(0, 1, 2, new int[]{1, 5}, new double[]{2, -1},
                2, Math.sqrt(5), 1.3);
        var second = new SpreadSpectrumCorrelation.Vector(2, 2, 3, new int[]{3, 4}, new double[]{-3, 1},
                2, Math.sqrt(10), 1.7);
        var filtered = new SpreadSpectrumCorrelation.Vector(0, 1, 2, new int[]{1, 5}, new double[]{3, 7},
                2, Math.sqrt(58), 1.8);
        var prepared = SpreadSpectrumCorrelation.prepare(List.of(
                new SpreadSpectrumCorrelation.Branch("raw", 1, List.of(first, second)),
                new SpreadSpectrumCorrelation.Branch("color", .08, List.of(filtered))));
        double[] fingerprint = {3, 2, 1, .5, -1.3, 1.2};
        var fills = new java.util.concurrent.atomic.AtomicInteger();
        double actual = prepared.scorer().score((_, _, vector) -> {
            fills.incrementAndGet();
            System.arraycopy(fingerprint, 0, vector, 0, fingerprint.length);
        }, null);
        double expected = (first.cosine(fingerprint) * 1.3 + second.cosine(fingerprint) * 1.7
                + .08 * (filtered.cosine(fingerprint) * 1.8)) / (1.3 + 1.7 + .08 * 1.8);
        assertThat(actual).isEqualTo(expected);
        assertThat(fills.get()).isEqualTo(2);
        assertThat(prepared.coefficients()).isEqualTo(4);
    }

    @Test
    void requiresBothScopedApprovalsForOneCandidateAndOnlyNullApprovalForSeveral() throws Exception {
        var fixture = fixture();
        when(fixture.storage.spreadIssuances(MASTER, 1, 65)).thenReturn(List.of());
        assertThat(fixture.decoder(48, "", "").analyzeV5(MediaType.IMAGE_PNG, INPUT).reasonCodes())
                .containsExactly("NO_CANDIDATE");
        when(fixture.storage.spreadIssuances(MASTER, 1, 65)).thenReturn(List.of(fixture.issued(SESSION)));
        var single = fixture.decoder(48, "", "").analyzeV5(MediaType.IMAGE_PNG, INPUT);
        assertThat(single.matchedSessionId()).isNull();
        assertThat(single.reasonCodes()).containsExactly("NULL_MODEL_NOT_VALIDATED", "SINGLE_CANDIDATE_NOT_VALIDATED");
        var rank = single.rankings().getFirst();
        assertThat(rank.zMargin()).isNull();
        assertThat(rank.validation().marginPassed()).isNull();
        assertThat(rank.nullStatistics().validSamples()).isEqualTo(48);
        String scope = rank.validationScope();
        assertThat(fixture.decoder(48, scope, "").analyzeV5(MediaType.IMAGE_PNG, INPUT).reasonCodes())
                .containsExactly("SINGLE_CANDIDATE_NOT_VALIDATED");
        assertThat(fixture.decoder(49, scope, scope).analyzeV5(MediaType.IMAGE_PNG, INPUT).reasonCodes())
                .contains("NULL_MODEL_NOT_VALIDATED", "SINGLE_CANDIDATE_NOT_VALIDATED");
        assertThat(fixture.decoder(48, scope, scope.replace("D8-1", "D8-0"))
                .analyzeV5(MediaType.IMAGE_PNG, INPUT).reasonCodes()).containsExactly("SINGLE_CANDIDATE_NOT_VALIDATED");
        assertThat(fixture.decoder(48, scope, scope).analyzeV5(MediaType.IMAGE_PNG, INPUT).matchedSessionId())
                .isEqualTo(SESSION);
        when(fixture.storage.spreadIssuances(MASTER, 1, 65)).thenReturn(List.of(fixture.issued(OTHER), fixture.issued(SESSION)));
        var two = fixture.decoder(48, scope, "").analyzeV5(MediaType.IMAGE_PNG, INPUT);
        assertThat(two.status()).isEqualTo(Status.MATCHED);
        assertThat(two.matchedSessionId()).isEqualTo(SESSION);
        assertThat(two.rankings().getFirst().nullStatistics().hypotheses()).isEqualTo(2);
        assertThat(two.rankings().getFirst().nullStatistics().mean()).isEqualTo(rank.nullStatistics().mean());
        assertThat(two.rankings().getFirst().top1Score()).isEqualTo(rank.top1Score());
    }

    @Test
    void rejectsTiesAndIncomparableGroupsWithAllHypothesesCounted() throws Exception {
        var fixture = fixture();
        var tie = mock(BookPreviewSpreadSpectrum.class);
        when(tie.nullFingerprints(any())).thenReturn(fixture.encoder.nullFingerprints(SOURCE));
        when(tie.layout(any(BufferedImage.class), any())).thenAnswer(call ->
                fixture.encoder.layout(call.getArgument(0, BufferedImage.class), SOURCE));
        when(tie.fingerprint(any(), anyInt(), anyInt())).thenAnswer(call ->
                fixture.encoder.fingerprint(SOURCE, call.getArgument(1), call.getArgument(2)));
        when(fixture.previews.spreadEncoder(fixture.encoder.configVersion())).thenReturn(tie);
        when(fixture.storage.spreadIssuances(MASTER, 1, 65)).thenReturn(List.of(fixture.issued(SESSION), fixture.issued(OTHER)));
        assertThat(fixture.decoder(48, "", "").analyzeV5(MediaType.IMAGE_PNG, INPUT).reasonCodes())
                .contains("TIED_SCORE", "LOW_Z_MARGIN");
        when(tie.fingerprint(any(), anyInt(), anyInt())).thenAnswer(call ->
                OTHER.equals(call.getArgument(0, Context.class).session())
                        ? new double[BookPreviewSpreadSpectrum.VECTOR_LENGTH]
                        : fixture.encoder.fingerprint(SOURCE, call.getArgument(1), call.getArgument(2)));
        assertThat(fixture.decoder(48, "", "").analyzeV5(MediaType.IMAGE_PNG, INPUT).reasonCodes())
                .contains("MISSING_CANDIDATE_SCORE");

        var alternative = new BookPreviewSpreadSpectrum(KEY + "other", "other");
        when(fixture.previews.spreadEncoder(alternative.configVersion())).thenReturn(alternative);
        when(fixture.storage.spreadIssuances(MASTER, 1, 65)).thenReturn(List.of(fixture.issued(SESSION),
                new SpreadIssuance(OTHER, BOOK, CANONICAL, alternative.configVersion())));
        var response = fixture.decoder(48, "", "").analyzeV5(MediaType.IMAGE_PNG, INPUT);
        assertThat(response.reasonCodes()).contains("INCOMPARABLE_CONFIGURATIONS");
        assertThat(response.matchedSessionId()).isNull();
        assertThat(response.rankings()).hasSize(2).allSatisfy(group -> {
            assertThat(group.nullStatistics().hypotheses()).isEqualTo(2);
            assertThat(group.validation().comparableGroups()).isFalse();
        });
    }

    @Test
    void anInterruptedAnalysisSignalsATimeout() throws Exception {
        var fixture = fixture();
        var decoder = fixture.decoder(1000, "", "");
        Thread.currentThread().interrupt();
        try {
            assertThatThrownBy(() -> decoder.analyzeV5(MediaType.IMAGE_PNG, INPUT))
                    .isInstanceOfSatisfying(ResponseStatusException.class, error -> {
                        assertThat(error.getStatusCode().value()).isEqualTo(504);
                        assertThat(error.getReason()).isEqualTo("TRACE_TIMEOUT");
                    });
        } finally {
            Thread.interrupted();
        }
    }

    private static Fixture fixture() throws Exception {
        var matching = mock(PageMatchingService.class);
        var storage = mock(BookPreviewForensicsStore.class);
        var previews = mock(BookPreviewServiceImpl.class);
        var encoder = new BookPreviewSpreadSpectrum(KEY, "test");
        var canonical = new BufferedImage(384, 384, BufferedImage.TYPE_INT_RGB);
        var mask = new BufferedImage(384, 384, BufferedImage.TYPE_BYTE_GRAY);
        for (int y = 0; y < 384; y++) {
            for (int x = 0; x < 384; x++) {
                canonical.setRGB(x, y, (128 + (x + y) % 5) * 0x010101);
                mask.setRGB(x, y, 0xffffff);
            }
        }
        var image = encoder.embed(canonical, SOURCE).image();
        var alignment = new PageMatchingService.Alignment(png(image), png(mask), null, null, 1, null, 0, 1, 1, .1, .99);
        when(matching.alignPreview(eq(MediaType.IMAGE_PNG), eq(INPUT), any()))
                .thenReturn(new PageMatchingService.Result("matched", MASTER, "fixture", 1, "fixture", null, alignment));
        when(matching.preprocessPreview(any(), any(), any(), any())).thenReturn(new PageMatchingService.PreviewPair(false, null, null));
        when(storage.image(CANONICAL)).thenReturn(canonical);
        when(previews.spreadEncoder(encoder.configVersion())).thenReturn(encoder);
        return new Fixture(matching, storage, previews, encoder);
    }

    private static String png(BufferedImage image) throws Exception {
        return Base64.getEncoder().encodeToString(BookPreviewImages.toPng(image));
    }

    private record Fixture(PageMatchingService matching, BookPreviewForensicsStore storage, BookPreviewServiceImpl previews,
                           BookPreviewSpreadSpectrum encoder) {
        SpreadSpectrumDecoder decoder(int samples, String nullApproval, String singleApproval) {
            return new SpreadSpectrumDecoder(matching, null, storage, previews, samples, 30, nullApproval, singleApproval,
                    48, 4, 512, 2.5, 32);
        }

        SpreadIssuance issued(String session) {
            return new SpreadIssuance(session, BOOK, CANONICAL, encoder.configVersion());
        }
    }
}
