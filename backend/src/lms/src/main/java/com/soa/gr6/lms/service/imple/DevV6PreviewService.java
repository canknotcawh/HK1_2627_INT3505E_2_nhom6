package com.soa.gr6.lms.service.imple;

import com.soa.gr6.lms.dto.PreviewPageSelection.PageOption;
import com.soa.gr6.lms.dto.PreviewPageSelection.Selection;
import com.soa.gr6.lms.service.PageMatchingService;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import javax.imageio.ImageIO;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.time.Duration;
import java.util.Base64;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.security.SecureRandom;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.HexFormat;
import java.util.List;
import java.util.LinkedHashSet;
import java.util.LinkedHashMap;
import java.util.concurrent.Semaphore;
import java.util.concurrent.TimeUnit;

@Service
public class DevV6PreviewService {
    private static final JsonMapper JSON = JsonMapper.builder().build();
    private static final SecureRandom RANDOM = new SecureRandom();
    static final String CONFIG = "V6-DCT32-8AC-local-spatial-v1";
    private static final int MAX_PREVIEWS = 1100;
    private final Semaphore busy = new Semaphore(1);
    private final BookPreviewForensicsStore storage;
    private final PageMatchingService matching;
    private final Path root;
    private final Path script;
    private final String python;
    private final String workerUrl;
    private final String workerToken;

    public DevV6PreviewService(BookPreviewForensicsStore storage, PageMatchingService matching,
            @Value("${app.book-preview.storage-directory}") String directory,
            @Value("${APP_DEV_V6_PYTHON:python}") String python,
            @Value("${APP_DEV_V6_SCRIPT:page-matching/spread_v6_dev.py}") String script,
            @Value("${APP_PAGE_MATCHING_URL:http://127.0.0.1:8092}") String workerUrl,
            @Value("${PAGE_MATCHING_TOKEN:}") String workerToken) {
        this.storage = storage;
        this.matching = matching;
        this.root = Path.of(directory).toAbsolutePath().normalize().resolve("dev-v6");
        this.script = Path.of(script).toAbsolutePath().normalize();
        this.python = python;
        this.workerUrl = workerUrl;
        this.workerToken = workerToken;
    }

    public List<PageOption> pages() {
        return storage.analysisPages(null);
    }

    private List<PageOption> leakPages() throws IOException {
        var result = new LinkedHashSet<>(storage.v6Pages(CONFIG));
        for (var page : pages()) {
            var selection = new Selection(page.bookId(), page.pdfVersion(), page.pageNumber());
            if (!list(selection).isEmpty()) result.add(page);
        }
        return List.copyOf(result);
    }

    public JsonNode checkLeak(MediaType type, InputStream image) throws IOException {
        long start = System.nanoTime();
        byte[] bytes = BookPreviewImages.readEvidence(image);
        var suspect = BookPreviewImages.readImage(bytes, MediaType.IMAGE_JPEG.includes(type));
        var marks = BookPreviewQrMarks.read(suspect);
        var tokens = marks.stream().map(BookPreviewQrMarks.Mark::fingerprint).distinct().toList();
        if (tokens.size() > 1) return leakStatus("qr_conflict", start);
        var blindMatch = qrMatch(marks, start);
        if (blindMatch != null) return blindMatch;
        var match = matching.identify(type, bytes);
        if ("ambiguous".equals(match.status())) return leakStatus("ambiguous_page", start);
        var pages = leakPages();
        PageOption page;
        boolean workerFoundPage = "matched".equals(match.status()) && match.documentId() != null && match.pageNumber() != null;
        if (!workerFoundPage) {
            page = locateV6Page(pages, type, bytes);
            if (page == null) return leakStatus("page_not_found", start);
        } else {
            var candidates = pages.stream()
                    .filter(option -> match.documentId().equals(option.pdfVersion()) && match.pageNumber() == option.pageNumber())
                    .toList();
            if (candidates.size() > 1) return leakStatus("ambiguous_page", start);
            if (candidates.isEmpty()) {
                return leakStatus("no_candidates", start).put("pageNumber", match.pageNumber())
                        .put("bookTitle", match.documentName());
            }
            page = candidates.getFirst();
        }
        if (workerFoundPage) {
            var denseMatch = denseQrMatch(type, bytes, page, start);
            if (denseMatch != null) return denseMatch;
        }
        var selection = new Selection(page.bookId(), page.pdfVersion(), page.pageNumber());
        return ((tools.jackson.databind.node.ObjectNode) trace(selection, type, bytes, workerFoundPage ? workerUrl : ""))
                .put("pageNumber", page.pageNumber()).put("bookTitle", page.title())
                .put("bookId", page.bookId().toString()).put("pdfVersion", page.pdfVersion())
                .put("elapsedMs", (System.nanoTime() - start) / 1_000_000.0);
    }

