package com.soa.gr6.lms.service.imple;

import com.soa.gr6.lms.dto.BookPreviewAnalysisResponse.Cell;
import com.soa.gr6.lms.dto.BookPreviewAnalysisResponse.Region;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

import java.awt.image.BufferedImage;
import java.sql.Timestamp;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Objects;

@Service
public class PreviewQrDecoder {
    private final JdbcTemplate jdbc;

    public PreviewQrDecoder(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public Result decodeQr(byte[] image) {
        return decodeQr(BookPreviewImages.readImage(image, true));
    }

    Result decodeQr(BufferedImage suspect) {
        return decodeQr(suspect, () -> {});
    }

    Result decodeQr(BufferedImage suspect, Runnable checkpoint) {
        var regions = new ArrayList<>(BookPreviewQrMarks.scan(suspect, null, 0, 0, checkpoint).regions());
        var evidence = qrEvidence(regions);
        if (evidence == null) {
            regions.addAll(BookPreviewQrMarks.scanWithChromaCompensation(suspect, checkpoint));
            evidence = qrEvidence(regions);
        }
        if (evidence == null) return insufficient();
        checkpoint.run();
        var pages = jdbc.query("""
                SELECT d.page_number, c.width, c.height, d.algorithm_version
                  FROM book_preview_session s JOIN book_preview_distribution d ON d.session_id = s.fingerprint
                  JOIN book_preview_canonical c ON c.image_id = d.canonical_image_id
                 WHERE s.fingerprint = ? AND s.created_at >= ? AND d.algorithm_version LIKE ?
                   AND d.page_number <= s.page_count AND c.page_number = d.page_number
                   AND c.document_id = s.book_id AND c.version = CONCAT(?, ':', s.master_version)
                """, (row, index) -> new QrPage(row.getInt(1), row.getInt(2), row.getInt(3), row.getString(4)), evidence.fingerprint(),
                Timestamp.from(BookPreviewServiceImpl.retentionCutoff()), BookPreviewQrMarks.VERSION + "%",
                BookPreviewForensicsStore.RENDER_VERSION);
        var verified = evidence.regions().stream().filter(region -> pages.stream().anyMatch(page ->
                page.number() == region.pageNumber()
                        && BookPreviewQrMarks.originalBox(page.width(), page.height(), region.cell(), page.algorithm()) != null)).toList();
        if (verified.size() != evidence.regions().size()) return insufficient();
        double confidence = verified.stream().mapToDouble(region ->
                BookPreviewQrMarks.locatedConfidence(region.correctedCodewords())).average().orElseThrow();
        String fingerprint = evidence.fingerprint();
        return new Result("matched", fingerprint, confidence, 0, verified.size(), "/admin/logs?fingerprint=" + fingerprint, verified);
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

    private static Result insufficient() {
        return new Result("insufficient_evidence", null, null, 0, 0, null, List.of());
    }

    private record QrLocation(int page, Cell cell) {}
    private record QrPage(int number, int width, int height, String algorithm) {}
    record QrEvidence(String fingerprint, List<Region> regions) {}

    public record Result(String status, String fingerprint, Double confidencePercent, int validBlocks,
                         int authenticatedBlocks, String logUrl, List<Region> regions) {}
}
