package com.soa.gr6.lms.service.imple;

import com.soa.gr6.lms.domain.Book;
import com.soa.gr6.lms.domain.BookPreviewSession;
import com.soa.gr6.lms.domain.User;
import com.soa.gr6.lms.domain.enums.BookStatus;
import com.soa.gr6.lms.dto.BookPreviewLogResponse;
import com.soa.gr6.lms.dto.BookPreviewSessionResponse;
import com.soa.gr6.lms.exception.ApiException;
import com.soa.gr6.lms.exception.BookNotFoundException;
import com.soa.gr6.lms.exception.ErrorCode;
import com.soa.gr6.lms.repository.BookPreviewSessionRepository;
import com.soa.gr6.lms.repository.BookRepository;
import com.soa.gr6.lms.repository.UserRepository;
import com.soa.gr6.lms.service.BookPreviewService;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.HashMap;
import java.util.HexFormat;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.UUID;
import java.util.regex.Pattern;

@Service
public class BookPreviewServiceImpl implements BookPreviewService {
    private static final Logger log = LoggerFactory.getLogger(BookPreviewServiceImpl.class);
    private static final int SESSION_SECONDS = 180;
    private static final int LOG_RETENTION_DAYS = 30;
    private static final int LOG_PAGE_SIZE = 20;
    private static final Pattern FINGERPRINT = Pattern.compile("[0-9a-f]{12}");
    private static final Pattern TOKEN = Pattern.compile("[0-9a-f]{64}");
    private static final HexFormat HEX = HexFormat.of();
    private static final SecureRandom RANDOM = new SecureRandom();

    private final BookRepository books;
    private final BookPreviewSessionRepository sessions;
    private final UserRepository users;
    private final Path directory;

    public BookPreviewServiceImpl(BookRepository books, BookPreviewSessionRepository sessions, UserRepository users,
                                  @Value("${app.book-preview.directory:}") String directory) {
        this.books = books;
        this.sessions = sessions;
        this.users = users;
        this.directory = directory.isBlank() ? null : Path.of(directory).toAbsolutePath().normalize();
    }

    @Override
    public boolean hasPdf(UUID bookId) {
        requireActiveBook(bookId);
        return pdfPath(bookId) != null;
    }

    @Override
    @Transactional
    public BookPreviewSessionResponse start(UUID bookId, UUID userId) {
        Book book = requireActiveBook(bookId);
        int pageCount;
        try (PDDocument pdf = openPdf(bookId)) {
            pageCount = pdf.getNumberOfPages();
        } catch (IOException | IllegalArgumentException error) {
            throw unreadablePdf(bookId, error);
        }
        if (pageCount < 1) {
            throw new ApiException(ErrorCode.PREVIEW_PDF_ERROR);
        }

        String sessionNonce = HEX.formatHex(randomBytes(16));
        String codeInput = "lms-preview-v1|" + userId + "|" + bookId + "|" + sessionNonce;
        String fingerprint = hash(codeInput.getBytes(StandardCharsets.UTF_8)).substring(0, 12);
        byte[] token = randomBytes(32);
        Instant now = Instant.now();
        Instant expiresAt = now.plusSeconds(SESSION_SECONDS);
        sessions.save(new BookPreviewSession(fingerprint, hash(token), book, userId, pageCount, now, expiresAt));
        return new BookPreviewSessionResponse(HEX.formatHex(token), pageCount, expiresAt);
    }

    @Override
    public byte[] page(UUID bookId, int pageNumber, String token) {
        if (token == null || !TOKEN.matcher(token).matches()) {
            throw new ApiException(ErrorCode.FORBIDDEN);
        }
        BookPreviewSession session = sessions.findByTokenHashAndBookId(hash(HEX.parseHex(token)), bookId)
                .orElseThrow(() -> new ApiException(ErrorCode.FORBIDDEN));
        requireUnexpired(session);
        requirePageNumber(session, pageNumber);
        requireActiveBook(bookId);
        byte[] png = renderPage(bookId, pageNumber, session.getFingerprint());
        requireUnexpired(session);
        return png;
    }

    @Override
    public byte[] originalPage(String fingerprint, int pageNumber) {
        var session = requireLogSession(fingerprint);
        requirePageNumber(session, pageNumber);
        return renderPage(session.getBookId(), pageNumber, null);
    }

    private byte[] renderPage(UUID bookId, int pageNumber, String fingerprint) {
        try (PDDocument pdf = openPdf(bookId)) {
            if (pageNumber > pdf.getNumberOfPages()) {
                throw new ApiException(ErrorCode.PREVIEW_PAGE_NOT_FOUND);
            }
            return fingerprint == null ? BookPreviewImages.renderOriginal(pdf, pageNumber - 1)
                    : BookPreviewImages.render(pdf, pageNumber - 1, fingerprint);
        } catch (IOException | IllegalArgumentException error) {
            throw unreadablePdf(bookId, error);
        }
    }