    /** Tìm phiên preview đã phát hành khớp với các mã QR đọc được; null nếu không có phiên nào. */
    private tools.jackson.databind.node.ObjectNode qrMatch(List<BookPreviewQrMarks.Mark> marks, long start)
            throws IOException {
        if (marks.isEmpty() || !Files.isDirectory(root)) return null;
        var matches = new LinkedHashSet<Preview>();
        try (var folders = Files.list(root)) {
            for (var folder : folders.filter(Files::isDirectory).toList()) {
                for (var mark : marks) {
                    var metadata = folder.resolve(Long.toString(mark.pageNumber())).resolve(mark.fingerprint() + ".json");
                    if (Files.isRegularFile(metadata)) matches.add(JSON.readValue(metadata.toFile(), Preview.class));
                }
            }
        }
        if (matches.size() > 1) return leakStatus("qr_conflict", start);
        if (matches.isEmpty()) return null;
        var preview = matches.iterator().next();
        var selection = preview.selection();
        return leakStatus("qr_match", start).put("top1", preview.sessionId())
                .put("bookId", selection.bookId().toString()).put("pdfVersion", selection.pdfVersion())
                .put("pageNumber", selection.pageNumber());
    }

    /**
     * Ảnh cắt nhỏ thường không còn trọn QR theo bộ dò hình. Sau khi worker đã xác định trang, căn ảnh về khung
     * trang đã phân phối và đọc các ô QR lát dày theo lưới đã biết.
     */
    private tools.jackson.databind.node.ObjectNode denseQrMatch(MediaType type, byte[] bytes, PageOption page, long start) {
        try {
            var aligned = matching.alignPreview(type, bytes, Duration.ofSeconds(90));
            if (aligned == null || aligned.alignment() == null) return null;
            var alignment = aligned.alignment();
            var image = ImageIO.read(new ByteArrayInputStream(Base64.getDecoder().decode(alignment.alignedImagePng())));
            if (image == null) return null;
            var bounds = alignment.visibleBounds();
            var cells = BookPreviewQrMarks.readGrid(image, page.pageNumber(), BookPreviewQrMarks.DENSE_VERSION, box ->
                    box.x() >= bounds.x() && box.y() >= bounds.y()
                            && box.x() + box.width() <= bounds.x() + bounds.width()
                            && box.y() + box.height() <= bounds.y() + bounds.height()
                            && opaque(image, box.x(), box.y()) && opaque(image, box.x() + box.width() - 1, box.y())
                            && opaque(image, box.x(), box.y() + box.height() - 1)
                            && opaque(image, box.x() + box.width() - 1, box.y() + box.height() - 1));
            var marks = cells.stream().map(cell -> new BookPreviewQrMarks.Mark(cell.fingerprint(),
                    page.pageNumber(), null)).distinct().toList();
            var codes = marks.stream().map(BookPreviewQrMarks.Mark::fingerprint).distinct().toList();
            if (codes.size() > 1) return leakStatus("qr_conflict", start);
            return qrMatch(marks, start);
        } catch (IOException | RuntimeException error) {
            return null;
        }
    }

    private static boolean opaque(java.awt.image.BufferedImage image, int x, int y) {
        return (image.getRGB(x, y) >>> 24) == 255;
    }

