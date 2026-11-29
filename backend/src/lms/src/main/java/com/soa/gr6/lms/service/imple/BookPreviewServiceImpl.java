package com.soa.gr6.lms.service.imple;

import com.soa.gr6.lms.domain.Book;
import com.soa.gr6.lms.domain.BookPreviewSession;
import com.soa.gr6.lms.domain.User;
import com.soa.gr6.lms.domain.enums.BookStatus;
import com.soa.gr6.lms.dto.BookPreviewLogResponse;
import com.soa.gr6.lms.dto.BookPreviewAnalysisResponse;
import com.soa.gr6.lms.dto.BookPreviewAnalysisResponse.Status;
import com.soa.gr6.lms.dto.BookPreviewAnalysisResponse.DwtStatus;
import com.soa.gr6.lms.dto.BookPreviewAnalysisResponse.Region;
import com.soa.gr6.lms.dto.BookPreviewAnalysisResponse.Alignment;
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
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.io.IOException;
import java.io.InputStream;
import java.awt.image.BufferedImage;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.TreeSet;
import java.util.UUID;
import java.util.concurrent.Semaphore;
import java.util.regex.Pattern;

@Service
public class BookPreviewServiceImpl implements BookPreviewService {
    private static final Logger log = LoggerFactory.getLogger(BookPreviewServiceImpl.class);
    private static final String QR_CONFIG = "qr-1-percent-v2";
    private static final int SESSION_SECONDS = 180;
    private static final int LOG_RETENTION_DAYS = 30;
    private static final int LOG_PAGE_SIZE = 20;
    private static final int PAGE_CACHE_BYTES = 8 * 1024 * 1024;
    private static final Pattern FINGERPRINT = Pattern.compile("[0-9a-f]{12}");
    private static final Pattern TOKEN = Pattern.compile("[0-9a-f]{64}");
    private static final HexFormat HEX = HexFormat.of();
    private static final SecureRandom RANDOM = new SecureRandom();

    private final BookRepository books;
    private final BookPreviewSessionRepository sessions;
    private final UserRepository users;
    private final Path directory;
    private final BookPreviewForensicsStore storage;
    private final Map<String, BookPreviewSpreadSpectrum> spreadSpectrum;
    private final Mode mode;
    private final String configVersion;
    private final Semaphore analysisSlots = new Semaphore(2);
    private final LinkedHashMap<PageKey, CachedPage> pages = new LinkedHashMap<>(16, 0.75f, true);
    private int cachedBytes;

    @Autowired
    public BookPreviewServiceImpl(BookRepository books, BookPreviewSessionRepository sessions, UserRepository users,
                                  BookPreviewForensicsStore storage,
                                  @Value("${app.book-preview.directory:}") String directory,
                                  @Value("${app.book-preview.watermark-mode:}") String watermarkMode,
                                  @Value("${app.book-preview.spread-spectrum-secret:}") String spreadSecret,
                                  @Value("${app.book-preview.spread-spectrum-key-id:v5-1}") String spreadKeyId,
                                  @Value("${app.book-preview.spread-spectrum-retained-keys:}") String retainedSpreadKeys) {
        this.books = books;
        this.sessions = sessions;
        this.users = users;
        this.directory = directory.isBlank() ? null : Path.of(directory).toAbsolutePath().normalize();
        this.storage = storage;
        this.mode = watermarkMode.isBlank() ? Mode.QR_ONLY : Mode.valueOf(watermarkMode);
        var encoders = new HashMap<String, BookPreviewSpreadSpectrum>();
        for (String entry : retainedSpreadKeys.split(",")) {
            if (entry.isBlank()) continue;
            String[] fields = entry.strip().split("=", 2);
            if (fields.length != 2) throw new IllegalArgumentException("Invalid retained V5 key configuration");
            addSpreadEncoder(encoders, fields[1], fields[0]);
        }
        var active = spreadSecret.isBlank() ? null : addSpreadEncoder(encoders, spreadSecret, spreadKeyId);
        this.spreadSpectrum = Map.copyOf(encoders);
        if (mode == Mode.SPREAD_SPECTRUM_V5 && active == null) {
            throw new IllegalArgumentException("V5 requires an active spread-spectrum secret");
        }
        this.configVersion = mode == Mode.SPREAD_SPECTRUM_V5 ? active.configVersion() : QR_CONFIG;
    }

