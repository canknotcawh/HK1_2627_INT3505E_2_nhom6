package com.soa.gr6.lms.service.imple;

import com.google.zxing.BarcodeFormat;
import com.google.zxing.EncodeHintType;
import com.google.zxing.WriterException;
import com.google.zxing.common.BitMatrix;
import com.google.zxing.qrcode.QRCodeWriter;
import com.google.zxing.qrcode.decoder.ErrorCorrectionLevel;
import com.soa.gr6.lms.domain.Book;
import com.soa.gr6.lms.domain.BookFile;
import com.soa.gr6.lms.domain.CanaryToken;
import com.soa.gr6.lms.domain.CanaryReadingEvent;
import com.soa.gr6.lms.domain.enums.BookFileKind;
import com.soa.gr6.lms.domain.enums.BookFileStatus;
import com.soa.gr6.lms.domain.enums.CanaryPurpose;
import com.soa.gr6.lms.domain.enums.UserStatus;
import com.soa.gr6.lms.dto.CanaryLinkResponse;
import com.soa.gr6.lms.repository.BookFileRepository;
import com.soa.gr6.lms.repository.CanaryReadingEventRepository;
import com.soa.gr6.lms.repository.CanaryTokenRepository;
import com.soa.gr6.lms.service.CanaryTokenService;
import com.soa.gr6.lms.storage.StorageService;
import com.soa.gr6.lms.domain.BookPreviewSession;
import com.soa.gr6.lms.domain.User;
import com.soa.gr6.lms.exception.ApiException;
import com.soa.gr6.lms.exception.ErrorCode;
import com.soa.gr6.lms.repository.BookPreviewSessionRepository;
import com.soa.gr6.lms.repository.BookRepository;
import com.soa.gr6.lms.repository.UserRepository;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.PDPageContentStream;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.transaction.PlatformTransactionManager;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;

