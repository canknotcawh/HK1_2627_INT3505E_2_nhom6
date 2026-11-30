package com.soa.gr6.lms.service.imple;

import com.soa.gr6.lms.domain.BookPreviewSession;
import com.soa.gr6.lms.dto.BookPreviewAnalysisResponse;
import com.soa.gr6.lms.dto.BookPreviewAnalysisResponse.Distribution;
import org.apache.pdfbox.Loader;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import tools.jackson.databind.json.JsonMapper;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.security.DigestInputStream;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.HashMap;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import com.soa.gr6.lms.dto.AnalysisJobResponse.PageOption;
import com.soa.gr6.lms.dto.AnalysisJobResponse.Selection;

@Component
class BookPreviewForensicsStore {
    static final String RENDER_VERSION = "pdfbox-rgb-1600-v1";
    private static final JsonMapper JSON = JsonMapper.builder().build();
    private final JdbcTemplate jdbc;
    private final Path root;

    BookPreviewForensicsStore(JdbcTemplate jdbc, @Value("${app.book-preview.storage-directory}") String directory) {
        this.jdbc = jdbc;
        this.root = Path.of(directory).toAbsolutePath().normalize();
    }

    String snapshotMaster(Path source) throws IOException {
        Path directory = Files.createDirectories(root.resolve("master"));
        Path temp = Files.createTempFile(directory, "incoming-", ".pdf");
        try {
            var digest = sha256();
            try (var stream = new DigestInputStream(Files.newInputStream(source), digest)) {
                Files.copy(stream, temp, StandardCopyOption.REPLACE_EXISTING);
            }
            String version = HexFormat.of().formatHex(digest.digest());
            publish(temp, masterPath(version));
            return version;
        } finally {
            Files.deleteIfExists(temp);
        }
    }

    Path masterPath(String version) {
        return root.resolve("master").resolve(version + ".pdf");
    }

    Canonical canonical(BookPreviewSession session, int page) throws IOException {
        String version = RENDER_VERSION + ":" + session.getMasterVersion();
        var existing = findCanonical(session.getBookId(), page, version);
        if (existing.isPresent()) return existing.get();

        BufferedImage image;
        try (var pdf = Loader.loadPDF(masterPath(session.getMasterVersion()).toFile())) {
            image = BookPreviewImages.renderPage(pdf, page - 1);
        }
        byte[] png = BookPreviewImages.toPng(image);
        String hash = HexFormat.of().formatHex(sha256().digest(png));
        String path = "canonical/" + hash + ".png";
        write(path, png);
        jdbc.update("""
                INSERT INTO book_preview_canonical
                    (image_id, document_id, page_number, storage_path, sha256, width, height, version)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?)
                ON CONFLICT (document_id, page_number, version) DO NOTHING
                """, UUID.randomUUID(), session.getBookId(), page, path, hash, image.getWidth(), image.getHeight(), version);
        return findCanonical(session.getBookId(), page, version).orElseThrow();
    }

    Optional<Canonical> findCanonical(UUID bookId, int page, String version) {
        return jdbc.query("""
                SELECT image_id, storage_path FROM book_preview_canonical
                 WHERE document_id = ? AND page_number = ? AND version = ?
                """, (row, index) -> new Canonical(row.getObject("image_id", UUID.class), row.getString("storage_path")),
                bookId, page, version).stream().findFirst();
    }

    void recordDistribution(String fingerprint, int page, Canonical canonical, String algorithm, String config) {
        jdbc.update("""
                INSERT INTO book_preview_distribution
                    (distribution_id, canonical_image_id, session_id, page_number, algorithm_version, embedding_config_version)
                VALUES (?, ?, ?, ?, ?, ?)
                ON CONFLICT (session_id, page_number) DO NOTHING
                """, UUID.randomUUID(), canonical.id(), fingerprint, page, algorithm, config);
    }