    private static BookPreviewSpreadSpectrum addSpreadEncoder(Map<String, BookPreviewSpreadSpectrum> encoders,
                                                               String secret, String keyId) {
        var encoder = new BookPreviewSpreadSpectrum(secret, keyId);
        if (encoders.putIfAbsent(encoder.configVersion(), encoder) != null) {
            throw new IllegalArgumentException("Duplicate V5 key ID");
        }
        return encoder;
    }

    BookPreviewSpreadSpectrum spreadEncoder(String config) {
        return spreadSpectrum.get(config);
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
        String masterVersion;
        try {
            masterVersion = storage.snapshotMaster(requirePdfPath(bookId));
            try (PDDocument pdf = Loader.loadPDF(storage.masterPath(masterVersion).toFile())) {
                pageCount = pdf.getNumberOfPages();
            }
        } catch (IOException | IllegalArgumentException error) {
            throw unreadablePdf(bookId, error);
        }
        if (pageCount < 1) {
            throw new ApiException(ErrorCode.PREVIEW_PDF_ERROR);
        }

        String fingerprint;
        do {
            String sessionNonce = HEX.formatHex(randomBytes(16));
            String codeInput = "lms-preview-v1|" + userId + "|" + bookId + "|" + sessionNonce;
            fingerprint = hash(codeInput.getBytes(StandardCharsets.UTF_8)).substring(0, 12);
        } while (sessions.existsById(fingerprint));
        byte[] token = randomBytes(32);
        Instant now = Instant.now();
        Instant expiresAt = now.plusSeconds(SESSION_SECONDS);
        sessions.save(new BookPreviewSession(fingerprint, hash(token), book, userId, pageCount, now, expiresAt,
                masterVersion, configVersion));
        var layout = mode == Mode.QR_ONLY ? null
                : new BookPreviewSessionResponse.DwtLayout(
                        BookPreviewSpreadSpectrum.SIZE,
                        BookPreviewImages.FOOTER_HEIGHT);
        return new BookPreviewSessionResponse(HEX.formatHex(token), pageCount, expiresAt, layout);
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
        try {
            if (session.getMasterVersion() == null) {
                byte[] png = BookPreviewImages.distribute(renderLegacy(bookId, pageNumber), session.getFingerprint(), pageNumber);
                requireUnexpired(session);
                return png;
            }
            String sessionConfig = session.getEmbeddingConfig();
            var encoder = sessionConfig == null ? null : spreadSpectrum.get(sessionConfig);
            Mode issueMode = encoder == null ? Mode.QR_ONLY : Mode.SPREAD_SPECTRUM_V5;
            if (encoder == null && !QR_CONFIG.equals(sessionConfig)) {
                throw new IOException("The preview session's watermark configuration is unavailable");
            }
            var canonical = canonicalPage(session, pageNumber);
            var cacheKey = new PageKey(session.getFingerprint(), pageNumber, canonical.id(), sessionConfig);
            byte[] cached = cachedPage(cacheKey);
            if (cached != null) {
                requireUnexpired(session);
                return cached;
            }
            var image = storage.image(canonical);
            byte[] png = encoder == null
                    ? BookPreviewImages.distribute(image, session.getFingerprint(), pageNumber)
                    : BookPreviewImages.distributeSpreadSpectrum(image, encoder, new BookPreviewSpreadSpectrum.Context(
                            bookId, session.getMasterVersion(), session.getFingerprint(), pageNumber, canonical.id()));
            requireUnexpired(session);
            storage.recordDistribution(session.getFingerprint(), pageNumber, canonical, issueMode.algorithm, sessionConfig);
            requireUnexpired(session);
            cachePage(cacheKey, new CachedPage(png, session.getExpiresAt()));
            return png;
        } catch (IOException | IllegalArgumentException error) {
            throw unreadablePdf(bookId, error);
        }
    }

