package com.soa.gr6.lms.service.imple;

import com.soa.gr6.lms.dto.AnalysisJobResponse.PageOption;
import com.soa.gr6.lms.dto.AnalysisJobResponse.Selection;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Profile;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import javax.imageio.ImageIO;
import java.io.IOException;
import java.io.InputStream;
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
import java.util.concurrent.Semaphore;
import java.util.concurrent.TimeUnit;

@Service
@Profile("dev")
public class DevV6PreviewService {
    private static final JsonMapper JSON = JsonMapper.builder().build();
    private static final SecureRandom RANDOM = new SecureRandom();
    private static final String CONFIG = "V6-DCT32-8AC-local-spatial-v1";
    private static final int MAX_PREVIEWS = 1100;
    private static final int V5_REFERENCE_SEARCH_LIMIT = 64;
    private final Semaphore busy = new Semaphore(1);
    private final BookPreviewForensicsStore storage;
    private final BookPreviewServiceImpl previews;
    private final Path root;
    private final Path script;
    private final String python;
    private final String workerUrl;
    private final String workerToken;

    public DevV6PreviewService(BookPreviewForensicsStore storage, BookPreviewServiceImpl previews,
            @Value("${app.book-preview.storage-directory}") String directory,
            @Value("${APP_DEV_V6_PYTHON:python}") String python,
            @Value("${APP_DEV_V6_SCRIPT:page-matching/spread_v6_dev.py}") String script,
            @Value("${APP_PAGE_MATCHING_URL:http://127.0.0.1:8092}") String workerUrl,
            @Value("${PAGE_MATCHING_TOKEN:}") String workerToken) {
        this.storage = storage;
        this.previews = previews;
        this.root = Path.of(directory).toAbsolutePath().normalize().resolve("dev-v6");
        this.script = Path.of(script).toAbsolutePath().normalize();
        this.python = python;
        this.workerUrl = workerUrl;
        this.workerToken = workerToken;
    }

    public List<PageOption> pages() {
        return storage.analysisPages(null);
    }

    public List<Preview> list(Selection selection) throws IOException {
        return list(folder(selection, canonical(selection)));
    }

    public Preview issue(Selection selection) throws IOException {
        acquire();
        try {
            var canonical = canonical(selection);
            var folder = Files.createDirectories(folder(selection, canonical));
            var existing = list(folder);
            if (existing.size() >= MAX_PREVIEWS) {
                throw new ResponseStatusException(HttpStatus.CONFLICT, "DEV_V6_PREVIEW_LIMIT");
            }
            if (!Files.exists(folder.resolve("config.json"))) {
                var donor = storage.spreadIssuances(selection.pdfVersion(), selection.pageNumber(),
                                selection.bookId(), V5_REFERENCE_SEARCH_LIMIT).stream()
                        .filter(row -> row.canonical().id().equals(canonical.id()))
                        .filter(row -> previews.spreadEncoder(row.config()) != null).findFirst()
                        .orElseThrow(() -> new ResponseStatusException(HttpStatus.CONFLICT, "DEV_V6_V5_REFERENCE_REQUIRED"));
                var source = storage.image(canonical);
                var encoder = previews.spreadEncoder(donor.config());
                var context = new BookPreviewSpreadSpectrum.Context(selection.bookId(), selection.pdfVersion(),
                        donor.session(), selection.pageNumber(), canonical.id());
                Files.write(folder.resolve("reference.png"),
                        BookPreviewImages.toPng(BookPreviewSpreadSpectrum.reference(source)));
                Files.write(folder.resolve("v5-donor.png"), BookPreviewImages.toPng(encoder.embed(source, context).image()));
            }
            String session;
            do {
                session = randomHex(6);
            } while (Files.exists(folder.resolve(session + ".png")) || Files.exists(folder.resolve(session + ".json")));
            Path body = Files.createTempFile(folder, "body-", ".png");
            try {
                run("issue", folder.toString(), Integer.toString(selection.pageNumber()), session, body.toString());
                var image = ImageIO.read(body.toFile());
                if (image == null) throw new IOException("Missing V6 image");
                BookPreviewQrMarks.draw(image, session, selection.pageNumber());
                atomicWrite(folder, session + ".png", BookPreviewImages.toPng(image));
                JsonNode config = JSON.readTree(folder.resolve("config.json").toFile());
                var preview = new Preview(session, selection, CONFIG, config.path("amplitude").asDouble(), Instant.now().toString());
                atomicWrite(folder, session + ".json", JSON.writeValueAsBytes(preview));
                return preview;
            } finally {
                Files.deleteIfExists(body);
            }
        } finally {
            busy.release();
        }
    }

