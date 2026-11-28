package com.soa.gr6.lms.service.imple;

import com.soa.gr6.lms.domain.Book;
import com.soa.gr6.lms.domain.BookPreviewSession;
import com.soa.gr6.lms.controller.admin.AdminBookPreviewController;
import com.soa.gr6.lms.dto.BookPreviewAnalysisResponse.Status;
import com.soa.gr6.lms.dto.BookPreviewAnalysisResponse.DwtStatus;
import com.soa.gr6.lms.dto.BookPreviewAnalysisResponse.Cell;
import com.soa.gr6.lms.repository.BookPreviewSessionRepository;
import com.soa.gr6.lms.repository.BookRepository;
import com.soa.gr6.lms.repository.UserRepository;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.common.PDRectangle;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.ArgumentCaptor;
import org.springframework.core.io.ClassPathResource;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.jdbc.datasource.init.ResourceDatabasePopulator;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import javax.imageio.ImageIO;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.nio.file.Path;
import java.sql.Timestamp;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@EnabledIfEnvironmentVariable(named = "PREVIEW_TEST_JDBC_URL", matches = ".+")
class BookPreviewForensicsIntegrationTest {
    @TempDir Path directory;

    @Test
    void distributesVerifiedPngAndTracesAgainstThePinnedMasterAfterReplacement() throws Exception {
        String url = System.getenv("PREVIEW_TEST_JDBC_URL");
        String username = System.getenv().getOrDefault("PREVIEW_TEST_JDBC_USER", "lms");
        String password = System.getenv().getOrDefault("PREVIEW_TEST_JDBC_PASSWORD", "lms");
        String schema = "preview_test_" + UUID.randomUUID().toString().replace("-", "");
        var server = new JdbcTemplate(new DriverManagerDataSource(url, username, password));
        server.execute("CREATE SCHEMA " + schema);
        try {
            var datasource = new DriverManagerDataSource(url, username, password);
            datasource.setSchema(schema);
            new ResourceDatabasePopulator(
                    new ClassPathResource("db/migration/V18__add_book_preview_sessions.sql"),
                    new ClassPathResource("db/migration/V19__add_preview_forensics.sql")).execute(datasource);
            verifyPipeline(new JdbcTemplate(datasource));
        } finally {
            server.execute("DROP SCHEMA " + schema + " CASCADE");
        }
    }

