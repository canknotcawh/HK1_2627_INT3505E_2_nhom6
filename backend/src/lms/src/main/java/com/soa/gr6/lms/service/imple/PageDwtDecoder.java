package com.soa.gr6.lms.service.imple;

import java.awt.image.BufferedImage;
import java.io.IOException;
import java.sql.Timestamp;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.util.MultiValueMap;
import org.springframework.web.multipart.MultipartFile;

import com.soa.gr6.lms.exception.ApiException;
import com.soa.gr6.lms.exception.ErrorCode;
import com.soa.gr6.lms.dto.BookPreviewAnalysisResponse.Cell;
import com.soa.gr6.lms.dto.BookPreviewAnalysisResponse.Region;

@Service
public class PageDwtDecoder {
    private static final int TILE = BookPreviewDwt.TILE;
    private static final double MINIMUM_AGREEMENT = 0.80;
    private static final int MAX_REFERENCE_SESSIONS = 32;
    private static final Map<String, Double> WEIGHTS = Map.of(
            "raw", 0.10, "notch", 0.40, "color", 0.35, "wiener", 0.15,
            "gamma", 0.15, "contrast", 0.15, "median", 0.15, "deblock", 0.15, "esdnet", 0.20);
    private final JdbcTemplate jdbc;
    private final BookPreviewDwt dwt;
    private final BookPreviewForensicsStore storage;

    public PageDwtDecoder(JdbcTemplate jdbc, BookPreviewForensicsStore storage,
                          @Value("${app.book-preview.dwt-secret:}") String secret) {
        this.jdbc = jdbc;
        this.storage = storage;
        dwt = secret.isBlank() ? null : new BookPreviewDwt(secret);
    }

    public Result decode(String documentId, int page, MultiValueMap<String, MultipartFile> files) throws IOException {
        if (!files.containsKey("raw") || !WEIGHTS.keySet().containsAll(files.keySet())
                || files.values().stream().anyMatch(parts -> parts.size() != 1 || parts.getFirst().isEmpty())) {
            throw invalid();
        }
        var sizes = jdbc.query("""
                SELECT DISTINCT p.canonical_w, p.canonical_h, c.width, c.height
                  FROM page_matching_page p JOIN book_preview_canonical c ON c.page_number = p.page_number
                 WHERE p.document_id = ? AND p.page_number = ? AND p.block_size = ? AND c.version = ?
                """, (row, index) -> new Size(row.getInt(1), row.getInt(2), row.getInt(3), row.getInt(4)),
                documentId, page, TILE, BookPreviewForensicsStore.RENDER_VERSION + ":" + documentId);
        if (dwt == null || sizes.size() != 1) return insufficient(0);
        var size = sizes.getFirst();
        if ((long) size.canonicalWidth() * size.canonicalHeight() > 6_000_000) throw invalid();

        var source = readAlignedImage(files.getFirst("raw"), size);
        var raw = toPreviewRaster(source, size.width(), size.height());
        var cells = new ArrayList<Origin>();
        for (int y = 0; y + TILE <= size.height(); y += TILE) {
            for (int x = 0; x + TILE <= size.width(); x += TILE) {
                if (fullyCovered(raw, x, y)) cells.add(new Origin(x, y));
            }
        }
        if (cells.isEmpty()) return insufficient(0);

        var planes = new ArrayList<BookPreviewDwt.VotePlane>();
        planes.add(dwt.votePlane(raw, WEIGHTS.get("raw")));
        for (String name : files.keySet()) {
            if (name.equals("raw")) continue;
            var image = toPreviewRaster(readAlignedImage(files.getFirst(name), size), size.width(), size.height());
            if (cells.stream().anyMatch(cell -> !fullyCovered(image, cell.x(), cell.y()))) throw invalid();
            planes.add(dwt.votePlane(image, WEIGHTS.get(name)));
        }

        var matches = new HashMap<String, ArrayList<Double>>();
        for (var cell : cells) {
            var voted = dwt.voteBlock(planes, cell.x(), cell.y());
            if (voted == null || voted.region().pageNumber() != page) continue;
            var encoded = voted.region().cell();
            if (encoded != null && (encoded.row() != cell.y() / TILE + 1 || encoded.column() != cell.x() / TILE + 1)) {
                continue;
            }
            matches.computeIfAbsent(voted.region().fingerprint(), key -> new ArrayList<>()).add(voted.agreement());
        }
        if (matches.isEmpty()) return matchReference(source, size, documentId, page, cells.size());
        if (matches.size() != 1) return insufficient(cells.size());
        var match = matches.entrySet().iterator().next();
        var agreements = match.getValue();
        double agreement = agreements.stream().mapToDouble(Double::doubleValue).average().orElse(0);
        String fingerprint = match.getKey();
        if (agreement < MINIMUM_AGREEMENT || !wasIssued(fingerprint, documentId, page)) {
            return insufficient(cells.size());
        }
        return new Result("matched", fingerprint, agreement * 100, cells.size(), agreements.size(),
                "/admin/logs?fingerprint=" + fingerprint);
    }

