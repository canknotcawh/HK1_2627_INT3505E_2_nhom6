package com.soa.gr6.lms.service.imple;

import com.soa.gr6.lms.controller.admin.AdminPageMatchingController;
import com.soa.gr6.lms.dto.PreviewTraceResponse;
import com.soa.gr6.lms.repository.BookPreviewSessionRepository;
import com.soa.gr6.lms.repository.BookRepository;
import com.soa.gr6.lms.repository.UserRepository;
import com.soa.gr6.lms.service.PageMatchingService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.web.server.ResponseStatusException;
import tools.jackson.databind.json.JsonMapper;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Properties;
import java.util.TreeMap;
import java.util.UUID;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.mockito.Mockito.mock;

@EnabledIfEnvironmentVariable(named = "V5_BENCHMARK_CORPUS", matches = ".+")
class V5CaptureBenchmarkTest {
    private static final UUID BOOK = UUID.fromString("58869ca5-a37f-44f3-8938-678730ccd876");
    private static final String MASTER = "1994ccc2db9d189572017f494d5cb2d48dc438ea84d26758ef81bb5215bcc514";
    private static final String SESSION = "a9c9aaa1c717";
    private static final JsonMapper JSON = JsonMapper.builder().build();

    @Test
    void benchmarksSuppliedCapturesAgainstIssuedSessions() throws Exception {
        Path corpus = Path.of(required("V5_BENCHMARK_CORPUS")).toRealPath();
        Path manifest = Path.of(required("V5_BENCHMARK_MANIFEST"));
        Path output = Path.of(env("V5_BENCHMARK_OUTPUT", "target/v5-capture-benchmark")).toAbsolutePath();
        String kind = env("V5_BENCHMARK_KIND", "all");
        List<Capture> cases = readManifest(corpus, manifest).stream()
                .filter(item -> kind.equals("all") || item.kind().equals(kind)).toList();
        assertFalse(cases.isEmpty(), "No cases for the selected capture type");
        var datasource = new DriverManagerDataSource(required("V5_BENCHMARK_JDBC"),
                env("V5_BENCHMARK_DB_USER", "lms"), env("V5_BENCHMARK_DB_PASSWORD", "lms"));
        var connectionOptions = new Properties();
        connectionOptions.setProperty("options", "-c default_transaction_read_only=on");
        datasource.setConnectionProperties(connectionOptions);
        var jdbc = new JdbcTemplate(datasource);
        assertEquals("on", jdbc.queryForObject("SHOW transaction_read_only", String.class));
        var storage = new BookPreviewForensicsStore(jdbc,
                env("APP_BOOK_PREVIEW_STORAGE_DIRECTORY", "private/preview-forensics"));
        var previews = new BookPreviewServiceImpl(mock(BookRepository.class), mock(BookPreviewSessionRepository.class),
                mock(UserRepository.class), storage, "", "QR_ONLY", env("APP_BOOK_PREVIEW_SPREAD_SPECTRUM_SECRET", ""),
                env("APP_BOOK_PREVIEW_SPREAD_SPECTRUM_KEY_ID", "v5-1"),
                env("APP_BOOK_PREVIEW_SPREAD_SPECTRUM_RETAINED_KEYS", ""));
        var issued = new TreeMap<Integer, List<BookPreviewForensicsStore.SpreadIssuance>>();
        for (int page = 1; page <= 22; page++) {
            var all = storage.spreadIssuances(MASTER, page, 65);
            var expected = all.stream().filter(row -> row.book().equals(BOOK) && row.session().equals(SESSION))
                    .findFirst().orElseThrow(() -> new IllegalStateException("Missing V5 issuance for a corpus page"));
            if (all.size() > 64 || previews.spreadEncoder(expected.config()) == null) {
                throw new IllegalStateException("Candidate limit exceeded or V5 key unavailable");
            }
            assertFalse(all.stream().anyMatch(row -> previews.spreadEncoder(row.config()) == null),
                    "A competing issuance has no V5 key");
            storage.png(expected.canonical());
            issued.put(page, all);
        }
        var matching = new PageMatchingService(env("APP_PAGE_MATCHING_URL", "http://127.0.0.1:8092"),
                required("PAGE_MATCHING_TOKEN"));
        matching.page(MASTER, 1);
        var qr = new PreviewQrDecoder(jdbc);
        var decoder = new SpreadSpectrumDecoder(matching, qr, storage, previews,
                decimal("DETECTION_THRESHOLD", .70), decimal("MINIMUM_MARGIN", .30),
                integer("MIN_BLOCK_SITES", 48), integer("MIN_BLOCKS", 4), integer("MIN_SITES", 512),
                decimal("MAX_ALIGNMENT_ERROR", 2.5), decimal("MAX_BLOCK_ERROR", 32));
        var controller = new AdminPageMatchingController(matching, qr, decoder);
        Path responses = Files.createDirectories(output.resolve("responses"));
        var rows = new ArrayList<Row>();
        try (var csv = Files.newBufferedWriter(output.resolve("details.csv"))) {
            csv.write("file,kind,expected_session,expected_pdf_pages,mode,method,verdict,matched_session,reported_pages,"
                    + "page_outcome,matching_method,median_error,visible_fraction,issued_candidates,ranked_candidates,"
                    + "ranking_groups,top1_session,top1_score,top2_score,margin,valid_blocks,valid_coefficients,reasons,elapsed_ms\n");
            for (Capture capture : cases) {
                byte[] bytes = Files.readAllBytes(capture.file());
                for (Mode mode : Mode.values()) {
                    Row result = measure(capture, mode, bytes, controller, decoder, issued, responses);
                    rows.add(result);
                    csv.write(result.csv() + "\n");
                    csv.flush();
                    System.out.printf("%-15s %-42s %-16s session=%s top1=%s reasons=%s %dms%n",
                            mode, capture.file().getFileName(), result.verdict(), result.matched(), result.top1(),
                            result.reasons(), result.millis());
                }
            }
        }
        boolean changed = issued.entrySet().stream().anyMatch(entry ->
                !entry.getValue().equals(storage.spreadIssuances(MASTER, entry.getKey(), 65)));
        Files.writeString(output.resolve("summary.md"), summary(rows, issued, changed));
        System.out.println("V5 benchmark reports: " + output);
        assertFalse(changed, "Issuance set changed during the benchmark");
        assertEquals(0, count(rows, "ERROR") + count(rows, "WRONG_SESSION") + count(rows, "UNEXPECTED_MATCH"),
                "Read details.csv and summary.md for failed benchmark cases");
    }

