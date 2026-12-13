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
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import java.nio.channels.FileChannel;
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
import com.soa.gr6.lms.dto.PreviewPageSelection.PageOption;
import com.soa.gr6.lms.dto.PreviewPageSelection.Selection;

@Component
class BookPreviewForensicsStore {
    static final String RENDER_VERSION = "pdfbox-rgb-1600-v1";
    private static final JsonMapper JSON = JsonMapper.builder().build();
    private final JdbcTemplate jdbc;
    private final Path root;
    private final List<Object> canonicalLocks = java.util.stream.IntStream.range(0, 32)
            .mapToObj(index -> new Object()).toList();

    BookPreviewForensicsStore(JdbcTemplate jdbc, @Value("${app.book-preview.storage-directory}") String directory) {
        this.jdbc = jdbc;
        this.root = Path.of(directory).toAbsolutePath().normalize();
    }

    boolean recordEvent(String fingerprint, String event, String reason) {
        return jdbc.update("""
                INSERT INTO book_preview_event (session_id, event_type, reason) VALUES (?, ?, ?)
                ON CONFLICT (session_id, event_type, reason) DO NOTHING
                """, fingerprint, event, reason) == 1;
    }

    String snapshotMaster(Path source) throws IOException {
        try (var stream = Files.newInputStream(source)) {
            return snapshotMaster(stream);
        }
    }

    String snapshotMaster(InputStream source) throws IOException {
        Path directory = Files.createDirectories(root.resolve("master"));
        Path temp = Files.createTempFile(directory, "incoming-", ".pdf");
        try {
            var digest = sha256();
            Files.copy(new DigestInputStream(source, digest), temp, StandardCopyOption.REPLACE_EXISTING);
            String version = HexFormat.of().formatHex(digest.digest());
            publish(temp, masterPath(version));
            return version;
        } finally {
            Files.deleteIfExists(temp);
        }
    }

    record Master(String sha, int pageCount) {}

    Optional<Master> legacyMaster(Path path, String stamp) {
        return jdbc.query("SELECT master_sha,page_count FROM preview_legacy_master WHERE source_path=? AND source_stamp=?",
                (row, n) -> new Master(row.getString(1), row.getInt(2)), path.toString(), stamp).stream()
                .filter(master -> Files.isRegularFile(masterPath(master.sha()))).findFirst();
    }

    void rememberMaster(Path path, String stamp, Master master) {
        jdbc.update("""
                INSERT INTO preview_legacy_master VALUES (?,?,?,?) ON CONFLICT(source_path) DO UPDATE
                SET source_stamp=excluded.source_stamp, master_sha=excluded.master_sha, page_count=excluded.page_count
                """, path.toString(), stamp, master.sha(), master.pageCount());
    }

    static String digest(Path path) throws IOException {
        var digest = sha256();
        try (var input = new DigestInputStream(Files.newInputStream(path), digest)) {
            input.transferTo(java.io.OutputStream.nullOutputStream());
        }
        return HexFormat.of().formatHex(digest.digest());
    }

    Path masterPath(String version) {
        return root.resolve("master").resolve(version + ".pdf");
    }

    Canonical canonical(BookPreviewSession session, int page) throws IOException {
        return canonical(session.getBookId(), session.getMasterVersion(), page, false);
    }

    Canonical canonical(UUID bookId, String master, int page, boolean verify) throws IOException {
        String version = RENDER_VERSION + ":" + master;
        var existing = findCanonical(bookId, page, version);
        if (existing.isPresent() && usable(existing.get(), verify)) return existing.get();

        String key = bookId + "-" + RENDER_VERSION + "-" + master + "-" + page;
        synchronized (canonicalLocks.get(Math.floorMod(key.hashCode(), canonicalLocks.size()))) {
            Path locks = Files.createDirectories(root.resolve("canonical-locks"));
            try (var channel = FileChannel.open(locks.resolve(key + ".lock"), StandardOpenOption.CREATE, StandardOpenOption.WRITE);
                    var ignored = channel.lock()) {
                var current = findCanonical(bookId, page, version);
                if (current.isPresent() && usable(current.get(), verify)) return current.get();
                return renderCanonical(bookId, master, page, version, current);
            }
        }
    }