    private Result matchReference(BufferedImage source, Size size, String document, int page, int validBlocks)
            throws IOException {
        if (validBlocks < 6) return insufficient(validBlocks);
        var candidates = jdbc.query("""
                SELECT s.fingerprint, c.image_id, c.storage_path, c.sha256
                  FROM book_preview_session s JOIN book_preview_distribution d ON d.session_id = s.fingerprint
                  JOIN book_preview_canonical c ON c.image_id = d.canonical_image_id
                 WHERE s.master_version = ? AND s.created_at >= ? AND d.page_number = ?
                   AND c.page_number = d.page_number AND c.document_id = s.book_id
                   AND s.page_count >= d.page_number AND c.version = ? AND d.algorithm_version LIKE ?
                   AND c.width = ? AND c.height = ?
                 ORDER BY s.fingerprint LIMIT ?
                """, (row, index) -> new ReferenceCandidate(row.getString(1), new BookPreviewForensicsStore.Canonical(
                        row.getObject(2, UUID.class), row.getString(3)), row.getString(4)), document,
                Timestamp.from(BookPreviewServiceImpl.retentionCutoff()), page,
                BookPreviewForensicsStore.RENDER_VERSION + ":" + document, "%" + BookPreviewDwt.VERSION,
                size.width(), size.height(), MAX_REFERENCE_SESSIONS + 1);
        if (candidates.isEmpty() || candidates.size() > MAX_REFERENCE_SESSIONS
                || candidates.stream().map(ReferenceCandidate::hash).distinct().count() != 1) {
            return insufficient(validBlocks);
        }
        var original = storage.image(candidates.getFirst().canonical());
        var luminance = toPreviewRaster(luminancePlane(source), size.width(), size.height());
        var match = PageDwtReferenceMatcher.match(dwt, luminance, original, page,
                candidates.stream().map(ReferenceCandidate::fingerprint).toList());
        if (match == null) return insufficient(validBlocks);
        String fingerprint = match.fingerprint();
        return new Result("matched", fingerprint, 100.0 * match.positive() / match.blocks(), validBlocks,
                match.positive(), "/admin/logs?fingerprint=" + fingerprint, "dwt_reference");
    }

    public Result decodeQr(byte[] image) throws IOException {
        var suspect = BookPreviewImages.readImage(image, true);
        var regions = new ArrayList<>(BookPreviewQrMarks.scan(suspect, null, 0, 0).regions());
        var evidence = qrEvidence(regions);
        if (evidence == null) {
            regions.addAll(BookPreviewQrMarks.scanWithChromaCompensation(suspect));
            evidence = qrEvidence(regions);
        }
        if (evidence == null) return insufficient(0);
        var pages = jdbc.query("""
                SELECT d.page_number, c.width, c.height
                  FROM book_preview_session s JOIN book_preview_distribution d ON d.session_id = s.fingerprint
                  JOIN book_preview_canonical c ON c.image_id = d.canonical_image_id
                 WHERE s.fingerprint = ? AND s.created_at >= ? AND d.algorithm_version LIKE ?
                   AND d.page_number <= s.page_count AND c.page_number = d.page_number
                   AND c.document_id = s.book_id AND c.version = CONCAT(?, ':', s.master_version)
                """, (row, index) -> new QrPage(row.getInt(1), row.getInt(2), row.getInt(3)), evidence.fingerprint(),
                Timestamp.from(BookPreviewServiceImpl.retentionCutoff()), BookPreviewQrMarks.VERSION + "%",
                BookPreviewForensicsStore.RENDER_VERSION);
        var verified = evidence.regions().stream().filter(region -> pages.stream().anyMatch(page ->
                page.number() == region.pageNumber()
                        && BookPreviewQrMarks.originalBox(page.width(), page.height(), region.cell()) != null)).toList();
        if (verified.size() != evidence.regions().size()) return insufficient(0);
        double confidence = verified.stream().mapToDouble(region ->
                BookPreviewQrMarks.locatedConfidence(region.correctedCodewords())).average().orElseThrow();
        String fingerprint = evidence.fingerprint();
        return new Result("matched", fingerprint, confidence, 0, verified.size(), "/admin/logs?fingerprint=" + fingerprint);
    }

    static QrEvidence qrEvidence(List<Region> regions) {
        var fingerprints = regions.stream().map(Region::fingerprint).filter(Objects::nonNull).distinct().toList();
        if (fingerprints.size() != 1) return null;
        var distinct = new HashMap<QrLocation, Region>();
        for (var region : regions) {
            if (region.fingerprint() == null || region.pageNumber() == null || region.cell() == null
                    || region.correctedCodewords() == null) continue;
            distinct.merge(new QrLocation(region.pageNumber(), region.cell()), region,
                    (a, b) -> a.correctedCodewords() <= b.correctedCodewords() ? a : b);
        }
        return distinct.size() < 2 ? null : new QrEvidence(fingerprints.getFirst(), List.copyOf(distinct.values()));
    }