    private static Row measure(Capture capture, Mode mode, byte[] bytes, AdminPageMatchingController controller,
                               SpreadSpectrumDecoder decoder,
                               Map<Integer, List<BookPreviewForensicsStore.SpreadIssuance>> issued, Path responses) {
        long start = System.nanoTime();
        try {
            if (mode == Mode.QR_ONLY) {
                var qr = Objects.requireNonNull(controller.decodeQr(new ByteArrayInputStream(bytes)).getBody());
                var pages = qr.regions().stream().map(region -> region.pageNumber()).distinct().sorted().toList();
                return new Row(capture, mode, "QR", verdict(capture, qr.fingerprint()), qr.fingerprint(), pages,
                        null, null, null, candidateCount(issued, pages), null, 0,
                        null, null, null, null, null, null,
                        qr.fingerprint() == null ? "QR_NOT_CONFIRMED" : "", elapsed(start));
            }
            PreviewTraceResponse trace = mode == Mode.V5_ONLY
                    ? decoder.analyzeV5(capture.type(), bytes)
                    : Objects.requireNonNull(controller.analyze(capture.type(), new ByteArrayInputStream(bytes)).getBody());
            long millis = elapsed(start);
            Files.writeString(responses.resolve(mode + "-" + capture.file().getFileName() + ".json"),
                    JSON.writeValueAsString(trace));
            var page = trace.pageMatch();
            var pages = page != null ? List.of(page.pageNumber())
                    : trace.qrEvidence().stream().map(region -> region.pageNumber()).distinct().sorted().toList();
            var ranking = trace.rankings().stream().filter(group -> BOOK.equals(group.bookId())).findFirst().orElse(null);
            var top = ranking == null || ranking.candidates().isEmpty() ? null : ranking.candidates().getFirst().sessionId();
            return new Row(capture, mode, trace.method(), verdict(capture, trace.matchedSessionId()), trace.matchedSessionId(),
                    pages, page == null ? null : page.matchingMethod(), page == null ? null : page.medianError(),
                    page == null ? null : page.visibleFraction(),
                    page != null && !MASTER.equals(page.pdfVersion()) ? null : candidateCount(issued, pages),
                    ranking == null ? null : ranking.candidates().size(), trace.rankings().size(),
                    top, ranking == null ? null : ranking.top1Score(), ranking == null ? null : ranking.top2Score(),
                    ranking == null ? null : ranking.margin(), ranking == null ? null : ranking.validBlocks(),
                    ranking == null ? null : ranking.validCoefficients(), String.join("|", trace.reasonCodes()), millis);
        } catch (Exception | LinkageError error) {
            String reason = error instanceof ResponseStatusException status
                    ? status.getStatusCode() + " " + status.getReason() : error.getClass().getSimpleName() + ": " + error.getMessage();
            return new Row(capture, mode, "", "ERROR", null, List.of(), null, null, null, null, null, 0,
                    null, null, null, null, null, null, reason, elapsed(start));
        }
    }