    public synchronized byte[] image(Selection selection, String session) throws IOException {
        var folder = folder(selection, canonical(selection));
        if (!session.matches("[0-9a-f]{12}") || !Files.isRegularFile(folder.resolve(session + ".json"))) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "DEV_V6_PREVIEW_NOT_FOUND");
        }
        var png = folder.resolve(session + ".png");
        if (Files.isRegularFile(png)) return Files.readAllBytes(png);
        acquire();
        try {
            if (!Files.isRegularFile(png)) {
                var body = Files.createTempFile(folder, "body-", ".png");
                try {
                    run("issue", folder.toString(), Integer.toString(selection.pageNumber()), session, body.toString());
                    var image = ImageIO.read(body.toFile());
                    if (image == null) throw new IOException("Missing V6 image");
                    BookPreviewQrMarks.draw(image, session, selection.pageNumber());
                    atomicWrite(folder, session + ".png", BookPreviewImages.toPng(image));
                } finally {
                    Files.deleteIfExists(body);
                }
            }
            return Files.readAllBytes(png);
        } finally {
            busy.release();
        }
    }

    public JsonNode trace(Selection selection, MediaType type, InputStream image) throws IOException {
        byte[] bytes = BookPreviewImages.readEvidence(image);
        BookPreviewImages.readImage(bytes, MediaType.IMAGE_JPEG.includes(type));
        acquire();
        try {
            var folder = folder(selection, canonical(selection));
            var sessions = list(folder);
            if (sessions.isEmpty()) throw new ResponseStatusException(HttpStatus.CONFLICT, "DEV_V6_PREVIEW_REQUIRED");
            var source = Files.createTempFile(folder, "capture-", MediaType.IMAGE_PNG.includes(type) ? ".png" : ".jpg");
            var output = Files.createTempFile(folder, "trace-", ".tmp");
            try {
                Files.write(source, bytes);
                var arguments = new ArrayList<>(List.of("trace", folder.getParent().toString(),
                        Integer.toString(selection.pageNumber()), selection.pdfVersion(),
                        source.toString(), output.toString(), workerUrl));
                sessions.stream().map(Preview::sessionId).forEach(arguments::add);
                run(arguments.toArray(String[]::new));
                return JSON.readTree(output.toFile());
            } finally {
                Files.deleteIfExists(source);
                Files.deleteIfExists(output);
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
        if (!Files.isRegularFile(key)) atomicWrite(root, "key", randomHex(32).getBytes(java.nio.charset.StandardCharsets.US_ASCII));
        var command = new ArrayList<>(List.of(python, script.toString()));
        command.addAll(Arrays.asList(arguments));
        var builder = new ProcessBuilder(command).redirectOutput(ProcessBuilder.Redirect.DISCARD)
                .redirectError(ProcessBuilder.Redirect.INHERIT);
        builder.environment().put("APP_BOOK_PREVIEW_V6_TEST_KEY", Files.readString(key).strip());
        builder.environment().put("PAGE_MATCHING_TOKEN", workerToken);
        builder.environment().put("PYTHONDONTWRITEBYTECODE", "1");
        Process process;
        try {
            process = builder.start();
        } catch (IOException error) {
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "DEV_V6_PYTHON_UNAVAILABLE", error);
        }
        try {
            long timeoutSeconds = "trace".equals(arguments[0]) && arguments.length > 70 ? 900 : 180;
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