    private synchronized byte[] cachedPage(PageKey key) {
        evictExpiredPages();
        var cached = pages.get(key);
        return cached == null ? null : cached.png().clone();
    }

    private synchronized void cachePage(PageKey key, CachedPage entry) {
        evictExpiredPages();
        if (entry.png().length > PAGE_CACHE_BYTES || !entry.expiresAt().isAfter(Instant.now())) return;
        var previous = pages.put(key, new CachedPage(entry.png().clone(), entry.expiresAt()));
        cachedBytes += entry.png().length - (previous == null ? 0 : previous.png().length);
        while (cachedBytes > PAGE_CACHE_BYTES) {
            cachedBytes -= pages.pollFirstEntry().getValue().png().length;
        }
    }

    @Scheduled(fixedDelay = 60_000)
    synchronized void evictExpiredPages() {
        Instant now = Instant.now();
        var entries = pages.values().iterator();
        while (entries.hasNext()) {
            var entry = entries.next();
            if (!entry.expiresAt().isAfter(now)) {
                cachedBytes -= entry.png().length;
                entries.remove();
            }
        }
    }

    @Override
    public byte[] originalPage(String fingerprint, int pageNumber) {
        var session = requireLogSession(fingerprint);
        requirePageNumber(session, pageNumber);
        try {
            if (session.getMasterVersion() == null) {
                return BookPreviewImages.toPng(renderLegacy(session.getBookId(), pageNumber));
            }
            return storage.png(canonicalPage(session, pageNumber));
        } catch (IOException | IllegalArgumentException error) {
            throw unreadablePdf(session.getBookId(), error);
        }
    }

    private BookPreviewForensicsStore.Canonical canonicalPage(BookPreviewSession session, int page) throws IOException {
        var distributed = storage.distributedPage(session.getFingerprint(), page);
        return distributed.isPresent() ? distributed.get() : storage.canonical(session, page);
    }