    private boolean usable(Canonical canonical, boolean verify) throws IOException {
        var path = root.resolve(canonical.path());
        return Files.isRegularFile(path) && (!verify || path.getFileName().toString().equals(digest(path) + ".png"));
    }

    private Canonical renderCanonical(UUID bookId, String master, int page, String version,
                                      Optional<Canonical> existing) throws IOException {
        BufferedImage image;
        try (var pdf = Loader.loadPDF(masterPath(master).toFile())) {
            image = BookPreviewImages.renderPage(pdf, page - 1);
        }
        byte[] png = BookPreviewImages.toPng(image);
        String hash = HexFormat.of().formatHex(sha256().digest(png));
        String path = "canonical/" + hash + ".png";
        if (existing.isPresent() && !existing.get().path().equals(path)) {
            throw new IOException("Reconstructed page differs from the archived canonical; check renderer version");
        }
        write(path, png);
        jdbc.update("""
                INSERT INTO book_preview_canonical
                    (image_id, document_id, page_number, storage_path, sha256, width, height, version)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?)
                ON CONFLICT (document_id, page_number, version) DO UPDATE SET storage_path=excluded.storage_path,
                    sha256=excluded.sha256, width=excluded.width, height=excluded.height
                """, UUID.randomUUID(), bookId, page, path, hash, image.getWidth(), image.getHeight(), version);
        return findCanonical(bookId, page, version).orElseThrow();
    }

    Optional<Canonical> findCanonical(UUID bookId, int page, String version) {
        return jdbc.query("""
                SELECT image_id, storage_path FROM book_preview_canonical
                 WHERE document_id = ? AND page_number = ? AND version = ?
                """, (row, index) -> new Canonical(row.getObject("image_id", UUID.class), row.getString("storage_path")),
                bookId, page, version).stream().findFirst();
    }

    List<String> preparedHashes(UUID canonical, String config) {
        return jdbc.query("SELECT reference_sha,texture_sha,config_sha FROM preview_v6_prepared WHERE canonical_id=? AND config=?",
                (row, n) -> List.of(row.getString(1), row.getString(2), row.getString(3)), canonical, config)
                .stream().findFirst().orElse(List.of());
    }

    void prepared(UUID canonical, String config, List<String> hashes) {
        jdbc.update("""
                INSERT INTO preview_v6_prepared VALUES (?,?,?,?,?) ON CONFLICT (canonical_id,config) DO UPDATE SET
                reference_sha=excluded.reference_sha, texture_sha=excluded.texture_sha, config_sha=excluded.config_sha
                """, canonical, config, hashes.get(0), hashes.get(1), hashes.get(2));
    }

    List<PageOption> matchedPages(String document, int page) {
        return jdbc.query("""
                SELECT DISTINCT b.id,b.title FROM book_preview_canonical c JOIN book b ON b.id=c.document_id
                WHERE c.version=? AND c.page_number=?
                """, (row,n) -> new PageOption(row.getObject(1, UUID.class),row.getString(2),document,page),
                RENDER_VERSION + ":" + document,page);
    }

    void rememberIssued(String fingerprint, UUID canonical, String config) {
        jdbc.update("INSERT INTO preview_v6_issue VALUES (?,?,?) ON CONFLICT DO NOTHING", fingerprint, canonical, config);
    }

    List<Selection> issued(String fingerprint, int page, String config) {
        return jdbc.query("""
                SELECT c.document_id, split_part(c.version,':',2) FROM preview_v6_issue i
                JOIN book_preview_canonical c ON c.image_id=i.canonical_id
                WHERE i.fingerprint=? AND i.config=? AND c.page_number=?
                """, (row,n) -> new Selection(row.getObject(1, UUID.class),row.getString(2),page), fingerprint,config,page);
    }