    List<Distribution> distributions(String fingerprint) {
        return jdbc.query("""
                SELECT d.distribution_id, d.canonical_image_id, d.page_number, c.version, c.width, c.height,
                       d.algorithm_version, d.embedding_config_version
                  FROM book_preview_distribution d JOIN book_preview_canonical c ON c.image_id = d.canonical_image_id
                 WHERE d.session_id = ? ORDER BY d.page_number
                """, (row, index) -> new Distribution(row.getObject("distribution_id", UUID.class),
                        row.getObject("canonical_image_id", UUID.class), row.getInt("page_number"),
                        row.getString("version"), row.getString("algorithm_version"),
                        row.getString("embedding_config_version"), row.getInt("width"), row.getInt("height")), fingerprint);
    }

    Optional<Canonical> distributedPage(String fingerprint, int page) {
        return jdbc.query("""
                SELECT c.image_id, c.storage_path
                  FROM book_preview_distribution d JOIN book_preview_canonical c ON c.image_id = d.canonical_image_id
                 WHERE d.session_id = ? AND d.page_number = ?
                """, (row, index) -> new Canonical(row.getObject("image_id", UUID.class), row.getString("storage_path")),
                fingerprint, page).stream().findFirst();
    }

    List<SpreadIssuance> spreadIssuances(String version, int page, int limit) {
        return spreadIssuances(version, page, null, limit);
    }

    List<SpreadIssuance> spreadIssuances(String version, int page, UUID bookId, int limit) {
        return jdbc.query("""
                SELECT s.fingerprint, s.book_id, c.image_id, c.storage_path, d.embedding_config_version
                FROM book_preview_distribution d
                JOIN book_preview_session s ON s.fingerprint = d.session_id
                JOIN book_preview_canonical c ON c.image_id = d.canonical_image_id
                WHERE d.page_number = ? AND c.page_number = d.page_number AND c.document_id = s.book_id
                  AND s.page_count >= d.page_number AND s.master_version = ?
                  AND c.version = ? AND s.created_at >= ?
                  AND d.embedding_config_version = s.embedding_config
                  AND d.algorithm_version = ?
                """ + (bookId == null ? "" : " AND s.book_id = ?") + " ORDER BY s.fingerprint LIMIT ?",
                (row, index) -> new SpreadIssuance(row.getString(1), row.getObject(2, UUID.class),
                        new Canonical(row.getObject(3, UUID.class), row.getString(4)), row.getString(5)),
                issuanceParams(version, page, bookId, limit));
    }

    private static Object[] issuanceParams(String version, int page, UUID bookId, int limit) {
        var params = new java.util.ArrayList<Object>(List.of(page, version, RENDER_VERSION + ":" + version,
                Timestamp.from(BookPreviewServiceImpl.retentionCutoff()),
                BookPreviewQrMarks.VERSION + "+DWT_SPREAD_SPECTRUM:" + BookPreviewSpreadSpectrum.VERSION));
        if (bookId != null) params.add(bookId);
        params.add(limit);
        return params.toArray();
    }

    List<PageOption> analysisPages(Selection selection) {
        String filter = selection == null ? "" : " AND b.id = ? AND s.master_version = ? AND p.page_number = ?";
        Object[] args = selection == null
                ? new Object[]{RENDER_VERSION, Timestamp.from(BookPreviewServiceImpl.retentionCutoff())}
                : new Object[]{RENDER_VERSION, Timestamp.from(BookPreviewServiceImpl.retentionCutoff()),
                        selection.bookId(), selection.pdfVersion(), selection.pageNumber()};
        return jdbc.query("""
                SELECT DISTINCT b.id, b.title, s.master_version, p.page_number
                  FROM book_preview_session s JOIN book b ON b.id = s.book_id
                  JOIN page_matching_page p ON p.document_id = s.master_version AND p.page_number <= s.page_count
                  JOIN book_preview_canonical c ON c.document_id = b.id AND c.page_number = p.page_number
                   AND c.version = CONCAT(?, ':', s.master_version)
                 WHERE s.created_at >= ?
                """ + filter + " ORDER BY b.title, b.id, s.master_version, p.page_number",
                (row, number) -> new PageOption(row.getObject(1, UUID.class), row.getString(2),
                        row.getString(3), row.getInt(4)), args);
    }