    public byte[] leakReference(Selection selection) throws IOException {
        var reference = folder(selection, canonical(selection)).resolve("reference.png");
        if (!Files.isRegularFile(reference)) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "DEV_V6_REFERENCE_NOT_FOUND");
        }
        return Files.readAllBytes(reference);
    }

    private PageOption locateV6Page(List<PageOption> pages, MediaType type, byte[] bytes) throws IOException {
        var references = new LinkedHashMap<String, String>();
        var options = new LinkedHashMap<String, PageOption>();
        for (var page : pages) {
            var selection = new Selection(page.bookId(), page.pdfVersion(), page.pageNumber());
            var canonical = canonical(selection);
            var reference = folder(selection, canonical).resolve("reference.png");
            if (!Files.isRegularFile(reference)) continue;
            String id = canonical.id().toString();
            references.put(id, reference.toString());
            options.put(id, page);
        }
        if (references.isEmpty()) return null;
        acquire();
        try {
            var work = Files.createTempDirectory(root, "locate-");
            var source = work.resolve(MediaType.IMAGE_PNG.includes(type) ? "source.png" : "source.jpg");
            var catalog = work.resolve("catalog.json");
            var output = work.resolve("result.json");
            try {
                Files.write(source, bytes);
                Files.write(catalog, JSON.writeValueAsBytes(references));
                run("locate", catalog.toString(), source.toString(), output.toString());
                return options.get(JSON.readTree(output.toFile()).path("page").asText());
            } finally {
                Files.deleteIfExists(source);
                Files.deleteIfExists(catalog);
                Files.deleteIfExists(output);
                Files.deleteIfExists(work);
            }
        } finally {
            busy.release();
        }
    }

    private static tools.jackson.databind.node.ObjectNode leakStatus(String status, long start) {
        return JSON.createObjectNode().put("status", status)
                .put("elapsedMs", (System.nanoTime() - start) / 1_000_000.0);
    }

    public List<Preview> list(Selection selection) throws IOException {
        return list(folder(selection, canonical(selection)));
    }

    public Preview issue(Selection selection) throws IOException {
        synchronized (this) {
            var canonical = canonical(selection);
            var folder = Files.createDirectories(folder(selection, canonical));
            var existing = list(folder);
            if (existing.size() >= MAX_PREVIEWS) {
                throw new ResponseStatusException(HttpStatus.CONFLICT, "DEV_V6_PREVIEW_LIMIT");
            }
            String session;
            do {
                session = randomHex(6);
            } while (Files.exists(folder.resolve(session + ".png")) || Files.exists(folder.resolve(session + ".json")));
            issuePage(selection, canonical, session);
            return JSON.readValue(folder.resolve(session + ".json").toFile(), Preview.class);
        }
    }

    synchronized byte[] issuePage(Selection selection, BookPreviewForensicsStore.Canonical canonical, String session)
            throws IOException {
        var folder = Files.createDirectories(folder(selection, canonical));
        var png = folder.resolve(session + ".png");
        var metadata = folder.resolve(session + ".json");
        if (Files.isRegularFile(png) && Files.isRegularFile(metadata)) return Files.readAllBytes(png);
        if (!Files.isRegularFile(folder.resolve("reference.png"))) {
            atomicWrite(folder, "reference.png",
                    BookPreviewImages.toPng(BookPreviewImages.v6Reference(storage.image(canonical))));
        }
        Path body = Files.createTempFile(folder, "body-", ".png");
        try {
            run("issue", folder.toString(), Integer.toString(selection.pageNumber()), session, body.toString());
            var image = ImageIO.read(body.toFile());
            if (image == null) throw new IOException("Missing V6 image");
            byte[] bytes = BookPreviewImages.distribute(image, session, selection.pageNumber(),
                    BookPreviewQrMarks.Density.DENSE);
            atomicWrite(folder, session + ".png", bytes);
            if (!Files.isRegularFile(metadata)) {
                JsonNode config = JSON.readTree(folder.resolve("config.json").toFile());
                var preview = new Preview(session, selection, CONFIG, config.path("amplitude").asDouble(), Instant.now().toString());
                atomicWrite(folder, session + ".json", JSON.writeValueAsBytes(preview));
            }
            return bytes;
        } finally {
            Files.deleteIfExists(body);
        }
    }

    public synchronized byte[] image(Selection selection, String session) throws IOException {
        var canonical = canonical(selection);
        var folder = folder(selection, canonical);
        if (!session.matches("[0-9a-f]{12}") || !Files.isRegularFile(folder.resolve(session + ".json"))) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "DEV_V6_PREVIEW_NOT_FOUND");
        }
        return issuePage(selection, canonical, session);
    }

    public JsonNode trace(Selection selection, MediaType type, InputStream image) throws IOException {
        byte[] bytes = BookPreviewImages.readEvidence(image);
        BookPreviewImages.readImage(bytes, MediaType.IMAGE_JPEG.includes(type));
        return trace(selection, type, bytes, workerUrl);
    }

    private JsonNode trace(Selection selection, MediaType type, byte[] bytes, String alignmentWorker) throws IOException {
        acquire();
        try {
            var folder = folder(selection, canonical(selection));
            var sessions = list(folder);
            if (sessions.isEmpty()) throw new ResponseStatusException(HttpStatus.CONFLICT, "DEV_V6_PREVIEW_REQUIRED");
            var source = Files.createTempFile(folder, "capture-", MediaType.IMAGE_PNG.includes(type) ? ".png" : ".jpg");
            var output = Files.createTempFile(folder, "trace-", ".tmp");
            var candidates = Files.createTempFile(folder, "sessions-", ".tmp");
            try {
                Files.write(source, bytes);
                Files.write(candidates, sessions.stream().map(Preview::sessionId).toList());
                run("trace", folder.getParent().toString(),
                        Integer.toString(selection.pageNumber()), selection.pdfVersion(),
                        source.toString(), output.toString(), alignmentWorker.isEmpty() ? "-" : alignmentWorker,
                        "--sessions-file", candidates.toString());
                return JSON.readTree(output.toFile());
            } finally {
                Files.deleteIfExists(source);
                Files.deleteIfExists(output);
                Files.deleteIfExists(candidates);
            }
        } finally {
            busy.release();
        }
    }

    private BookPreviewForensicsStore.Canonical canonical(Selection selection) {
        if (selection.bookId() == null || selection.pageNumber() < 1 || selection.pdfVersion() == null
                || !selection.pdfVersion().matches("[a-f0-9]{64}")) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "DEV_V6_INVALID_PAGE");
        }
        return storage.findCanonical(selection.bookId(), selection.pageNumber(),
                        BookPreviewForensicsStore.RENDER_VERSION + ":" + selection.pdfVersion())
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "DEV_V6_CANONICAL_NOT_FOUND"));
    }

    private Path folder(Selection selection, BookPreviewForensicsStore.Canonical canonical) {
        return root.resolve(canonical.id().toString()).resolve(Integer.toString(selection.pageNumber()));
    }

    private List<Preview> list(Path folder) throws IOException {
        if (!Files.isDirectory(folder)) return List.of();
        try (var entries = Files.list(folder)) {
            var results = new ArrayList<Preview>();
            for (Path entry : entries.filter(path -> path.getFileName().toString().matches("[0-9a-f]{12}\\.json")).toList()) {
                results.add(JSON.readValue(entry.toFile(), Preview.class));
            }
            results.sort(Comparator.comparing(Preview::issuedAt).reversed());
            return results;
        }
    }

    private void acquire() {
        if (!busy.tryAcquire()) throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "DEV_V6_BUSY");
    }

    private void run(String... arguments) throws IOException {
        Files.createDirectories(root);
        Path key = root.resolve("key");
        var command = new ArrayList<>(List.of(python, script.toString()));
        command.addAll(Arrays.asList(arguments));
        var builder = new ProcessBuilder(command).redirectOutput(ProcessBuilder.Redirect.DISCARD)
                .redirectError(ProcessBuilder.Redirect.INHERIT);
        builder.environment().put("APP_BOOK_PREVIEW_V6_TEST_KEY", readOrCreateKey(key));
        builder.environment().put("PAGE_MATCHING_TOKEN", workerToken);
        builder.environment().put("PYTHONDONTWRITEBYTECODE", "1");
        Process process;
        try {
            process = builder.start();
        } catch (IOException error) {
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "DEV_V6_PYTHON_UNAVAILABLE", error);
        }
        try {
            long timeoutSeconds = "trace".equals(arguments[0]) ? 900 : 180;
            if (!process.waitFor(timeoutSeconds, TimeUnit.SECONDS)) {
                throw new ResponseStatusException(HttpStatus.GATEWAY_TIMEOUT, "DEV_V6_TIMEOUT");
            }
            if (process.exitValue() != 0) {
                throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "DEV_V6_PROCESS_FAILED");
            }
        } catch (InterruptedException error) {
            Thread.currentThread().interrupt();
            throw new IOException("V6 task interrupted", error);
        } finally {
            if (process.isAlive()) process.destroyForcibly();
        }
    }

    private synchronized String readOrCreateKey(Path key) throws IOException {
        if (!Files.isRegularFile(key)) {
            atomicWrite(root, "key", randomHex(32).getBytes(java.nio.charset.StandardCharsets.US_ASCII));
        }
        return Files.readString(key).strip();
    }

    private static String randomHex(int size) {
        byte[] bytes = new byte[size];
        RANDOM.nextBytes(bytes);
        return HexFormat.of().formatHex(bytes);
    }

    private static void atomicWrite(Path folder, String name, byte[] bytes) throws IOException {
        var temporary = Files.createTempFile(folder, "dev-v6-", ".tmp");
        try {
            Files.write(temporary, bytes);
            Files.move(temporary, folder.resolve(name), StandardCopyOption.ATOMIC_MOVE);
        } finally {
            Files.deleteIfExists(temporary);
        }
    }

    public record Preview(String sessionId, Selection selection, String embeddingConfig, double amplitude, String issuedAt) {}
}
