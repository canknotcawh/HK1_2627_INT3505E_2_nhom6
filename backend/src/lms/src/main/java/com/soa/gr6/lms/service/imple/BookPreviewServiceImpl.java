package com.soa.gr6.lms.service.imple;

import com.soa.gr6.lms.domain.Book;
import com.soa.gr6.lms.domain.BookPreviewSession;
import com.soa.gr6.lms.domain.BookFile;
import com.soa.gr6.lms.domain.CanaryReadingEvent;
import com.soa.gr6.lms.domain.CanaryToken;
import com.soa.gr6.lms.domain.enums.CanaryReadingEventType;
import com.soa.gr6.lms.repository.CanaryReadingEventRepository;
import com.soa.gr6.lms.domain.User;
import com.soa.gr6.lms.domain.enums.BookStatus;
import com.soa.gr6.lms.dto.BookPreviewLogResponse;
import com.soa.gr6.lms.dto.BookPreviewAnalysisResponse;
import com.soa.gr6.lms.dto.BookPreviewAnalysisResponse.Status;
import com.soa.gr6.lms.dto.BookPreviewAnalysisResponse.DwtStatus;
import com.soa.gr6.lms.dto.BookPreviewAnalysisResponse.Region;
import com.soa.gr6.lms.dto.BookPreviewAnalysisResponse.Alignment;
import com.soa.gr6.lms.dto.BookPreviewSessionResponse;
import com.soa.gr6.lms.dto.PreviewPageSelection.Selection;
import com.soa.gr6.lms.exception.ApiException;
import com.soa.gr6.lms.exception.BookNotFoundException;
import com.soa.gr6.lms.exception.ErrorCode;
import com.soa.gr6.lms.repository.BookPreviewSessionRepository;
import com.soa.gr6.lms.repository.BookRepository;
import com.soa.gr6.lms.repository.UserRepository;
import com.soa.gr6.lms.service.BookPreviewService;
import com.soa.gr6.lms.service.CanaryTokenService;
import com.soa.gr6.lms.repository.CanaryTokenRepository;
import com.soa.gr6.lms.repository.BookFileRepository;
import com.soa.gr6.lms.storage.StorageService;
import com.soa.gr6.lms.domain.enums.BookFileKind;
import com.soa.gr6.lms.domain.enums.BookFileStatus;
import com.soa.gr6.lms.domain.enums.CanaryPurpose;
import com.soa.gr6.lms.domain.enums.CanaryTokenStatus;
import com.soa.gr6.lms.domain.enums.UserStatus;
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
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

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
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.TreeSet;
import java.util.UUID;
import java.util.concurrent.Semaphore;
import java.util.regex.Pattern;

@Service
public class BookPreviewServiceImpl implements BookPreviewService {
    private static final Logger log = LoggerFactory.getLogger(BookPreviewServiceImpl.class);
    private static final String QR_CONFIG = "qr-1-percent-v2";
    private static final int SESSION_SECONDS = 900;
    private static final Set<String> SUSPICIOUS_REASONS = Set.of("right-click", "save-shortcut", "print-shortcut",
            "screenshot-key", "copy-shortcut", "select-all-shortcut", "copy");
    private static final DateTimeFormatter WATERMARK_TIME =
            DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm").withZone(ZoneId.of("Asia/Ho_Chi_Minh"));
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
    private final DevV6PreviewService v6;
    private final Semaphore analysisSlots = new Semaphore(2);
    private final LinkedHashMap<PageKey, CachedPage> pages = new LinkedHashMap<>(16, 0.75f, true);
    private final List<Object> pageLocks = java.util.stream.IntStream.range(0, 16)
            .mapToObj(index -> new Object()).toList();
    private final TransactionTemplate pageTransaction;
    private int cachedBytes;

    private CanaryTokenService canary;
    private CanaryTokenRepository canaryTokens;
    private BookFileRepository bookFiles;
    private StorageService files;
    private CanaryReadingEventRepository canaryEvents;

    @Autowired
    void configureManagedPreviews(CanaryTokenService canary, CanaryTokenRepository canaryTokens,
                                  BookFileRepository bookFiles, StorageService files, CanaryReadingEventRepository canaryEvents) {
        this.canary = canary;
        this.canaryTokens = canaryTokens;
        this.bookFiles = bookFiles;
        this.files = files;
        this.canaryEvents = canaryEvents;
    }

    @Autowired
    public BookPreviewServiceImpl(BookRepository books, BookPreviewSessionRepository sessions, UserRepository users,
                                  BookPreviewForensicsStore storage, DevV6PreviewService v6,
                                  PlatformTransactionManager transactionManager,
                                  @Value("${app.book-preview.directory:}") String directory) {
        this.books = books;
        this.sessions = sessions;
        this.users = users;
        this.directory = directory.isBlank() ? null : Path.of(directory).toAbsolutePath().normalize();
        this.storage = storage;
        this.v6 = v6;
        this.pageTransaction = new TransactionTemplate(transactionManager);
    }