    List<PageOption> v6Pages(String config) {
        return jdbc.query("""
                SELECT DISTINCT b.id, b.title, s.master_version, d.page_number
                  FROM book_preview_distribution d
                  JOIN book_preview_session s ON s.fingerprint = d.session_id
                  JOIN book b ON b.id = s.book_id
                 WHERE d.embedding_config_version = ? AND s.created_at >= ? AND s.master_version IS NOT NULL
                 ORDER BY b.title, b.id, s.master_version, d.page_number
                """, (row, index) -> new PageOption(row.getObject(1, UUID.class), row.getString(2),
                        row.getString(3), row.getInt(4)), config, Timestamp.from(BookPreviewServiceImpl.retentionCutoff()));
    }

    boolean qrMatchesSelection(String session, Selection selection) {
        return Boolean.TRUE.equals(jdbc.queryForObject("""
                SELECT EXISTS (SELECT 1 FROM book_preview_session
                 WHERE fingerprint = ? AND book_id = ? AND master_version = ?)
                """, Boolean.class, session, selection.bookId(), selection.pdfVersion()));
    }

    record SpreadIssuance(String session, UUID book, Canonical canonical, String config) {}

    byte[] png(Canonical canonical) throws IOException {
        return Files.readAllBytes(root.resolve(canonical.path()));
    }

    BufferedImage image(Canonical canonical) throws IOException {
        var image = ImageIO.read(root.resolve(canonical.path()).toFile());
        if (image == null) throw new IOException("Invalid stored canonical PNG");
        return image;
    }

    void recordAnalysis(BookPreviewAnalysisResponse result, UUID canonical, byte[] suspect) throws IOException {
        String path = "suspect/" + result.analysisId() + ".image";
        var dwt = new HashMap<String, Object>();
        dwt.put("tokens", result.dwtTokens());
        dwt.put("regions", result.dwtRegions());
        dwt.put("checked", result.dwtChecked());
        dwt.put("status", result.dwtStatus());
        dwt.put("diagnostics", result.diagnostics());
        dwt.put("suspectSha256", HexFormat.of().formatHex(sha256().digest(suspect)));
        write(path, suspect);
        try {
            jdbc.update("""
                    INSERT INTO book_preview_leak_analysis
                        (analysis_id, suspect_image_path, matched_canonical_image_id, qr_result, dwt_result, verification_status)
                    VALUES (?, ?, ?, CAST(? AS jsonb), CAST(? AS jsonb), ?)
                    """, result.analysisId(), path, canonical,
                    JSON.writeValueAsString(Map.of("tokens", result.qrTokens(), "regions", result.qrRegions())),
                    JSON.writeValueAsString(dwt), result.status().name());
        } catch (RuntimeException error) {
            try {
                Files.deleteIfExists(root.resolve(path));
            } catch (IOException cleanup) {
                error.addSuppressed(cleanup);
            }
            throw error;
        }
    }

    void removeOldAnalyses(Instant cutoff) throws IOException {
        var paths = jdbc.queryForList("""
                SELECT suspect_image_path FROM book_preview_leak_analysis WHERE created_at < ?
                """, String.class, Timestamp.from(cutoff));
        for (String path : paths) {
            Files.deleteIfExists(root.resolve(path));
            jdbc.update("DELETE FROM book_preview_leak_analysis WHERE suspect_image_path = ?", path);
        }
    }

    private void write(String relative, byte[] bytes) throws IOException {
        Path target = root.resolve(relative);
        Files.createDirectories(target.getParent());
        Path temp = Files.createTempFile(target.getParent(), "incoming-", ".tmp");
        try {
            Files.write(temp, bytes);
            publish(temp, target);
        } finally {
            Files.deleteIfExists(temp);
        }
    }

    private static void publish(Path temp, Path target) throws IOException {
        if (!Files.exists(target)) Files.move(temp, target, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
    }

    private static MessageDigest sha256() {
        try {
            return MessageDigest.getInstance("SHA-256");
        } catch (NoSuchAlgorithmException error) {
            throw new IllegalStateException("SHA-256 is required", error);
        }
    }

    record Canonical(UUID id, String path) {}
}