    private static List<Capture> readManifest(Path corpus, Path manifest) throws IOException {
        var rows = Files.readAllLines(manifest);
        assertEquals("file,kind,expected_session,pdf_pages", rows.getFirst());
        var cases = new ArrayList<Capture>();
        for (String line : rows.subList(1, rows.size())) {
            String[] fields = line.split(",", -1);
            var file = corpus.resolve(fields[0]).toRealPath();
            if (fields.length != 4 || !file.getParent().equals(corpus) || !Files.isRegularFile(file)) {
                throw new IllegalArgumentException("Invalid benchmark manifest entry: " + line);
            }
            var pages = fields[3].isBlank() ? List.<Integer>of()
                    : Arrays.stream(fields[3].split("\\|")).map(Integer::valueOf).toList();
            var type = fields[0].endsWith(".png") ? MediaType.IMAGE_PNG : MediaType.IMAGE_JPEG;
            cases.add(new Capture(file, fields[1], fields[2].isBlank() ? null : fields[2], pages, type));
        }
        assertEquals(18, cases.stream().map(Capture::file).distinct().count());
        assertEquals(9, cases.stream().filter(item -> "screenshot".equals(item.kind()) && SESSION.equals(item.session())).count());
        assertEquals(8, cases.stream().filter(item -> "phone".equals(item.kind()) && SESSION.equals(item.session())).count());
        assertEquals(1, cases.stream().filter(item -> "low_evidence".equals(item.kind()) && item.session() == null).count());
        return List.copyOf(cases);
    }

    private static Integer candidateCount(Map<Integer, List<BookPreviewForensicsStore.SpreadIssuance>> issued, List<Integer> pages) {
        return pages.size() == 1 && issued.containsKey(pages.getFirst()) ? issued.get(pages.getFirst()).size() : null;
    }

    private static String verdict(Capture capture, String matched) {
        if (matched == null) return capture.session() == null ? "EXPECTED_ABSTENTION" : "INSUFFICIENT";
        if (capture.session() == null) return "UNEXPECTED_MATCH";
        return matched.equals(capture.session()) ? "CORRECT" : "WRONG_SESSION";
    }