    @Override
    public boolean hasPdf(UUID bookId) {
        requireActiveBook(bookId);
        return pdfPath(bookId) != null;
    }

    @Override
    @Transactional
    public BookPreviewSessionResponse start(UUID bookId, UUID userId) {
        long startedAt = System.nanoTime();
        Book book = requireActiveBook(bookId);
        var reader = userId == null ? Optional.<User>empty() : users.findById(userId);
        var managedFile = userId == null || bookFiles == null ? Optional.<BookFile>empty()
                : bookFiles.findByBookIdAndKindAndStatus(bookId, BookFileKind.PREVIEW, BookFileStatus.ACTIVE)
                        .filter(file -> reader.filter(user -> user.getStatus() == UserStatus.ACTIVE).isPresent());
        var link = managedFile.isEmpty() ? null : canary.issue(userId, bookId, CanaryPurpose.PREVIEW, null);
        int pageCount;
        String masterVersion;
        String canaryCode = null;
        try {
            var issued = link == null ? null : canaryTokens.findById(link.tokenId()).orElseThrow();
            if (issued != null) canaryCode = issued.getTokenPrefix();
            var master = resolveMaster(bookId, issued == null ? null : issued.getFile());
            masterVersion = master.sha();
            pageCount = master.pageCount();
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
        if (link != null && link.expiresAt().isBefore(expiresAt)) expiresAt = link.expiresAt();
        var session = new BookPreviewSession(fingerprint, hash(token), book, userId, pageCount, now, expiresAt,
                masterVersion, DevV6PreviewService.CONFIG);
        if (link != null) session.linkCanary(link.tokenId());
        sessions.save(session);
        sessions.flush();
        recordEvent(session, CanaryReadingEventType.OPEN, "");
        String watermarkText = link == null
                ? "%s • %s • %s".formatted(reader.map(User::getEmail).orElse("Khách"),
                        fingerprint, WATERMARK_TIME.format(now))
                : link.watermarkText();
        log.info("Created preview session in {} ms", (System.nanoTime() - startedAt) / 1_000_000);
        return new BookPreviewSessionResponse(HEX.formatHex(token), pageCount, expiresAt, null, fingerprint, canaryCode,
                watermarkText);
    }

    @Override
    @Transactional
    public String startExternal(UUID bookId, UUID userId, UUID canaryTokenId, Instant expiresAt) {
        Book book = requireActiveBook(bookId);
        String fingerprint;
        do {
            String sessionNonce = HEX.formatHex(randomBytes(16));
            String codeInput = "lms-external-preview-v1|" + userId + "|" + bookId + "|" + sessionNonce;
            fingerprint = hash(codeInput.getBytes(StandardCharsets.UTF_8)).substring(0, 12);
        } while (sessions.existsById(fingerprint));
        var session = new BookPreviewSession(fingerprint, hash(randomBytes(32)), book, userId, 1, Instant.now(),
                expiresAt);
        if (canaryTokenId != null) session.linkCanary(canaryTokenId);
        sessions.save(session);
        return fingerprint;
    }

    @Override
    @Transactional
    public void recordEvent(UUID bookId, String token, String event, String reason) {
        if (!"CLOSE".equals(event) && !"RELOAD".equals(event) && !"SUSPICIOUS".equals(event)) {
            throw new ApiException(ErrorCode.FORBIDDEN);
        }
        var session = requireSession(bookId, token);
        var eventType = CanaryReadingEventType.valueOf(event);
        if (eventType == CanaryReadingEventType.SUSPICIOUS) {
            requireUnexpired(session);
            String detail = reason == null ? "right-click" : reason;
            if (!SUSPICIOUS_REASONS.contains(detail)) throw new ApiException(ErrorCode.VALIDATION_FAILED);
            recordEvent(session, eventType, detail);
        } else {
            recordEvent(session, eventType, "");
        }
    }

    private void recordEvent(BookPreviewSession session, CanaryReadingEventType event, String reason) {
        if (storage.recordEvent(session.getFingerprint(), event.name(), reason) && session.getCanaryTokenId() != null) {
            String detail = reason.isEmpty() ? "Preview " + session.getFingerprint() : reason;
            canaryEvents.save(new CanaryReadingEvent(session.getCanaryTokenId(), event, detail, null, null, Instant.now()));
        }
    }

    private BookPreviewSession requireSession(UUID bookId, String token) {
        if (token == null || !TOKEN.matcher(token).matches()) {
            throw new ApiException(ErrorCode.FORBIDDEN);
        }
        return sessions.findByTokenHashAndBookId(hash(HEX.parseHex(token)), bookId)
                .orElseThrow(() -> new ApiException(ErrorCode.FORBIDDEN));
    }

    @Override
    public byte[] page(UUID bookId, int pageNumber, String token) {
        var session = pageTransaction.execute(status -> authorizePage(bookId, pageNumber, token));
        try {
            if (session.getMasterVersion() == null) {
                byte[] png = BookPreviewImages.distribute(renderLegacy(bookId, pageNumber), session.getFingerprint(), pageNumber);
                pageTransaction.executeWithoutResult(status -> authorizePage(bookId, pageNumber, token));
                return png;
            }
            int lockIndex = Math.floorMod(Objects.hash(session.getFingerprint(), pageNumber), pageLocks.size());
            synchronized (pageLocks.get(lockIndex)) {
                return managedPage(bookId, pageNumber, token, session);
            }
        } catch (IOException | IllegalArgumentException error) {
            throw unreadablePdf(bookId, error);
        }
    }

    private BookPreviewSession authorizePage(UUID bookId, int pageNumber, String token) {
        var session = requireSession(bookId, token);
        requireUnexpired(session);
        if (session.getCanaryTokenId() != null) {
            canaryTokens.findById(session.getCanaryTokenId())
                    .filter(linked -> linked.status(Instant.now()) == CanaryTokenStatus.ACTIVE
                            && linked.getUser().getStatus() == UserStatus.ACTIVE
                            && linked.getFile() != null
                            && linked.getFile().getStatus() == BookFileStatus.ACTIVE)
                    .orElseThrow(() -> new ApiException(ErrorCode.FORBIDDEN));
        }
        requirePageNumber(session, pageNumber);
        requireActiveBook(bookId);
        return session;
    }

    private byte[] managedPage(UUID bookId, int pageNumber, String token, BookPreviewSession session)
            throws IOException {
        requireUnexpired(session);
        String sessionConfig = session.getEmbeddingConfig();
        boolean v6Session = DevV6PreviewService.CONFIG.equals(sessionConfig);
        if (!v6Session && !QR_CONFIG.equals(sessionConfig)) throw new ApiException(ErrorCode.FORBIDDEN);
        var canonical = canonicalPage(session, pageNumber);
        var cacheKey = new PageKey(session.getFingerprint(), pageNumber, canonical.id(), sessionConfig);
        byte[] cached = cachedPage(cacheKey);
        if (cached != null) {
            pageTransaction.executeWithoutResult(status -> authorizePage(bookId, pageNumber, token));
            return cached;
        }
        byte[] png = v6Session
                ? v6.issuePage(new Selection(bookId, session.getMasterVersion(), pageNumber), canonical,
                        session.getFingerprint())
                : BookPreviewImages.distribute(storage.image(canonical), session.getFingerprint(), pageNumber,
                        BookPreviewQrMarks.Density.DENSE);
        String algorithm = v6Session ? BookPreviewQrMarks.DENSE_VERSION + "+DCT_SPREAD_SPECTRUM:V6"
                : BookPreviewQrMarks.DENSE_VERSION;
        pageTransaction.executeWithoutResult(status -> {
            authorizePage(bookId, pageNumber, token);
            storage.recordDistribution(session.getFingerprint(), pageNumber, canonical, algorithm, sessionConfig);
            requireUnexpired(session);
        });
        cachePage(cacheKey, new CachedPage(png, session.getExpiresAt()));
        return png;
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
    public Page<BookPreviewLogResponse> logs(int page, String query, Instant from, Instant to, Boolean hasCanary) {
        String keyword = query == null ? "" : query.strip().toLowerCase(Locale.ROOT).replace("%", "").replace("_", "");
        if (keyword.isEmpty() && from == null && to == null && hasCanary == null) {
            return logs(page);
        }
        if (page < 0 || keyword.length() > 100) {
            throw new ApiException(ErrorCode.VALIDATION_FAILED);
        }
        Instant cutoff = retentionCutoff();
        Instant start = from == null || from.isBefore(cutoff) ? cutoff : from;
        Instant end = to == null ? Instant.now().plus(1, ChronoUnit.DAYS) : to;
        if (end.isBefore(start)) {
            throw new ApiException(ErrorCode.VALIDATION_FAILED);
        }
        int canary = hasCanary == null ? 0 : hasCanary ? 1 : 2;
        PageRequest request = PageRequest.of(page, LOG_PAGE_SIZE, Sort.by(Sort.Direction.DESC, "createdAt", "fingerprint"));
        var result = sessions.search(start, end, canary, keyword.isEmpty() ? "" : "%" + keyword + "%", request);
        var rows = toLogs(result.getContent());
        return new org.springframework.data.domain.PageImpl<>(rows, request, result.getTotalElements());
    }

    @Override
    public List<BookPreviewLogResponse> logsByCanary(UUID tokenId) {
        return toLogs(sessions.findByCanaryTokenIdAndCreatedAtGreaterThanEqualOrderByCreatedAtDesc(tokenId,
                retentionCutoff()));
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
        if (qrTokens.isEmpty()) {
            // Ảnh chụp từ bản đọc có nền không thuần trắng (khung viewer, vùng ngoài trang): thử lại với
            // ngưỡng sắc độ theo từng nền sáng phổ biến trong ảnh.
            for (var region : BookPreviewQrMarks.scanWithChromaCompensation(suspect)) {
                qrTokens.add(region.fingerprint());
                if (!qrRegions.contains(region)) qrRegions.add(region);
            }
        }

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
            var box = BookPreviewQrMarks.originalBox(distribution.width(), distribution.height(), region.cell(), algorithm);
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

    BookPreviewForensicsStore.Master resolveMaster(UUID bookId, BookFile file) throws IOException {
        if (pdfPath(bookId) != null || file == null) {
            Path path = requirePdfPath(bookId);
            String stamp = sourceStamp(path);
            var existing = storage.legacyMaster(path, stamp);
            if (existing.isPresent()) return existing.get();
            String version = storage.snapshotMaster(path);
            var master = readMaster(version);
            if (!stamp.equals(sourceStamp(path))) throw new IOException("Preview PDF changed while reading");
            storage.rememberMaster(path, stamp, master);
            return master;
        }
        String version = file.getSha256();
        if (version == null || !Files.isRegularFile(storage.masterPath(version))) {
            try (var stream = files.open(file.getStorageKey())) {
                String actual = storage.snapshotMaster(stream);
                if (version != null && !version.equals(actual)) throw new IOException("Preview SHA-256 mismatch");
                version = actual;
            }
        }
        return file.getPageCount() == null || file.getPageCount() < 1 ? readMaster(version)
                : new BookPreviewForensicsStore.Master(version, file.getPageCount());
    }

    private static String sourceStamp(Path path) throws IOException {
        var stat = Files.readAttributes(path, java.nio.file.attribute.BasicFileAttributes.class, LinkOption.NOFOLLOW_LINKS);
        return stat.fileKey() + "|" + stat.creationTime() + "|" + stat.lastModifiedTime() + "|" + stat.size();
    }

    private BookPreviewForensicsStore.Master readMaster(String version) throws IOException {
        try (PDDocument pdf = Loader.loadPDF(storage.masterPath(version).toFile())) {
            return new BookPreviewForensicsStore.Master(version, pdf.getNumberOfPages());
        }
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

    private BookPreviewLogResponse toLog(BookPreviewSession session, String readerName, List<Integer> pageNumbers,
                                         Double confidencePercent) {
        String code = session.getCanaryTokenId() == null || canaryTokens == null ? null
                : canaryTokens.findById(session.getCanaryTokenId()).map(CanaryToken::getTokenPrefix).orElse(null);
        return toLog(session, readerName, pageNumbers, confidencePercent, code);
    }

    private static BookPreviewLogResponse toLog(BookPreviewSession session, String readerName, List<Integer> pageNumbers,
                                               Double confidencePercent, String canaryCode) {
        return new BookPreviewLogResponse(session.getFingerprint(), session.getBookId(), session.getBookTitle(),
                session.getUserId(), readerName, session.getCreatedAt(), session.getExpiresAt(), pageNumbers,
                confidencePercent, session.getCanaryTokenId(), canaryCode);
    }

    private List<BookPreviewLogResponse> toLogs(List<BookPreviewSession> sessionList) {
        var userIds = sessionList.stream().map(BookPreviewSession::getUserId).filter(Objects::nonNull).distinct().toList();
        var readerNames = new HashMap<UUID, String>();
        if (!userIds.isEmpty()) {
            users.findAllById(userIds).forEach(user -> readerNames.put(user.getId(), user.getFullName()));
        }
        var tokenIds = sessionList.stream().map(BookPreviewSession::getCanaryTokenId).filter(Objects::nonNull)
                .distinct().toList();
        var codes = new HashMap<UUID, String>();
        if (!tokenIds.isEmpty() && canaryTokens != null) {
            canaryTokens.findAllById(tokenIds).forEach(token -> codes.put(token.getId(), token.getTokenPrefix()));
        }
        return sessionList.stream().map(session -> toLog(session, readerNames.get(session.getUserId()), List.of(), null,
                codes.get(session.getCanaryTokenId()))).toList();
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

    private record PageKey(String fingerprint, int page, UUID canonicalId, String configVersion) {}

    private record CachedPage(byte[] png, Instant expiresAt) {}
}
