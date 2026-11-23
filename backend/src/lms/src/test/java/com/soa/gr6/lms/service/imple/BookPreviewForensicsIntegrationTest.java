package com.soa.gr6.lms.service.imple;

import com.soa.gr6.lms.domain.Book;
import com.soa.gr6.lms.domain.BookPreviewSession;
import com.soa.gr6.lms.controller.admin.AdminBookPreviewController;
import com.soa.gr6.lms.dto.BookPreviewAnalysisResponse.Status;
import com.soa.gr6.lms.dto.BookPreviewAnalysisResponse.DwtStatus;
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
                    new ClassPathResource("db/migration/V12__add_book_preview_sessions.sql"),
                    new ClassPathResource("db/migration/V14__add_preview_forensics.sql")).execute(datasource);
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
        assertThat(result.status()).isEqualTo(Status.QR_ONLY);
        assertThat(result.dwtStatus()).isEqualTo(DwtStatus.SKIPPED_QR_MATCH);
        assertThat(result.dwtChecked()).isZero();
        assertThat(result.qrTokens()).containsExactly(session.getFingerprint());
        assertThat(result.dwtTokens()).isEmpty();
        assertThat(result.session().fingerprint()).isEqualTo(session.getFingerprint());
        assertThat(result.alignment()).isNotNull();
        assertThat(result.distributions()).singleElement().satisfies(distribution ->
                assertThat(distribution.canonicalVersion()).endsWith(session.getMasterVersion()));
        assertThat(jdbc.queryForObject("SELECT verification_status FROM book_preview_leak_analysis WHERE analysis_id = ?",
                String.class, result.analysisId())).isEqualTo("QR_ONLY");
        assertThat(jdbc.queryForObject("SELECT count(*) FROM book_preview_distribution", Integer.class)).isEqualTo(1);

        var mixed = BookPreviewDwtTest.page(480, 480);
        new BookPreviewDwt(BookPreviewDwtTest.KEY).draw(mixed, session.getFingerprint(), 1);
        BookPreviewQrMarks.draw(mixed, "ff11bb99e099", 1);
        var conflicted = service.analyzeImage(new ByteArrayInputStream(BookPreviewImages.toPng(mixed)), null, null);
        assertThat(conflicted.status()).isEqualTo(Status.CONFLICT);
        assertThat(conflicted.session()).isNull();
        assertThat(conflicted.distributions()).isEmpty();

        var markedPage = ImageIO.read(new ByteArrayInputStream(distributed));
        var tile = markedPage.getSubimage(0, 0, BookPreviewDwt.TILE, BookPreviewDwt.TILE);
        var api = MockMvcBuilders.standaloneSetup(new AdminBookPreviewController(service)).build();
        api.perform(post("/api/v1/admin/book-preview-logs/analyze-image").contentType(MediaType.IMAGE_PNG)
                        .content(BookPreviewImages.toPng(tile)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("DWT_ONLY"))
                .andExpect(jsonPath("$.qrTokens").isEmpty())
                .andExpect(jsonPath("$.dwtStatus").value("CHECKED"))
                .andExpect(jsonPath("$.session.fingerprint").value(session.getFingerprint()));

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