    long catalogRevision() {
        return jdbc.queryForObject("SELECT revision FROM preview_catalog_revision", Long.class);
    }

    Optional<Selection> cachedMatch(String scope, String hash, long revision) {
        return jdbc.query("""
                SELECT document_id,page_number FROM preview_source_match WHERE scope=? AND image_sha=? AND catalog_revision=?
                """, (row,n) -> new Selection(null,row.getString(1),row.getInt(2)), scope,hash,revision)
                .stream().findFirst();
    }

    void cacheMatch(String scope, String hash, long revision, String document, int page) {
        jdbc.update("""
                INSERT INTO preview_source_match VALUES (?,?,?,?,?) ON CONFLICT(scope,image_sha) DO UPDATE
                SET catalog_revision=excluded.catalog_revision, document_id=excluded.document_id,page_number=excluded.page_number
                """,scope,hash,revision,document,page);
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

    List<PageOption> analysisPages(Selection selection) {
        return analysisPages(selection, false);
    }

    List<PageOption> analysisPages(Selection selection, boolean unpreparedOnly) {
        String filter = selection == null ? "" : " AND b.id=? AND p.document_id=? AND p.page_number=?";
        Object[] args = selection == null
                ? new Object[]{RENDER_VERSION, DevV6PreviewService.CONFIG, Timestamp.from(BookPreviewServiceImpl.retentionCutoff())}
                : new Object[]{RENDER_VERSION, DevV6PreviewService.CONFIG, Timestamp.from(BookPreviewServiceImpl.retentionCutoff()),
                        selection.bookId(),selection.pdfVersion(),selection.pageNumber()};
        return jdbc.query("""
                SELECT b.id,b.title,p.document_id,p.page_number FROM book_preview_canonical c
                JOIN book b ON b.id=c.document_id
                JOIN page_matching_page p ON c.page_number=p.page_number AND c.version=CONCAT(?, ':',p.document_id)
                WHERE (EXISTS (SELECT 1 FROM preview_v6_prepared v WHERE v.canonical_id=c.image_id AND v.config=?)
                    OR EXISTS (SELECT 1 FROM book_preview_session s WHERE s.book_id=b.id AND s.master_version=p.document_id
                       AND s.page_count>=p.page_number AND s.created_at>=?))
                """ + filter + (unpreparedOnly ? " AND NOT EXISTS (SELECT 1 FROM preview_v6_prepared old WHERE old.canonical_id=c.image_id AND old.config='" + DevV6PreviewService.CONFIG + "')" : "")
                        + " ORDER BY b.title,b.id,p.document_id,p.page_number",
                (row,n) -> new PageOption(row.getObject(1,UUID.class),row.getString(2),row.getString(3),row.getInt(4)), args);
    }

    List<PageOption> v6Pages(String config) {
        return jdbc.query("""
                SELECT DISTINCT b.id, b.title, s.master_version, d.page_number
                  FROM book_preview_distribution d
                  JOIN book_preview_session s ON s.fingerprint = d.session_id
                  JOIN book b ON b.id = s.book_id
                 WHERE d.embedding_config_version = ? AND s.created_at >= ? AND s.master_version IS NOT NULL
                 UNION
                SELECT b.id,b.title,split_part(c.version,':',2),c.page_number FROM preview_v6_issue i
                  JOIN book_preview_canonical c ON c.image_id=i.canonical_id JOIN book b ON b.id=c.document_id
                 WHERE i.config=?
                 ORDER BY 2,1,3,4
                """, (row, index) -> new PageOption(row.getObject(1, UUID.class), row.getString(2),
                        row.getString(3), row.getInt(4)), config, Timestamp.from(BookPreviewServiceImpl.retentionCutoff()), config);
    }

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
            Files.move(temp, target, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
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