    private BufferedImage renderLegacy(UUID bookId, int pageNumber) throws IOException {
        try (PDDocument pdf = Loader.loadPDF(requirePdfPath(bookId).toFile())) {
            if (pageNumber > pdf.getNumberOfPages()) {
                throw new ApiException(ErrorCode.PREVIEW_PAGE_NOT_FOUND);
            }
            return BookPreviewImages.renderPage(pdf, pageNumber - 1);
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
        return findLogSession(code)
                .orElseThrow(() -> new ApiException(ErrorCode.PREVIEW_SESSION_NOT_FOUND));
    }

    @Override
    public BookPreviewLogResponse lookupImage(InputStream png) {
        var trace = BookPreviewImages.readTrace(png);
        return lookup(trace.fingerprint(), trace.pageNumbers(), trace.confidencePercent());
    }

    @Override
    public BookPreviewAnalysisResponse analyzeImage(InputStream image, String referenceFingerprint, Integer referencePage) {
        if ((referenceFingerprint == null) != (referencePage == null)) {
            throw new ApiException(ErrorCode.VALIDATION_FAILED);
        }
        if (!analysisSlots.tryAcquire()) throw new ApiException(ErrorCode.PREVIEW_ANALYSIS_BUSY);
        try {
            byte[] evidence = BookPreviewImages.readEvidence(image);
            return analyzeEvidence(evidence, referenceFingerprint, referencePage);
        } catch (IOException error) {
            log.warn("Unable to process preview evidence", error);
            throw new ApiException(ErrorCode.PREVIEW_ANALYSIS_ERROR);
        } finally {
            analysisSlots.release();
        }
    }

    private BookPreviewAnalysisResponse analyzeEvidence(byte[] evidence, String referenceFingerprint, Integer referencePage) throws IOException {
        var suspect = BookPreviewImages.readImage(evidence, true);
        var qr = BookPreviewQrMarks.scan(suspect, null, 0, 0);
        var qrRegions = new ArrayList<>(qr.regions());
        var qrTokens = new TreeSet<String>();
        qr.marks().forEach(mark -> qrTokens.add(mark.fingerprint()));

        Alignment alignment = null;
        BookPreviewSession reference = referenceFingerprint == null ? null : requireLogSession(referenceFingerprint);
        if (reference != null) {
            requirePageNumber(reference, referencePage);
            if (qrTokens.size() <= 1) {
                alignment = alignAndReadQr(suspect, reference, referencePage, qrRegions, qrTokens);
            }
        }

        var match = findMatch(qrTokens, recoveredPages(qrRegions));
        if (alignment == null && match != null && match.pages().size() == 1) {
            reference = match.session();
            alignment = alignAndReadQr(suspect, reference, match.pages().getFirst(), qrRegions, qrTokens);
        }
        Status status = qrTokens.size() > 1 ? Status.CONFLICT : qrTokens.isEmpty() ? Status.NOT_DETECTED : Status.QR_ONLY;
        BookPreviewLogResponse session = null;
        List<BookPreviewAnalysisResponse.Distribution> distributions = List.of();
        UUID canonical = null;
        if (match != null) {
            var matched = match.session();
            String name = matched.getUserId() == null ? null
                    : users.findById(matched.getUserId()).map(User::getFullName).orElse(null);
            session = toLog(matched, name, match.pages(), null);
            distributions = match.distributions();
            if (distributions.size() == 1) canonical = distributions.getFirst().canonicalImageId();
        }
        if (session == null || alignment != null && (!session.pageNumbers().contains(alignment.pageNumber())
                || !session.fingerprint().equals(reference.getFingerprint()))) {
            alignment = null;
        }
        var locatedQr = locateOriginals(qrRegions, match);
        BookPreviewAnalysisResponse.Coverage coverage = null;
        if (distributions.size() == 1) {
            var page = distributions.getFirst();
            var qrAnchors = anchors(locatedQr, page.pageNumber());
            if (!qrAnchors.isEmpty()) {
                coverage = BookPreviewCoverage.find(suspect, referenceImage(match.session(), page.pageNumber()),
                        page, qrAnchors);
            }
        }
        var result = new BookPreviewAnalysisResponse(UUID.randomUUID(), status, List.copyOf(qrTokens), List.of(),
                locatedQr, List.of(), 0, DwtStatus.NOT_CONFIGURED, session, distributions, alignment, coverage,
                null, new BookPreviewAnalysisResponse.EvidenceDiagnostics(suspect.getWidth(), suspect.getHeight()));
        storage.recordAnalysis(result, canonical, evidence);
        return result;
    }

    private static List<Region> anchors(List<Region> regions, int page) {
        return regions.stream().filter(region -> region.original() != null && region.pageNumber() == page).toList();
    }

    private static List<Region> locateOriginals(List<Region> regions, TraceMatch match) {
        if (match == null || match.distributions().isEmpty()) return List.copyOf(regions);
        var byPage = new HashMap<Integer, BookPreviewAnalysisResponse.Distribution>();
        match.distributions().forEach(distribution -> byPage.put(distribution.pageNumber(), distribution));
        return regions.stream().map(region -> {
            if (region.cell() == null || !match.session().getFingerprint().equals(region.fingerprint())) return region;
            var distribution = byPage.get(region.pageNumber());
            if (distribution == null) return region;
            var algorithm = distribution.algorithmVersion();
            if (!algorithm.startsWith(BookPreviewQrMarks.VERSION)) return region;
            var box = BookPreviewQrMarks.originalBox(distribution.width(), distribution.height(), region.cell());
            return region.withOriginal(box);
        }).toList();
    }

    private Alignment alignAndReadQr(BufferedImage suspect, BookPreviewSession reference, int page,
                                     List<Region> qrRegions, TreeSet<String> qrTokens) throws IOException {
        var original = referenceImage(reference, page);
        if (original == null) return null;
        var body = suspectBody(suspect, original);
        var alignment = BookPreviewAlignment.find(body, original, page);
        if (alignment != null && qrTokens.isEmpty()) {
            var compared = BookPreviewQrMarks.scan(body, original, alignment.x(), alignment.y());
            for (var region : compared.regions()) {
                if (!qrRegions.contains(region)) qrRegions.add(region);
            }
            compared.marks().forEach(mark -> qrTokens.add(mark.fingerprint()));
        }
        return alignment;
    }

    private TraceMatch findMatch(TreeSet<String> tokens, List<Integer> pages) {
        if (tokens.size() != 1) return null;
        var matched = findLogSession(tokens.first()).orElse(null);
        if (matched == null || pages.stream().anyMatch(page -> page > matched.getPageCount())) return null;
        var distributions = storage.distributions(matched.getFingerprint()).stream()
                .filter(distribution -> pages.contains(distribution.pageNumber())).toList();
        if (matched.getMasterVersion() != null && (pages.isEmpty() || distributions.size() != pages.size())) return null;
        return new TraceMatch(matched, pages, distributions);
    }

    private record TraceMatch(BookPreviewSession session, List<Integer> pages,
                              List<BookPreviewAnalysisResponse.Distribution> distributions) {}

    private Optional<BookPreviewSession> findLogSession(String fingerprint) {
        return sessions.findByFingerprintAndCreatedAtGreaterThanEqual(fingerprint, retentionCutoff());
    }

    private BufferedImage referenceImage(BookPreviewSession session, int page) throws IOException {
        if (page > session.getPageCount()) return null;
        var distributed = storage.distributedPage(session.getFingerprint(), page);
        if (distributed.isPresent()) return storage.image(distributed.get());
        return session.getMasterVersion() == null && pdfPath(session.getBookId()) != null
                ? renderLegacy(session.getBookId(), page) : null;
    }

    private static BufferedImage suspectBody(BufferedImage suspect, BufferedImage original) {
        if (suspect.getWidth() == original.getWidth()
                && suspect.getHeight() == original.getHeight() + BookPreviewImages.FOOTER_HEIGHT) {
            return suspect.getSubimage(0, 0, original.getWidth(), original.getHeight());
        }
        return suspect;
    }

    private static List<Integer> recoveredPages(List<Region> qr) {
        return qr.stream().map(Region::pageNumber).filter(Objects::nonNull).distinct().sorted().toList();
    }

    @Scheduled(cron = "0 30 3 * * *", zone = "Asia/Ho_Chi_Minh")
    @Transactional
    public void removeOldLogs() {
        sessions.deleteOlderThan(retentionCutoff());
    }

    @Scheduled(cron = "0 40 3 * * *", zone = "Asia/Ho_Chi_Minh")
    public void removeOldEvidence() throws IOException {
        storage.removeOldAnalyses(retentionCutoff());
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

    private Path requirePdfPath(UUID bookId) throws IOException {
        Path pdf = pdfPath(bookId);
        if (pdf == null) {
            throw new ApiException(ErrorCode.PREVIEW_UNAVAILABLE);
        }
        if (!Files.isRegularFile(pdf, LinkOption.NOFOLLOW_LINKS)) {
            throw new IOException("Preview path is not a regular file");
        }
        return pdf;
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

    static Instant retentionCutoff() {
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

    private enum Mode {
        QR_ONLY(BookPreviewQrMarks.VERSION),
        SPREAD_SPECTRUM_V5(BookPreviewQrMarks.VERSION + "+DWT_SPREAD_SPECTRUM:" + BookPreviewSpreadSpectrum.VERSION);

        private final String algorithm;

        Mode(String algorithm) {
            this.algorithm = algorithm;
        }
    }

    private record PageKey(String fingerprint, int page, UUID canonicalId, String configVersion) {}

    private record CachedPage(byte[] png, Instant expiresAt) {}
}