import javax.imageio.ImageIO;
import java.awt.Color;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class BookPreviewServiceImplTest {
    @TempDir
    Path directory;

    private final UUID bookId = UUID.randomUUID();
    private final Book book = new Book(bookId, "Sách đọc thử");
    private final BookRepository books = mock(BookRepository.class);
    private final BookPreviewSessionRepository sessions = mock(BookPreviewSessionRepository.class);
    private final UserRepository users = mock(UserRepository.class);
    private final BookPreviewForensicsStore storage = mock(BookPreviewForensicsStore.class);
    private BookPreviewServiceImpl service;

    @BeforeEach
    void setUp() throws IOException {
        var v6 = mock(DevV6PreviewService.class);
        when(v6.issuePage(any(), any(), any())).thenAnswer(call -> {
            com.soa.gr6.lms.dto.PreviewPageSelection.Selection selection = call.getArgument(0);
            return BookPreviewImages.distribute(storage.image(call.getArgument(1)), call.getArgument(2), selection.pageNumber());
        });
        service = new BookPreviewServiceImpl(books, sessions, users, storage, v6, mock(PlatformTransactionManager.class), directory.toString());
        when(storage.snapshotMaster(pdfPath())).thenReturn("0".repeat(64));
        when(storage.masterPath("0".repeat(64))).thenReturn(pdfPath());
        when(storage.canonical(any(), anyInt())).thenAnswer(call -> {
            String pageNumber = String.valueOf(call.getArgument(1, Integer.class));
            UUID id = UUID.nameUUIDFromBytes((bookId + ":" + pageNumber).getBytes(StandardCharsets.US_ASCII));
            return new BookPreviewForensicsStore.Canonical(id, pageNumber);
        });
        when(storage.image(any())).thenAnswer(call -> {
            BookPreviewForensicsStore.Canonical canonical = call.getArgument(0);
            try (var pdf = Loader.loadPDF(pdfPath().toFile())) {
                return BookPreviewImages.renderPage(pdf, Integer.parseInt(canonical.path()) - 1);
            }
        });
        when(books.findById(bookId)).thenReturn(Optional.of(book));
    }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void prefersLocalPdfAndFallsBackToCanaryPdf(boolean localPdfAvailable) throws IOException {
        writePreview();
        var files = mock(BookFileRepository.class);
        var tokens = mock(CanaryTokenRepository.class);
        var canary = mock(CanaryTokenService.class);
        var fileStorage = mock(StorageService.class);
        var readingEvents = mock(CanaryReadingEventRepository.class);
        service.configureManagedPreviews(canary, tokens, files, fileStorage, readingEvents);

        var userId = UUID.randomUUID();
        var tokenId = UUID.randomUUID();
        var user = mock(User.class);
        var file = mock(BookFile.class);
        var token = mock(CanaryToken.class);
        when(users.findById(userId)).thenReturn(Optional.of(user));
        when(user.getStatus()).thenReturn(UserStatus.ACTIVE);
        when(files.findByBookIdAndKindAndStatus(bookId, BookFileKind.PREVIEW, BookFileStatus.ACTIVE))
                .thenReturn(Optional.of(file));
        var canaryExpiry = Instant.now().plusSeconds(600);
        when(canary.issue(userId, bookId, CanaryPurpose.PREVIEW, null))
                .thenReturn(new CanaryLinkResponse("/reader/files/test", canaryExpiry, "suffix", "mark", "file.pdf", tokenId));
        when(tokens.findById(tokenId)).thenReturn(Optional.of(token));
        when(token.getTokenPrefix()).thenReturn("cnr_testcode");
        if (!localPdfAvailable) {
            Path managedPdf = Files.move(pdfPath(), directory.resolve("managed.pdf"));
            when(token.getFile()).thenReturn(file);
            when(file.getStorageKey()).thenReturn("managed-preview");
            when(fileStorage.open("managed-preview")).thenAnswer(call -> Files.newInputStream(managedPdf));
            when(storage.snapshotMaster(any(java.io.InputStream.class))).thenReturn("0".repeat(64));
            when(storage.masterPath("0".repeat(64))).thenReturn(managedPdf);
        }

        var result = service.start(bookId, userId);

        if (localPdfAvailable) {
            verify(storage).snapshotMaster(pdfPath());
        } else {
            verify(storage).snapshotMaster(any(java.io.InputStream.class));
        }
        var saved = ArgumentCaptor.forClass(BookPreviewSession.class);
        verify(sessions).save(saved.capture());
        assertThat(saved.getValue().getCanaryTokenId()).isEqualTo(tokenId);
        assertThat(saved.getValue().getFingerprint()).isEqualTo(result.fingerprint());
        assertThat(result.canaryCode()).isEqualTo("cnr_testcode");
        assertThat(result.expiresAt()).isEqualTo(canaryExpiry);
        when(sessions.findByTokenHashAndBookId(saved.getValue().getTokenHash(), bookId))
                .thenReturn(Optional.of(saved.getValue()));
        when(storage.recordEvent(result.fingerprint(), "SUSPICIOUS", "save-shortcut")).thenReturn(true);
        service.recordEvent(bookId, result.token(), "SUSPICIOUS", "save-shortcut");
        var event = ArgumentCaptor.forClass(CanaryReadingEvent.class);
        verify(readingEvents).save(event.capture());
        assertThat(event.getValue().getTokenId()).isEqualTo(tokenId);
        assertThat(event.getValue().getEvent().name()).isEqualTo("SUSPICIOUS");
        assertThat(event.getValue().getDetail()).isEqualTo("save-shortcut");
        when(token.status(any())).thenReturn(com.soa.gr6.lms.domain.enums.CanaryTokenStatus.REVOKED);
        assertThatThrownBy(() -> service.page(bookId, 1, result.token())).isInstanceOf(ApiException.class);
    }

    @Test
    void rejectsPageIfSessionDisappearsWhileImageIsGenerated() throws IOException {
        writePreview();
        var result = service.start(bookId, null);
        var saved = ArgumentCaptor.forClass(BookPreviewSession.class);
        verify(sessions).save(saved.capture());
        when(sessions.findByTokenHashAndBookId(saved.getValue().getTokenHash(), bookId))
                .thenReturn(Optional.of(saved.getValue()), Optional.empty());

        assertThatThrownBy(() -> service.page(bookId, 1, result.token())).isInstanceOf(ApiException.class);
        verify(storage, times(0)).recordDistribution(any(), anyInt(), any(), any(), any());
    }

    @Test
    void rendersEveryPageWithItsSessionFingerprintAndFindsTheSameLogByImageOrCode() throws IOException {
        writePreview();
        UUID userId = UUID.randomUUID();
        var guest = service.start(bookId, null);
        var reader = service.start(bookId, userId);

        var saved = ArgumentCaptor.forClass(BookPreviewSession.class);
        verify(sessions, times(2)).save(saved.capture());
        var guestLog = saved.getAllValues().get(0);
        var readerLog = saved.getAllValues().get(1);

        assertThat(guestLog.getUserId()).isNull();
        assertThat(readerLog.getUserId()).isEqualTo(userId);
        assertThat(guest.token()).isNotEqualTo(reader.token());
        assertThat(guestLog.getFingerprint()).matches("[0-9a-f]{12}").isNotEqualTo(readerLog.getFingerprint());
        assertThat(readerLog.getTokenHash()).isNotEqualTo(reader.token());
        assertThat(reader.pageCount()).isEqualTo(2);
        assertThat(reader.fingerprint()).isEqualTo(readerLog.getFingerprint());
        verify(storage).recordEvent(reader.fingerprint(), "OPEN", "");
        assertThat(reader.dwtLayout()).isNull();
        assertThat(readerLog.getEmbeddingConfig()).isEqualTo(DevV6PreviewService.CONFIG);
        assertThat(reader.expiresAt()).isEqualTo(readerLog.getCreatedAt().plusSeconds(900));

        when(sessions.findByTokenHashAndBookId(eq(readerLog.getTokenHash()), eq(bookId)))
                .thenReturn(Optional.of(readerLog));
        when(sessions.findByFingerprintAndCreatedAtGreaterThanEqual(eq(readerLog.getFingerprint()), any()))
                .thenReturn(Optional.of(readerLog));
        when(users.findById(userId)).thenReturn(Optional.of(new User("reader", "reader@example.test", "Nguyễn An")));

        service.recordEvent(bookId, reader.token(), "RELOAD", null);
        service.recordEvent(bookId, reader.token(), "CLOSE", null);
        verify(storage).recordEvent(reader.fingerprint(), "RELOAD", "");
        verify(storage).recordEvent(reader.fingerprint(), "CLOSE", "");

        var byCode = service.lookup(readerLog.getFingerprint().toUpperCase(Locale.ROOT));
        assertThat(byCode.bookId()).isEqualTo(bookId);
        assertThat(byCode.userId()).isEqualTo(userId);
        assertThat(byCode.readerName()).isEqualTo("Nguyễn An");
        assertThat(byCode.pageNumbers()).isEmpty();
        assertThat(byCode.confidencePercent()).isNull();
        for (int page = 1; page <= reader.pageCount(); page++) {
            byte[] png = service.page(bookId, page, reader.token());
            var image = ImageIO.read(new ByteArrayInputStream(png));
            assertThat(image.getHeight()).isBetween(1633, 1634);
            int[] footer = image.getRGB(0, image.getHeight() - 30, image.getWidth(), 30, null, 0, image.getWidth());
            assertThat(footer).contains(Color.WHITE.getRGB(), 0xffa3a3a3);
            var byImage = service.lookupImage(new ByteArrayInputStream(png));
            assertThat(byImage).usingRecursiveComparison().ignoringFields("pageNumbers", "confidencePercent").isEqualTo(byCode);
            assertThat(byImage.pageNumbers()).containsExactly(page);
            assertThat(byImage.confidencePercent()).isBetween(0.0, 100.0);
        }

        var first = markedPage(readerLog.getFingerprint(), 1);
        var second = markedPage(readerLog.getFingerprint(), 2);
        assertThat(service.lookupImage(combinePages(second, first)).pageNumbers()).containsExactly(1, 2);
        assertThat(service.lookupImage(combinePages(markedPage(readerLog.getFingerprint(), null),
                markedPage(readerLog.getFingerprint(), null))))
                .usingRecursiveComparison().ignoringFields("confidencePercent").isEqualTo(byCode);
        var outOfRangeImage = combinePages(first, markedPage(readerLog.getFingerprint(), 3));
        assertError(() -> service.lookupImage(outOfRangeImage), ErrorCode.PREVIEW_IMAGE_INVALID);
    }

    @Test
    void cachesVerifiedImagesBySessionEvenWhenTheyShareACanonicalPage() throws Exception {
        writePreview();
        var first = service.start(bookId, null);
        var second = service.start(bookId, UUID.randomUUID());
        var saved = ArgumentCaptor.forClass(BookPreviewSession.class);
        verify(sessions, times(2)).save(saved.capture());
        var firstSession = saved.getAllValues().getFirst();
        var secondSession = saved.getAllValues().getLast();
        when(sessions.findByTokenHashAndBookId(firstSession.getTokenHash(), bookId)).thenReturn(Optional.of(firstSession));
        when(sessions.findByTokenHashAndBookId(secondSession.getTokenHash(), bookId)).thenReturn(Optional.of(secondSession));
        byte[] firstPage = service.page(bookId, 1, first.token());
        byte[] secondPage = service.page(bookId, 1, second.token());
        assertThat(service.page(bookId, 1, first.token())).isEqualTo(firstPage);
        assertThat(service.page(bookId, 1, second.token())).isEqualTo(secondPage);
        assertThat(BookPreviewImages.readTrace(new ByteArrayInputStream(firstPage)).fingerprint()).isEqualTo(firstSession.getFingerprint());
        assertThat(BookPreviewImages.readTrace(new ByteArrayInputStream(secondPage)).fingerprint()).isEqualTo(secondSession.getFingerprint());
        verify(storage, times(2)).image(any());
    }

    @Test
    void calculatesConfidenceFromQrErrorsActuallyCorrected() throws WriterException {
        var matrix = new QRCodeWriter().encode("LMS:123ABC123ABC:19", BarcodeFormat.QR_CODE, 1, 1,
                Map.of(EncodeHintType.ERROR_CORRECTION, ErrorCorrectionLevel.M));
        assertThat(BookPreviewQrMarks.read(qrImage(matrix))).singleElement().satisfies(mark -> {
            assertThat(mark.pageNumber()).isEqualTo(19);
            assertThat(mark.confidencePercent()).isEqualTo(100.0);
        });

        int lastDataModule = matrix.getWidth() - 5;
        matrix.flip(lastDataModule, lastDataModule);
        assertThat(BookPreviewQrMarks.read(qrImage(matrix))).singleElement().satisfies(mark -> {
            assertThat(mark.fingerprint()).isEqualTo("123abc123abc");
            assertThat(mark.confidencePercent()).isEqualTo(80.0);
        });
    }

    private static BufferedImage qrImage(BitMatrix matrix) {
        int size = matrix.getWidth() * 8;
        var image = new BufferedImage(size, size, BufferedImage.TYPE_INT_RGB);
        for (int y = 0; y < size; y++) {
            for (int x = 0; x < size; x++) {
                image.setRGB(x, y, matrix.get(x / 8, y / 8) ? 0xfcffff : 0xfffffc);
            }
        }
        return image;
    }

    @Test
    void rendersTheUnmarkedOriginalPageForAnExpiredReadingSession() throws IOException {
        writePreview();
        Instant now = Instant.now();
        var session = new BookPreviewSession("a".repeat(12), "0".repeat(64), book, null,
                2, now.minusSeconds(240), now.minusSeconds(60));
        when(sessions.findByFingerprintAndCreatedAtGreaterThanEqual(eq(session.getFingerprint()), any()))
                .thenReturn(Optional.of(session));

        var original = ImageIO.read(new ByteArrayInputStream(service.originalPage(session.getFingerprint(), 2)));
        assertThat(original.getHeight()).isBetween(1599, 1600);
        assertThat(BookPreviewQrMarks.read(original)).isEmpty();
        assertError(() -> service.originalPage(session.getFingerprint(), 3), ErrorCode.PREVIEW_PAGE_NOT_FOUND);
        assertError(() -> service.originalPage("b".repeat(12), 1), ErrorCode.PREVIEW_SESSION_NOT_FOUND);
    }

    @Test
    void tracesACroppedPageThroughTheTiledMark() throws IOException {
        writePreview();
        var started = service.start(bookId, null);
        var saved = ArgumentCaptor.forClass(BookPreviewSession.class);
        verify(sessions).save(saved.capture());
        var session = saved.getValue();
        when(sessions.findByTokenHashAndBookId(session.getTokenHash(), bookId)).thenReturn(Optional.of(session));
        when(sessions.findByFingerprintAndCreatedAtGreaterThanEqual(eq(session.getFingerprint()), any()))
                .thenReturn(Optional.of(session));

        var page = ImageIO.read(new ByteArrayInputStream(service.page(bookId, 1, started.token())));
        var crop = page.getSubimage(page.getWidth() / 3, page.getHeight() / 3,
                page.getWidth() / 2, page.getHeight() / 2);
        var cropped = new ByteArrayOutputStream();
        ImageIO.write(crop, "png", cropped);

        assertThat(service.lookupImage(new ByteArrayInputStream(cropped.toByteArray())).fingerprint())
                .isEqualTo(session.getFingerprint());

        int screenshotWidth = 490;
        int screenshotHeight = page.getHeight() * screenshotWidth / page.getWidth();
        var screenshot = new BufferedImage(screenshotWidth, screenshotHeight, BufferedImage.TYPE_INT_RGB);
        var graphics = screenshot.createGraphics();
        graphics.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
        graphics.drawImage(page, 0, 0, screenshotWidth, screenshotHeight, null);
        graphics.dispose();

        var screenshotCrop = screenshot.getSubimage(65, 100, 360, 390);
        var screenshotPng = new ByteArrayOutputStream();
        ImageIO.write(screenshotCrop, "png", screenshotPng);
        var traced = service.lookupImage(new ByteArrayInputStream(screenshotPng.toByteArray()));
        assertThat(traced.fingerprint()).isEqualTo(session.getFingerprint());
        assertThat(traced.pageNumbers()).containsExactly(1);
    }

    @Test
    void rejectsAnImageContainingTwoDifferentSessionCodes() throws IOException {
        var first = markedPage("123abc123abc", 1);
        var second = markedPage("987fed987fed", 2);

        var mixedImage = combinePages(first, second);
        assertError(() -> service.lookupImage(mixedImage), ErrorCode.PREVIEW_IMAGE_AMBIGUOUS);
    }

    private static BufferedImage markedPage(String fingerprint, Integer page) throws IOException {
        var image = new BufferedImage(360, 360, BufferedImage.TYPE_INT_RGB);
        BookPreviewQrMarks.draw(image, fingerprint, page);
        return image;
    }

    private static ByteArrayInputStream combinePages(BufferedImage first, BufferedImage second) throws IOException {
        var combined = new BufferedImage(first.getWidth() + second.getWidth(), first.getHeight(), BufferedImage.TYPE_INT_RGB);
        var graphics = combined.createGraphics();
        graphics.drawImage(first, 0, 0, null);
        graphics.drawImage(second, first.getWidth(), 0, null);
        graphics.dispose();
        var png = new ByteArrayOutputStream();
        ImageIO.write(combined, "png", png);

        return new ByteArrayInputStream(png.toByteArray());
    }

    @Test
    void doesNotReadAMarkOutOfACleanPage() throws IOException {
        var clean = new BufferedImage(1200, 1600, BufferedImage.TYPE_INT_RGB);
        var graphics = clean.createGraphics();
        graphics.setColor(Color.WHITE);
        graphics.fillRect(0, 0, 1200, 1600);
        graphics.setColor(Color.DARK_GRAY);
        for (int line = 0; line < 40; line++) {
            graphics.fillRect(80, 60 + line * 35, 900 - line * 7, 9);
        }
        graphics.dispose();
        var png = new ByteArrayOutputStream();
        ImageIO.write(clean, "png", png);

        assertError(() -> service.lookupImage(new ByteArrayInputStream(png.toByteArray())),
                ErrorCode.PREVIEW_IMAGE_INVALID);
    }

    @Test
    void enforcesTokenBookPageAndExpiry() throws IOException {
        writePreview();
        var started = service.start(bookId, null);
        var saved = ArgumentCaptor.forClass(BookPreviewSession.class);
        verify(sessions).save(saved.capture());
        var valid = saved.getValue();
        when(sessions.findByTokenHashAndBookId(valid.getTokenHash(), bookId)).thenReturn(Optional.of(valid));

        assertError(() -> service.page(bookId, 1, null), ErrorCode.FORBIDDEN);
        assertError(() -> service.page(bookId, 1, "0".repeat(64)), ErrorCode.FORBIDDEN);
        assertError(() -> service.page(UUID.randomUUID(), 1, started.token()), ErrorCode.FORBIDDEN);
        assertError(() -> service.page(bookId, 0, started.token()), ErrorCode.PREVIEW_PAGE_NOT_FOUND);
        assertError(() -> service.page(bookId, 3, started.token()), ErrorCode.PREVIEW_PAGE_NOT_FOUND);

        var expired = new BookPreviewSession(valid.getFingerprint(), valid.getTokenHash(), book, null,
                2, Instant.now().minusSeconds(180), Instant.now());
        when(sessions.findByTokenHashAndBookId(valid.getTokenHash(), bookId)).thenReturn(Optional.of(expired));
        assertError(() -> service.page(bookId, 1, started.token()), ErrorCode.PREVIEW_EXPIRED);
    }

    @Test
    void distinguishesMissingPdfFromBrokenFile() throws IOException {
        assertThat(service.hasPdf(bookId)).isFalse();
        assertError(() -> service.start(bookId, null), ErrorCode.PREVIEW_UNAVAILABLE);
        Files.writeString(pdfPath(), "Invalid PDF");
        assertThat(service.hasPdf(bookId)).isTrue();
        assertError(() -> service.start(bookId, null), ErrorCode.PREVIEW_PDF_ERROR);
    }

    @Test
    void rejectsMissingFingerprintUnknownCodeAndOversizedImage() throws IOException {
        var plain = new ByteArrayOutputStream();
        ImageIO.write(new BufferedImage(40, 40, BufferedImage.TYPE_INT_RGB), "png", plain);
        assertError(() -> service.lookupImage(new ByteArrayInputStream(plain.toByteArray())), ErrorCode.PREVIEW_IMAGE_INVALID);
        assertError(() -> service.lookupImage(new ByteArrayInputStream(new byte[10_000_001])), ErrorCode.PREVIEW_IMAGE_TOO_LARGE);
        assertError(() -> service.lookup("missing"), ErrorCode.PREVIEW_CODE_INVALID);
        assertError(() -> service.lookup("0".repeat(12)), ErrorCode.PREVIEW_SESSION_NOT_FOUND);
    }

    @Test
    void rejectsPngWithTooManyPixelsEvenWhenItsFileIsSmall() throws IOException {
        var oversized = new ByteArrayOutputStream();
        ImageIO.write(new BufferedImage(4000, 3001, BufferedImage.TYPE_BYTE_GRAY), "png", oversized);
        assertThat(oversized.size()).isLessThan(10_000_000);
        assertError(() -> service.lookupImage(new ByteArrayInputStream(oversized.toByteArray())), ErrorCode.PREVIEW_IMAGE_TOO_LARGE);
    }

    @Test
    void listsExpiredReadingSessionsWithStableNewestFirstPagination() {
        Instant now = Instant.now();
        UUID readerId = UUID.randomUUID();
        UUID deletedReaderId = UUID.randomUUID();
        User reader = mock(User.class);
        when(reader.getId()).thenReturn(readerId);
        when(reader.getFullName()).thenReturn("Nguyễn An");
        var named = new BookPreviewSession("3".repeat(12), "1".repeat(64), book, readerId,
                1, now.minusSeconds(180), now);
        var deleted = new BookPreviewSession("2".repeat(12), "2".repeat(64), book, deletedReaderId,
                1, now.minusSeconds(180), now);
        var guest = new BookPreviewSession("1".repeat(12), "0".repeat(64), book, null,
                1, now.minusSeconds(180), now);
        var request = PageRequest.of(1, 20, Sort.by(Sort.Direction.DESC, "createdAt", "fingerprint"));
        when(sessions.findByCreatedAtGreaterThanEqual(any(), eq(request)))
                .thenReturn(new PageImpl<>(List.of(named, deleted, guest), request, 23));
        when(users.findAllById(List.of(readerId, deletedReaderId))).thenReturn(List.of(reader));

        var result = service.logs(1);
        assertThat(result.getTotalPages()).isEqualTo(2);
        assertThat(result.getContent()).allSatisfy(row -> assertThat(row.expiresAt()).isEqualTo(now));
        assertThat(result.getContent()).extracting(row -> row.readerName()).containsExactly("Nguyễn An", null, null);
    }

    private void writePreview() throws IOException {
        try (var pdf = new PDDocument()) {
            for (int page = 0; page < 2; page++) {
                var sheet = new PDPage();
                pdf.addPage(sheet);
                try (var content = new PDPageContentStream(pdf, sheet)) {
                    content.setNonStrokingColor(Color.DARK_GRAY);
                    for (int line = 0; line < 20; line++) {
                        content.addRect(60, 700 - line * 30, 480, 10);
                        content.fill();
                    }
                }
            }
            pdf.save(pdfPath().toFile());
        }
    }

    private Path pdfPath() {
        return directory.resolve(bookId + ".pdf");
    }

    private static void assertError(Runnable request, ErrorCode code) {
        assertThatThrownBy(request::run).isInstanceOfSatisfying(ApiException.class,
                error -> assertThat(error.getErrorCode()).isEqualTo(code));
    }
}