    private static String summary(List<Row> rows, Map<Integer, List<BookPreviewForensicsStore.SpreadIssuance>> issued, boolean changed) {
        var out = new StringBuilder("# Benchmark ảnh chụp V5\n\n");
        out.append("Lượt chạy: ").append(java.time.Instant.now()).append(" UTC. Mã đối chứng: ").append(SESSION).append(".\n\n");
        var counts = issued.entrySet().stream().collect(Collectors.groupingBy(entry -> entry.getValue().size(),
                TreeMap::new, Collectors.mapping(Map.Entry::getKey, Collectors.toList())));
        counts.forEach((n, pages) -> out.append("- ").append(n).append(" ứng viên: trang ").append(pages).append(".\n"));
        if (changed) out.append("\nTập ứng viên thay đổi trong lúc chạy. Cần chạy lại.\n");
        out.append("\n| Nhóm | Chế độ | Xác nhận đúng / ảnh | Top 1 đúng / có điểm | Trang đúng / có nhãn và kết quả | Nhầm phiên | Chưa đủ căn cứ | Lỗi | p50 / p95 (ms) |\n");
        out.append("| --- | --- | ---: | ---: | ---: | ---: | ---: | ---: | ---: |\n");
        for (String kind : List.of("screenshot", "phone")) {
            for (Mode mode : Mode.values()) {
                var group = rows.stream().filter(row -> row.mode() == mode && kind.equals(row.capture().kind())).toList();
                if (group.isEmpty()) continue;
                var scored = group.stream().filter(row -> row.top1() != null).toList();
                var times = group.stream().map(Row::millis).sorted().toList();
                long correctTop = scored.stream().filter(row -> row.top1().equals(row.capture().session())).count();
                out.append("| %s | %s | %d / %d | %s | %s | %d | %d | %d | %d / %d |%n".formatted(
                        kind, mode, count(group, "CORRECT"), group.size(),
                        ratio(correctTop, scored.size()), ratio(group.stream().filter(row -> row.pageOutcome().equals("CORRECT")).count(),
                                group.stream().filter(row -> !row.pageOutcome().isEmpty()).count()),
                        count(group, "WRONG_SESSION"), count(group, "INSUFFICIENT"), count(group, "ERROR"),
                        percentile(times, .5), percentile(times, .95)));
            }
        }
        var eligible = rows.stream().filter(row -> row.mode() == Mode.V5_ONLY && row.capture().session() != null
                && row.issued() != null && row.issued() >= 2 && row.rankGroups() <= 1).toList();
        out.append("\nV5-only có ít nhất hai ứng viên theo trang mà worker trả về: **")
                .append(ratio(count(eligible, "CORRECT"), eligible.size())).append("** xác nhận đúng.\n");
        String lowEvidence = rows.stream().filter(row -> row.capture().session() == null)
                .map(row -> row.mode() + " " + row.verdict() + " (" + row.reasons() + ")").collect(Collectors.joining(", "));
        if (!lowEvidence.isEmpty()) out.append("\nẢnh ít bằng chứng: ").append(lowEvidence).append(".\n");
        out.append("\nBộ ảnh chưa có đối chứng âm tính thật để tính false-positive rate.\n");
        return out.toString();
    }

    private static long count(List<Row> rows, String verdict) {
        return rows.stream().filter(row -> verdict.equals(row.verdict())).count();
    }

    private static String ratio(long numerator, long denominator) {
        return denominator == 0 ? "N/A" : numerator + " / " + denominator;
    }

    private static long percentile(List<Long> sorted, double fraction) {
        return sorted.get((int) Math.ceil(sorted.size() * fraction) - 1);
    }

    private static long elapsed(long nanos) {
        return (System.nanoTime() - nanos) / 1_000_000;
    }

    private static String required(String name) {
        String value = env(name, "");
        if (value.isBlank()) throw new IllegalStateException("Missing environment variable " + name);
        return value;
    }

    private static String env(String name, String fallback) {
        return System.getenv().getOrDefault(name, fallback);
    }

    private static double decimal(String key, double fallback) {
        return Double.parseDouble(env("APP_BOOK_PREVIEW_TRACE_" + key, Double.toString(fallback)));
    }

    private static int integer(String key, int fallback) {
        return Integer.parseInt(env("APP_BOOK_PREVIEW_TRACE_" + key, Integer.toString(fallback)));
    }

    private enum Mode { QR_ONLY, V5_ONLY, END_TO_END }

    private record Capture(Path file, String kind, String session, List<Integer> pages, MediaType type) {}

    private record Row(Capture capture, Mode mode, String method, String verdict, String matched, List<Integer> pages,
                       String matchingMethod, Double medianError, Double visibleFraction, Integer issued,
                       Integer ranked, int rankGroups, String top1, Double top1Score, Double top2Score, Double margin,
                       Integer blocks, Integer coefficients, String reasons, long millis) {
        String pageOutcome() {
            if (capture.pages().isEmpty() || pages.isEmpty()) return "";
            return capture.pages().containsAll(pages) ? "CORRECT" : "WRONG_PAGE";
        }

        String csv() {
            return Stream.of(capture.file().getFileName(), capture.kind(), capture.session(), pageText(capture.pages()),
                    mode, method, verdict, matched, pageText(pages), pageOutcome(), matchingMethod, medianError,
                    visibleFraction, issued, ranked, rankGroups, top1, top1Score, top2Score, margin, blocks, coefficients,
                    reasons, millis).map(value -> {
                        String text = value instanceof Double number ? String.format(Locale.ROOT, "%.8f", number)
                                : Objects.toString(value, "");
                        return "\"" + text.replace("\"", "\"\"") + "\"";
                    }).collect(Collectors.joining(","));
        }

        private static String pageText(List<Integer> pages) {
            return pages.stream().map(Object::toString).collect(Collectors.joining("|"));
        }
    }
}