    @Override
    public Page<BookPreviewLogResponse> logs(int page) {
        if (page < 0) {
            throw new ApiException(ErrorCode.VALIDATION_FAILED);
        }
        PageRequest request = PageRequest.of(page, LOG_PAGE_SIZE, Sort.by(Sort.Direction.DESC, "createdAt", "fingerprint"));
        var logPage = sessions.findByCreatedAtGreaterThanEqual(retentionCutoff(), request);
        var userIds = logPage.stream().map(BookPreviewSession::getUserId).filter(Objects::nonNull).distinct().toList();
        var readerNames = new HashMap<UUID, String>();
        if (!userIds.isEmpty()) {
            users.findAllById(userIds).forEach(user -> readerNames.put(user.getId(), user.getFullName()));
        }
        return logPage.map(session -> toLog(session, readerNames.get(session.getUserId()), List.of(), null));
    }

    @Override
    public BookPreviewLogResponse lookup(String fingerprint) {
        return lookup(fingerprint, List.of(), null);
    }

    private BookPreviewLogResponse lookup(String fingerprint, List<Integer> pageNumbers, Double confidencePercent) {
        var session = requireLogSession(fingerprint);
        if (pageNumbers.stream().anyMatch(page -> page > session.getPageCount())) {
            throw new ApiException(ErrorCode.PREVIEW_IMAGE_INVALID);
        }
        String readerName = session.getUserId() == null ? null
                : users.findById(session.getUserId()).map(User::getFullName).orElse(null);
        return toLog(session, readerName, pageNumbers, confidencePercent);
    }

    private BookPreviewSession requireLogSession(String fingerprint) {
        String code = fingerprint.strip().toLowerCase(Locale.ROOT);
        if (!FINGERPRINT.matcher(code).matches()) {
            throw new ApiException(ErrorCode.PREVIEW_CODE_INVALID);
        }
        return sessions.findByFingerprintAndCreatedAtGreaterThanEqual(code, retentionCutoff())
                .orElseThrow(() -> new ApiException(ErrorCode.PREVIEW_SESSION_NOT_FOUND));
    }

    @Override
    public BookPreviewLogResponse lookupImage(InputStream png) {
        var trace = BookPreviewImages.readTrace(png);
        return lookup(trace.fingerprint(), trace.pageNumbers(), trace.confidencePercent());
    }

    @Scheduled(cron = "0 30 3 * * *", zone = "Asia/Ho_Chi_Minh")
    @Transactional
    public void removeOldLogs() {
        sessions.deleteOlderThan(retentionCutoff());
    }

    private Book requireActiveBook(UUID bookId) {
        return books.findById(bookId)
                .filter(book -> book.getStatus() == BookStatus.ACTIVE)
                .orElseThrow(() -> new BookNotFoundException(bookId));
    }

    private Path pdfPath(UUID bookId) {
        if (directory == null) {
            return null;
        }
        Path pdf = directory.resolve(bookId + ".pdf");
        return Files.notExists(pdf, LinkOption.NOFOLLOW_LINKS) ? null : pdf;
    }

    private PDDocument openPdf(UUID bookId) throws IOException {
        Path pdf = pdfPath(bookId);
        if (pdf == null) {
            throw new ApiException(ErrorCode.PREVIEW_UNAVAILABLE);
        }
        if (!Files.isRegularFile(pdf, LinkOption.NOFOLLOW_LINKS)) {
            throw new IOException("Preview path is not a regular file");
        }
        return Loader.loadPDF(pdf.toFile());
    }

    private static ApiException unreadablePdf(UUID bookId, Exception error) {
        log.warn("Unable to read preview PDF for book {}", bookId, error);
        return new ApiException(ErrorCode.PREVIEW_PDF_ERROR);
    }

    private static void requireUnexpired(BookPreviewSession session) {
        if (!Instant.now().isBefore(session.getExpiresAt())) {
            throw new ApiException(ErrorCode.PREVIEW_EXPIRED);
        }
    }

    private static void requirePageNumber(BookPreviewSession session, int pageNumber) {
        if (pageNumber < 1 || pageNumber > session.getPageCount()) {
            throw new ApiException(ErrorCode.PREVIEW_PAGE_NOT_FOUND);
        }
    }

    private static Instant retentionCutoff() {
        return Instant.now().minus(LOG_RETENTION_DAYS, ChronoUnit.DAYS);
    }

    private static BookPreviewLogResponse toLog(BookPreviewSession session, String readerName, List<Integer> pageNumbers,
                                               Double confidencePercent) {
        return new BookPreviewLogResponse(session.getFingerprint(), session.getBookId(), session.getBookTitle(),
                session.getUserId(), readerName, session.getCreatedAt(), session.getExpiresAt(), pageNumbers, confidencePercent);
    }

    private static byte[] randomBytes(int length) {
        byte[] bytes = new byte[length];
        RANDOM.nextBytes(bytes);
        return bytes;
    }

    private static String hash(byte[] token) {
        try {
            return HEX.formatHex(MessageDigest.getInstance("SHA-256").digest(token));
        } catch (NoSuchAlgorithmException error) {
            throw new IllegalStateException("SHA-256 is required by the Java runtime", error);
        }
    }
}