    private void verifyPipeline(JdbcTemplate jdbc) throws Exception {
        var storage = new BookPreviewForensicsStore(jdbc, directory.resolve("storage").toString());
        var books = mock(BookRepository.class);
        var sessions = mock(BookPreviewSessionRepository.class);
        var service = new BookPreviewServiceImpl(books, sessions, mock(UserRepository.class), storage,
                directory.toString(), "HYBRID", BookPreviewDwtTest.KEY, "integration");
        var bookId = UUID.randomUUID();
        var source = directory.resolve(bookId + ".pdf");
        when(books.findById(bookId)).thenReturn(Optional.of(new Book(bookId, "Integration preview")));
        writeMaster(source, PDRectangle.LETTER);
        var started = service.start(bookId, null);
        var captor = ArgumentCaptor.forClass(BookPreviewSession.class);
        verify(sessions).save(captor.capture());
        var session = captor.getValue();
        jdbc.update("""
                INSERT INTO book_preview_session
                    (fingerprint, token_hash, book_id, book_title, page_count, created_at, expires_at, master_version, embedding_config)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?)
                """, session.getFingerprint(), session.getTokenHash(), session.getBookId(), session.getBookTitle(),
                session.getPageCount(), Timestamp.from(session.getCreatedAt()), Timestamp.from(session.getExpiresAt()),
                session.getMasterVersion(), session.getEmbeddingConfig());
        when(sessions.findByTokenHashAndBookId(session.getTokenHash(), bookId)).thenReturn(Optional.of(session));
        when(sessions.findByFingerprintAndCreatedAtGreaterThanEqual(eq(session.getFingerprint()), any()))
                .thenReturn(Optional.of(session));

        writeMaster(source, PDRectangle.A4);
        var distributed = service.page(bookId, 1, started.token());
        assertThat(service.page(bookId, 1, started.token())).isEqualTo(distributed);
        var original = ImageIO.read(new ByteArrayInputStream(service.originalPage(session.getFingerprint(), 1)));
        assertThat(original.getWidth()).isEqualTo((int) (612 * (1600f / 792)));
        var result = service.analyzeImage(new ByteArrayInputStream(distributed), null, null);
        assertThat(result.status()).isEqualTo(Status.MATCH);
        assertThat(result.dwtStatus()).isEqualTo(DwtStatus.CHECKED);
        assertThat(result.dwtChecked()).isPositive();
        assertThat(result.qrTokens()).containsExactly(session.getFingerprint());
        assertThat(result.dwtTokens()).containsExactly(session.getFingerprint());
        assertThat(result.session().fingerprint()).isEqualTo(session.getFingerprint());
        assertThat(result.alignment()).isNotNull();
        assertThat(result.distributions()).singleElement().satisfies(distribution ->
                assertThat(distribution.canonicalVersion()).endsWith(session.getMasterVersion()));
        assertThat(jdbc.queryForObject("SELECT verification_status FROM book_preview_leak_analysis WHERE analysis_id = ?",
                String.class, result.analysisId())).isEqualTo("MATCH");
        assertThat(jdbc.queryForObject("SELECT count(*) FROM book_preview_distribution", Integer.class)).isEqualTo(1);

        var mixed = BookPreviewDwtTest.page(480, 480);
        new BookPreviewDwt(BookPreviewDwtTest.KEY).draw(mixed, "ff11bb99e099", 1);
        BookPreviewQrMarks.draw(mixed, session.getFingerprint(), 1);
        var conflicted = service.analyzeImage(new ByteArrayInputStream(BookPreviewImages.toPng(mixed)), null, null);
        assertThat(conflicted.status()).isEqualTo(Status.CONFLICT);
        assertThat(conflicted.session()).isNull();
        assertThat(conflicted.distributions()).isEmpty();

        var markedPage = ImageIO.read(new ByteArrayInputStream(distributed));
        var qrOnlyPage = ImageIO.read(new ByteArrayInputStream(service.originalPage(session.getFingerprint(), 1)));
        BookPreviewQrMarks.draw(qrOnlyPage, session.getFingerprint(), 1);
        var api = MockMvcBuilders.standaloneSetup(new AdminBookPreviewController(service)).build();
        var qrBox = BookPreviewQrMarks.originalBox(original.getWidth(), original.getHeight(), new Cell(2, 2));
        var qrCrop = qrOnlyPage.getSubimage(qrBox.x(), qrBox.y(), qrBox.width(), qrBox.height());
        api.perform(post("/api/v1/admin/book-preview-logs/analyze-image").contentType(MediaType.IMAGE_PNG)
                        .content(BookPreviewImages.toPng(qrCrop)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("QR_ONLY"))
                .andExpect(jsonPath("$.alignment").isEmpty())
                .andExpect(jsonPath("$.qrRegions[0].cell.row").value(2))
                .andExpect(jsonPath("$.qrRegions[0].cell.column").value(2))
                .andExpect(jsonPath("$.qrRegions[0].original.x").value(qrBox.x()))
                .andExpect(jsonPath("$.qrRegions[0].original.y").value(qrBox.y()))
                .andExpect(jsonPath("$.qrRegions[0].original.width").value(qrBox.width()))
                .andExpect(jsonPath("$.qrRegions[0].original.height").value(qrBox.height()));

        var previousQr = BookPreviewQrMarks.originalBox(original.getWidth(), original.getHeight(), new Cell(2, 1));
        int left = previousQr.x() + previousQr.width() - 24;
        int cropWidth = qrBox.x() + qrBox.width() - left;
        var partialQr = qrOnlyPage.getSubimage(left, qrBox.y(), cropWidth, qrBox.height());
        api.perform(post("/api/v1/admin/book-preview-logs/analyze-image").contentType(MediaType.IMAGE_PNG)
                        .content(BookPreviewImages.toPng(partialQr)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("QR_ONLY"))
                .andExpect(jsonPath("$.coverage.original.x").value(left))
                .andExpect(jsonPath("$.coverage.suspect.width").value(cropWidth));

        int screenshotLeft = Math.max(0, qrBox.x() - 90);
        int screenshotTop = qrBox.y() - 80;
        var fullScaleCrop = markedPage.getSubimage(screenshotLeft, screenshotTop, 420, 360);
        var screenshot = new BufferedImage(239, 205, BufferedImage.TYPE_INT_RGB);
        var graphics = screenshot.createGraphics();
        try {
            graphics.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
            graphics.drawImage(fullScaleCrop, 0, 0, screenshot.getWidth(), screenshot.getHeight(), null);
        } finally {
            graphics.dispose();
        }
        var scaled = service.analyzeImage(new ByteArrayInputStream(BookPreviewImages.toPng(screenshot)), null, null);
        assertThat(scaled.qrTokens()).containsExactly(session.getFingerprint());
        assertThat(scaled.dwtStatus()).isEqualTo(DwtStatus.CHECKED);
        assertThat(scaled.coverage().original().x()).isBetween(screenshotLeft - 5, screenshotLeft + 5);
        assertThat(scaled.coverage().original().y()).isBetween(screenshotTop - 5, screenshotTop + 5);
        assertThat(scaled.coverage().suspect().width()).isGreaterThan(qrBox.width() * 4 / 5);

        var tile = markedPage.getSubimage(512, 384, BookPreviewDwt.TILE, BookPreviewDwt.TILE);
        api.perform(post("/api/v1/admin/book-preview-logs/analyze-image").contentType(MediaType.IMAGE_PNG)
                        .content(BookPreviewImages.toPng(tile)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("DWT_ONLY"))
                .andExpect(jsonPath("$.qrTokens").isEmpty())
                .andExpect(jsonPath("$.dwtStatus").value("CHECKED"))
                .andExpect(jsonPath("$.session.fingerprint").value(session.getFingerprint()))
                .andExpect(jsonPath("$.dwtRegions[0].cell.row").value(4))
                .andExpect(jsonPath("$.dwtRegions[0].cell.column").value(5))
                .andExpect(jsonPath("$.dwtRegions[0].original.x").value(512))
                .andExpect(jsonPath("$.dwtRegions[0].original.y").value(384))
                .andExpect(jsonPath("$.dwtRegions[0].original.width").value(128))
                .andExpect(jsonPath("$.dwtRegions[0].original.height").value(128));

        var partialDwt = markedPage.getSubimage(487, 373, 210, 145);
        api.perform(post("/api/v1/admin/book-preview-logs/analyze-image").contentType(MediaType.IMAGE_PNG)
                        .content(BookPreviewImages.toPng(partialDwt)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("DWT_ONLY"))
                .andExpect(jsonPath("$.coverage.original.x").value(487))
                .andExpect(jsonPath("$.coverage.original.y").value(373))
                .andExpect(jsonPath("$.coverage.original.width").value(210))
                .andExpect(jsonPath("$.coverage.original.height").value(145))
                .andExpect(jsonPath("$.coverage.suspect.x").value(0))
                .andExpect(jsonPath("$.coverage.suspect.y").value(0));

        var jpeg = new ByteArrayOutputStream();
        ImageIO.write(BookPreviewDwtTest.page(320, 320), "jpeg", jpeg);
        assertThat(service.analyzeImage(new ByteArrayInputStream(jpeg.toByteArray()), null, null).status())
                .isEqualTo(Status.NOT_DETECTED);
    }

    private static void writeMaster(Path source, PDRectangle size) throws Exception {
        try (var pdf = new PDDocument()) {
            pdf.addPage(new PDPage(size));
            pdf.save(source.toFile());
        }
    }
}