    private boolean wasIssued(String fingerprint, String document, int page) {
        return Boolean.TRUE.equals(jdbc.queryForObject("""
                SELECT EXISTS (
                    SELECT 1 FROM book_preview_session s
                    JOIN book_preview_distribution d ON d.session_id = s.fingerprint
                    JOIN book_preview_canonical c ON c.image_id = d.canonical_image_id
                    WHERE s.fingerprint = ? AND s.master_version = ? AND s.created_at >= ?
                      AND d.page_number = ? AND s.page_count >= ? AND c.version = ?
                )
                """, Boolean.class, fingerprint, document, Timestamp.from(BookPreviewServiceImpl.retentionCutoff()),
                page, page, BookPreviewForensicsStore.RENDER_VERSION + ":" + document));
    }

    private static BufferedImage readAlignedImage(MultipartFile part, Size size) throws IOException {
        var source = BookPreviewImages.readImage(part.getBytes(), false);
        if (!source.getColorModel().hasAlpha() || source.getWidth() != size.canonicalWidth()
                || source.getHeight() != size.canonicalHeight()) throw invalid();
        return source;
    }

    static BufferedImage luminancePlane(BufferedImage source) {
        int width = source.getWidth(), height = source.getHeight();
        int[] pixels = source.getRGB(0, 0, width, height, null, 0, width);
        for (int i = 0; i < pixels.length; i++) {
            int pixel = pixels[i];
            int luminance = (299 * ((pixel >>> 16) & 255) + 587 * green(pixel) + 114 * (pixel & 255) + 500) / 1000;
            pixels[i] = (pixel & 0xff000000) | (luminance << 8);
        }
        var plane = new BufferedImage(width, height, BufferedImage.TYPE_INT_ARGB);
        plane.setRGB(0, 0, width, height, pixels, 0, width);
        return plane;
    }

    static BufferedImage toPreviewRaster(BufferedImage source, int width, int height) {
        int sw = source.getWidth();
        int sh = source.getHeight();
        if (width == sw && height == sh) return source;
        int[] pixels = source.getRGB(0, 0, sw, sh, null, 0, sw);
        var preview = new BufferedImage(width, height, BufferedImage.TYPE_INT_ARGB);
        int[] row = new int[width];
        for (int y = 0; y < height; y++) {
            double py = Math.clamp((y + 0.5) * sh / height - 0.5, 0, sh - 1);
            int y0 = (int) py;
            int y1 = (int) Math.ceil(py);
            double dy = py - y0;
            for (int x = 0; x < width; x++) {
                double px = Math.clamp((x + 0.5) * sw / width - 0.5, 0, sw - 1);
                int x0 = (int) px;
                int x1 = (int) Math.ceil(px);
                double dx = px - x0;
                int a = pixels[y0 * sw + x0], b = pixels[y0 * sw + x1];
                int c = pixels[y1 * sw + x0], d = pixels[y1 * sw + x1];
                if ((a & b & c & d) >>> 24 != 255) {
                    row[x] = 0;
                    continue;
                }
                // The keyed DWT encoder embeds in the green channel.
                double top = green(a) * (1 - dx) + green(b) * dx;
                double bottom = green(c) * (1 - dx) + green(d) * dx;
                row[x] = 0xff000000 | ((int) Math.round(top * (1 - dy) + bottom * dy) << 8);
            }
            preview.setRGB(0, y, width, 1, row, 0, width);
        }
        return preview;
    }

    private static int green(int pixel) {
        return (pixel >>> 8) & 255;
    }

    static boolean fullyCovered(BufferedImage image, int x, int y) {
        int[] row = new int[TILE];
        for (int i = y; i < y + TILE; i++) {
            image.getRGB(x, i, TILE, 1, row, 0, TILE);
            for (int pixel : row) if (pixel >>> 24 != 255) return false;
        }
        return true;
    }

    private static ApiException invalid() {
        return new ApiException(ErrorCode.PREVIEW_IMAGE_INVALID);
    }

    private static Result insufficient(int blocks) {
        return new Result("insufficient_evidence", null, null, blocks, 0, null);
    }

    private record Origin(int x, int y) {}
    private record Size(int canonicalWidth, int canonicalHeight, int width, int height) {}

    private record QrPage(int number, int width, int height) {}
    private record QrLocation(int page, Cell cell) {}
    record QrEvidence(String fingerprint, List<Region> regions) {}
    private record ReferenceCandidate(String fingerprint, BookPreviewForensicsStore.Canonical canonical, String hash) {}

    public record Result(String status, String fingerprint, Double confidencePercent,
                         int validBlocks, int authenticatedBlocks, String logUrl, String evidenceMethod) {
        public Result(String status, String fingerprint, Double confidencePercent, int validBlocks,
                      int authenticatedBlocks, String logUrl) {
            this(status, fingerprint, confidencePercent, validBlocks, authenticatedBlocks, logUrl, null);
        }
    }
}
