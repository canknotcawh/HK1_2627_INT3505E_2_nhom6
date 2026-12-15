package com.soa.gr6.lms.controller;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.doNothing;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.web.PageableHandlerMethodArgumentResolver;
import org.springframework.http.MediaType;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.method.annotation.AuthenticationPrincipalArgumentResolver;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import com.soa.gr6.lms.controller.publicapi.PublicBookController;
import com.soa.gr6.lms.controller.publicapi.PublicBookPreviewController;
import com.soa.gr6.lms.controller.admin.AdminBookController;
import com.soa.gr6.lms.controller.admin.AdminBookPreviewController;
import com.soa.gr6.lms.controller.admin.AdminLoanController;
import com.soa.gr6.lms.controller.admin.AdminUserController;
import com.soa.gr6.lms.controller.identity.AuthController;
import com.soa.gr6.lms.controller.identity.UserController;
import com.soa.gr6.lms.domain.enums.UserRole;
import com.soa.gr6.lms.domain.enums.UserStatus;
import com.soa.gr6.lms.dto.AdminUserResponse;
import com.soa.gr6.lms.dto.AuthResponse;
import com.soa.gr6.lms.dto.AccessTokenResponse;
import com.soa.gr6.lms.dto.BookResponse;
import com.soa.gr6.lms.dto.BookPreviewLogResponse;
import com.soa.gr6.lms.dto.BookPreviewAnalysisResponse;
import com.soa.gr6.lms.dto.BookPreviewSessionResponse;
import com.soa.gr6.lms.dto.LoanResponse;
import com.soa.gr6.lms.dto.UserResponse;
import com.soa.gr6.lms.exception.BookNotFoundException;
import com.soa.gr6.lms.exception.BookUnavailableException;
import com.soa.gr6.lms.exception.ApiException;
import com.soa.gr6.lms.exception.DuplicateResourceException;
import com.soa.gr6.lms.exception.ErrorCode;
import com.soa.gr6.lms.exception.GlobalExceptionHandler;
import com.soa.gr6.lms.exception.LoanNotFoundException;
import com.soa.gr6.lms.exception.UserSuspendedException;
import com.soa.gr6.lms.security.AuthenticatedUser;
import com.soa.gr6.lms.service.AdminUserService;
import com.soa.gr6.lms.service.BookService;
import com.soa.gr6.lms.service.BookPreviewService;
import com.soa.gr6.lms.service.LoanService;
import com.soa.gr6.lms.service.identity.AuthService;
import com.soa.gr6.lms.service.identity.UserService;
import com.soa.gr6.lms.service.identity.PasswordManagementService;

class ControllersWebTest {
    private final BookService bookService = mock(BookService.class);
    private final BookPreviewService previewService = mock(BookPreviewService.class);
    private final LoanService loanService = mock(LoanService.class);
    private final AdminUserService adminUserService = mock(AdminUserService.class);
    private final UserService userService = mock(UserService.class);
    private final AuthService authService = mock(AuthService.class);
    private final PasswordManagementService passwordManagementService = mock(PasswordManagementService.class);

    private final UUID userId = UUID.randomUUID();
    private final UUID bookId = UUID.randomUUID();
    private final UUID loanId = UUID.randomUUID();

    private MockMvc mvc;

    @BeforeEach
    void setUp() {
        SecurityContextHolder.getContext().setAuthentication(UsernamePasswordAuthenticationToken.authenticated(
                new AuthenticatedUser(userId, "a@b.com", UserRole.USER), "n/a", List.of()));
        mvc = MockMvcBuilders.standaloneSetup(
                        new PublicBookController(bookService),
                        new PublicBookPreviewController(previewService),
                        new AdminBookPreviewController(previewService,
                                mock(com.soa.gr6.lms.service.imple.DevV6PreviewService.class)),
                        new AdminBookController(bookService),
                        new AdminLoanController(loanService),
                        new AdminUserController(adminUserService),
                        new UserController(userService, loanService, passwordManagementService),
                        new AuthController(authService, passwordManagementService))
                .setControllerAdvice(new GlobalExceptionHandler())
                .setCustomArgumentResolvers(
                        new PageableHandlerMethodArgumentResolver(), new AuthenticationPrincipalArgumentResolver())
                .build();
    }

    @AfterEach
    void clear() {
        SecurityContextHolder.clearContext();
    }

    @SafeVarargs
    private static <T> PageImpl<T> paged(T... items) {
        return new PageImpl<>(List.of(items), PageRequest.of(0, 20), items.length);
    }

    private BookResponse book() {
        return new BookResponse(bookId, null, "Clean Code", null, null, "en", 2008, 464, null,
                3, 3, "ACTIVE", Instant.now(), Instant.now());
    }

    private LoanResponse loan(UUID owner) {
        return new LoanResponse(loanId, bookId, "Clean Code", owner, "a@b.com", "A", Instant.now(),
                Instant.now().plusSeconds(60), null, "ACTIVE", 0);
    }

    private LoanResponse lostLoan(UUID owner) {
        return new LoanResponse(loanId, bookId, "Clean Code", owner, "a@b.com", "A", Instant.now(),
                Instant.now().plusSeconds(60), null, "LOST", 0);
    }

    private AdminUserResponse adminUser() {
        return new AdminUserResponse(
                userId, "a@b.com", "A", UserRole.USER, UserStatus.ACTIVE,
                Instant.now(), Instant.now(), null, false, true);
    }

    private static final String BOOK_JSON = "{\"title\":\"Clean Code\",\"totalCopies\":3}";

    // ---- public catalogue ----

    @Test
    void publicSearchAndDetail() throws Exception {
        when(bookService.searchBooks(eq("clean"), isNull(), isNull(), any())).thenReturn(paged(book()));
        when(bookService.getBook(bookId)).thenReturn(book());

        mvc.perform(get("/api/v1/public/books").param("q", "clean"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[0].title").value("Clean Code"));
        mvc.perform(get("/api/v1/public/books/{id}", bookId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.availableCopies").value(3));
    }

    @Test
    void previewSessionsRequireLoginAndBindSignedInReadersToTheirAccount() throws Exception {
        var session = new BookPreviewSessionResponse("opaque-token", 2, Instant.now().plusSeconds(180),
                new BookPreviewSessionResponse.DwtLayout(128, 34));
        when(previewService.hasPdf(bookId)).thenReturn(true);
        when(previewService.start(bookId, userId)).thenReturn(session);
        when(previewService.page(bookId, 1, session.token())).thenReturn(new byte[]{1, 2, 3});
        var base = "/api/v1/public/books/" + bookId + "/preview";

        mvc.perform(get(base + "/source")).andExpect(status().isOk()).andExpect(jsonPath("$.hasPdf").value(true));
        mvc.perform(post(base + "/sessions")).andExpect(status().isCreated())
                .andExpect(header().string("Cache-Control", "no-store")).andExpect(jsonPath("$.pageCount").value(2))
                .andExpect(jsonPath("$.dwtLayout.blockSize").value(128))
                .andExpect(jsonPath("$.dwtLayout.footerHeight").value(34));
        verify(previewService).start(bookId, userId);
        SecurityContextHolder.clearContext();
        // Đọc thử yêu cầu đăng nhập: khách không tạo được phiên và service không bao giờ được gọi.
        mvc.perform(post(base + "/sessions")).andExpect(status().isUnauthorized());
        verify(previewService, never()).start(bookId, null);
        mvc.perform(get(base + "/pages/1").header("X-Preview-Token", session.token()))
                .andExpect(status().isOk()).andExpect(content().contentType(MediaType.IMAGE_PNG))
                .andExpect(header().string("Cache-Control", "no-store"));
    }

    @Test
    void adminTraceEndpointsAcceptCodesAndRawPngAndReturnTheSameLogShape() throws Exception {
        var log = new BookPreviewLogResponse("a".repeat(12), bookId, "Preview book", UUID.randomUUID(),
                "Nguyễn An", Instant.now(), Instant.now(), List.of(), null);
        var imageMatch = new BookPreviewLogResponse(log.fingerprint(), log.bookId(), log.bookTitle(), log.userId(),
                log.readerName(), log.createdAt(), log.expiresAt(), List.of(27), 80.0);
        when(previewService.logs(0, null, null, null, null)).thenReturn(paged(log));
        when(previewService.lookup(log.fingerprint())).thenReturn(log);
        when(previewService.lookupImage(any())).thenReturn(imageMatch);
        when(previewService.analyzeImage(any(), eq(null), eq(null))).thenReturn(new BookPreviewAnalysisResponse(
                UUID.randomUUID(), BookPreviewAnalysisResponse.Status.QR_ONLY, List.of(log.fingerprint()),
                List.of(), List.of(), List.of(), 1, BookPreviewAnalysisResponse.DwtStatus.CHECKED,
                imageMatch, List.of(), null, null));
        byte[] original = {1, 2, 3};
        when(previewService.originalPage(log.fingerprint(), 27)).thenReturn(original);
        var base = "/api/v1/admin/preview-sessions";

        mvc.perform(get(base)).andExpect(status().isOk()).andExpect(jsonPath("$.page.size").value(20))
                .andExpect(jsonPath("$.content[0].fingerprint").value(log.fingerprint()))
                .andExpect(jsonPath("$.content[0].readerName").value(log.readerName()));
        mvc.perform(get(base + "/{fingerprint}", log.fingerprint()))
                .andExpect(status().isOk()).andExpect(jsonPath("$.bookId").value(bookId.toString()))
                .andExpect(jsonPath("$.readerName").value(log.readerName()));
        mvc.perform(post("/api/v1/admin/preview-session-matches").contentType(MediaType.IMAGE_PNG).content(new byte[]{1, 2, 3}))
                .andExpect(status().isOk()).andExpect(jsonPath("$.bookId").value(bookId.toString()))
                .andExpect(jsonPath("$.readerName").value(log.readerName()))
                .andExpect(jsonPath("$.pageNumbers[0]").value(27))
                .andExpect(jsonPath("$.confidencePercent").value(80.0));
        mvc.perform(post("/api/v1/admin/image-analyses").contentType(MediaType.IMAGE_JPEG).content(new byte[]{1, 2, 3}))
                .andExpect(status().isOk()).andExpect(header().string("Cache-Control", "no-store"))
                .andExpect(jsonPath("$.status").value("QR_ONLY"))
                .andExpect(jsonPath("$.qrTokens[0]").value(log.fingerprint()))
                .andExpect(jsonPath("$.dwtStatus").value("CHECKED"));
        mvc.perform(get(base + "/{fingerprint}/pages/{page}", log.fingerprint(), 27))
                .andExpect(status().isOk()).andExpect(content().contentType(MediaType.IMAGE_PNG))
                .andExpect(header().string("Cache-Control", "no-store")).andExpect(content().bytes(original));
    }

    @Test
    void unknownBookIsNotFound() throws Exception {
        when(bookService.getBook(bookId)).thenThrow(new BookNotFoundException(bookId));
        mvc.perform(get("/api/v1/public/books/{id}", bookId))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("BOOK_NOT_FOUND"));
    }

    // ---- admin books ----

    @Test
    void adminBookCrud() throws Exception {
        when(bookService.createBook(any())).thenReturn(book());
        when(bookService.updateBook(eq(bookId), any())).thenReturn(book());
        when(bookService.updateCopyCounts(bookId, 5, 4)).thenReturn(book());
        when(bookService.retireBook(bookId)).thenReturn(book());
        when(bookService.activateBook(bookId)).thenReturn(book());

        mvc.perform(post("/api/v1/admin/books").contentType(MediaType.APPLICATION_JSON).content(BOOK_JSON))
                .andExpect(status().isCreated());
        mvc.perform(put("/api/v1/admin/books/{id}", bookId).contentType(MediaType.APPLICATION_JSON).content(BOOK_JSON))
                .andExpect(status().isOk());
        mvc.perform(patch("/api/v1/admin/books/{id}/copies", bookId).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"totalCopies\":5,\"availableCopies\":4}"))
                .andExpect(status().isOk());
        mvc.perform(patch("/api/v1/admin/books/{id}", bookId).contentType(MediaType.APPLICATION_JSON).content("{\"status\":\"RETIRED\"}"))
                .andExpect(status().isOk());
        mvc.perform(patch("/api/v1/admin/books/{id}", bookId).contentType(MediaType.APPLICATION_JSON).content("{\"status\":\"ACTIVE\"}"))
                .andExpect(status().isOk());
        verify(bookService).retireBook(bookId);
        verify(bookService).activateBook(bookId);
        mvc.perform(patch("/api/v1/admin/books/{id}", bookId).contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isBadRequest());
    }

    @Test
    void invalidBookPayloadIsRejectedWithFieldErrors() throws Exception {
        mvc.perform(post("/api/v1/admin/books").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"title\":\" \",\"totalCopies\":-1}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"))
                .andExpect(jsonPath("$.fieldErrors.title").exists())
                .andExpect(jsonPath("$.fieldErrors.totalCopies").exists());
    }

    @Test
    void malformedJsonIsBadRequest() throws Exception {
        mvc.perform(post("/api/v1/admin/books").contentType(MediaType.APPLICATION_JSON).content("{nope"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));
    }

    @Test
    void duplicateIsbnIsConflict() throws Exception {
        when(bookService.createBook(any()))
                .thenThrow(new DuplicateResourceException("ISBN13_ALREADY_EXISTS", "dup"));
        mvc.perform(post("/api/v1/admin/books").contentType(MediaType.APPLICATION_JSON).content(BOOK_JSON))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("ISBN13_ALREADY_EXISTS"));
    }

    // ---- admin loans ----

    @Test
    void adminLoanOperations() throws Exception {
        when(loanService.getLoan(loanId)).thenReturn(loan(userId));
        when(loanService.listUserLoans(eq(userId), any(), any())).thenReturn(paged(loan(userId)));
        when(loanService.listLoans(any(), any())).thenReturn(paged(loan(userId)));
        when(loanService.returnBook(loanId)).thenReturn(loan(userId));
        when(loanService.rejectReturnRequest(loanId)).thenReturn(loan(userId));
        when(loanService.markLost(loanId)).thenReturn(loan(userId));
        when(loanService.recoverLostLoan(loanId)).thenReturn(loan(userId));
        when(loanService.markOverdueLoans()).thenReturn(2);

        mvc.perform(get("/api/v1/admin/loans").param("status", "PENDING_RETURN"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[0].bookTitle").value("Clean Code"));
        mvc.perform(get("/api/v1/admin/loans/{id}", loanId)).andExpect(status().isOk());
        mvc.perform(get("/api/v1/admin/users/{id}/loans", userId).param("status", "ACTIVE"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[0].bookTitle").value("Clean Code"));
        mvc.perform(patch("/api/v1/admin/loans/{id}", loanId).contentType(MediaType.APPLICATION_JSON).content("{\"status\":\"RETURNED\"}"))
                .andExpect(status().isOk());
        verify(loanService).returnBook(loanId);
        mvc.perform(delete("/api/v1/admin/loans/{id}/return-request", loanId)).andExpect(status().isOk());
        verify(loanService).rejectReturnRequest(loanId);
        mvc.perform(patch("/api/v1/admin/loans/{id}", loanId).contentType(MediaType.APPLICATION_JSON).content("{\"status\":\"LOST\"}"))
                .andExpect(status().isOk());
        verify(loanService).markLost(loanId);
        when(loanService.getLoan(loanId)).thenReturn(lostLoan(userId));
        mvc.perform(patch("/api/v1/admin/loans/{id}", loanId).contentType(MediaType.APPLICATION_JSON).content("{\"status\":\"RETURNED\"}"))
                .andExpect(status().isOk());
        verify(loanService).recoverLostLoan(loanId);
        mvc.perform(patch("/api/v1/admin/loans/{id}", loanId).contentType(MediaType.APPLICATION_JSON).content("{\"status\":\"OVERDUE\"}"))
                .andExpect(status().isBadRequest());
        mvc.perform(post("/api/v1/admin/loans/overdue-scans"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.updated").value(2));
    }

    // ---- admin users ----

    @Test
    void adminUserManagement() throws Exception {
        when(adminUserService.searchUsers(any(), any(), any(), any(), eq(userId))).thenReturn(paged(adminUser()));
        when(adminUserService.getUser(userId, userId)).thenReturn(adminUser());
        when(adminUserService.suspendUser(userId, userId)).thenReturn(adminUser());
        when(adminUserService.reactivateUser(userId, userId)).thenReturn(adminUser());
        when(adminUserService.promoteToAdmin(userId, userId)).thenReturn(adminUser());
        when(adminUserService.demoteToUser(userId, userId)).thenReturn(adminUser());

        mvc.perform(get("/api/v1/admin/users").param("q", "a").param("status", "ACTIVE").param("role", "USER"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[0].email").value("a@b.com"));
        mvc.perform(get("/api/v1/admin/users/{id}", userId)).andExpect(status().isOk());
        mvc.perform(patch("/api/v1/admin/users/{id}", userId).contentType(MediaType.APPLICATION_JSON).content("{\"status\":\"SUSPENDED\"}"))
                .andExpect(status().isOk());
        mvc.perform(patch("/api/v1/admin/users/{id}", userId).contentType(MediaType.APPLICATION_JSON).content("{\"status\":\"ACTIVE\"}"))
                .andExpect(status().isOk());
        mvc.perform(patch("/api/v1/admin/users/{id}", userId).contentType(MediaType.APPLICATION_JSON).content("{\"role\":\"ADMIN\"}"))
                .andExpect(status().isOk());
        mvc.perform(patch("/api/v1/admin/users/{id}", userId).contentType(MediaType.APPLICATION_JSON).content("{\"role\":\"USER\"}"))
                .andExpect(status().isOk());
        verify(adminUserService).suspendUser(userId, userId);
        verify(adminUserService).reactivateUser(userId, userId);
        verify(adminUserService).promoteToAdmin(userId, userId);
        verify(adminUserService).demoteToUser(userId, userId);
        mvc.perform(patch("/api/v1/admin/users/{id}", userId).contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isBadRequest());

        UUID otherId = UUID.randomUUID();
        when(adminUserService.demoteToUser(userId, otherId))
                .thenThrow(new ApiException(ErrorCode.ADMIN_HIERARCHY_FORBIDDEN));
        mvc.perform(patch("/api/v1/admin/users/{id}", otherId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"role\":\"USER\"}"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("ADMIN_HIERARCHY_FORBIDDEN"));
    }

    // ---- current user ----

    @Test
    void meReturnsProfile() throws Exception {
        when(userService.getCurrentUser(userId))
                .thenReturn(new UserResponse(userId, "A", "a@b.com", UserRole.USER));
        mvc.perform(get("/api/v1/users/me"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.email").value("a@b.com"));
    }

    @Test
    void profileUpdateUsesOnlyAuthenticatedUserAndAllowedField() throws Exception {
        when(userService.updateFullName(userId, "Updated Name"))
                .thenReturn(new UserResponse(userId, "Updated Name", "a@b.com", UserRole.USER));
        mvc.perform(patch("/api/v1/users/me").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"fullName\":\"  Updated Name  \",\"email\":\"attacker@example.com\",\"role\":\"ADMIN\",\"status\":\"ACTIVE\",\"userId\":\"" + UUID.randomUUID() + "\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(userId.toString()))
                .andExpect(jsonPath("$.fullName").value("Updated Name"))
                .andExpect(jsonPath("$.email").value("a@b.com"))
                .andExpect(jsonPath("$.role").value("USER"));
        verify(userService).updateFullName(userId, "Updated Name");
    }

    @Test
    void profileUpdateRejectsBlankAndWhitespaceNames() throws Exception {
        mvc.perform(patch("/api/v1/users/me").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"fullName\":\"\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));
        mvc.perform(patch("/api/v1/users/me").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"fullName\":\"   \"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));
    }

    @Test
    void profileUpdateRejectsNamesLongerThan255Characters() throws Exception {
        mvc.perform(patch("/api/v1/users/me").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"fullName\":\"" + "n".repeat(256) + "\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));
    }

    @Test
    void authenticatedUserCanRequestPasswordChange() throws Exception {
        mvc.perform(put("/api/v1/users/me/password").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"currentPassword\":\"old-password\",\"newPassword\":\"New-password-123!\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.message").exists());
        verify(passwordManagementService).changePassword(userId, "old-password", "New-password-123!");
    }

    @Test
    void borrowListReturnRenew() throws Exception {
        when(loanService.listUserLoans(eq(userId), any(), any())).thenReturn(paged(loan(userId)));
        when(loanService.borrowBook(userId, bookId)).thenReturn(loan(userId));
        when(loanService.getLoan(loanId)).thenReturn(loan(userId));
        when(loanService.requestReturn(loanId)).thenReturn(loan(userId));
        when(loanService.renewLoan(loanId)).thenReturn(loan(userId));

        mvc.perform(get("/api/v1/users/me/loans")).andExpect(status().isOk());
        mvc.perform(post("/api/v1/users/me/loans").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"bookId\":\"" + bookId + "\"}"))
                .andExpect(status().isCreated());
        mvc.perform(put("/api/v1/users/me/loans/{id}/return-request", loanId)).andExpect(status().isOk());
        mvc.perform(post("/api/v1/users/me/loans/{id}/renewals", loanId)).andExpect(status().isCreated());
    }

    @Test
    void borrowWithoutBookIdIsRejected() throws Exception {
        mvc.perform(post("/api/v1/users/me/loans").contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isBadRequest());
    }

    @Test
    void userCannotTouchSomeoneElsesLoan() throws Exception {
        when(loanService.getLoan(loanId)).thenReturn(loan(UUID.randomUUID()));
        mvc.perform(put("/api/v1/users/me/loans/{id}/return-request", loanId))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("LOAN_NOT_FOUND"));
        mvc.perform(post("/api/v1/users/me/loans/{id}/renewals", loanId)).andExpect(status().isNotFound());
    }

    @Test
    void domainErrorsMapToHttpStatuses() throws Exception {
        when(loanService.borrowBook(userId, bookId)).thenThrow(BookUnavailableException.noCopies());
        mvc.perform(post("/api/v1/users/me/loans").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"bookId\":\"" + bookId + "\"}"))
                .andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.code").value("NO_COPIES_AVAILABLE"));

        org.mockito.Mockito.doThrow(new UserSuspendedException()).when(loanService).borrowBook(userId, bookId);
        mvc.perform(post("/api/v1/users/me/loans").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"bookId\":\"" + bookId + "\"}"))
                .andExpect(status().isForbidden());

        org.mockito.Mockito.doThrow(new LoanNotFoundException(loanId)).when(loanService).getLoan(loanId);
        mvc.perform(put("/api/v1/users/me/loans/{id}/return-request", loanId)).andExpect(status().isNotFound());
    }

    // ---- password auth ----

    @Test
    void registerAndLoginWithPassword() throws Exception {
        AuthResponse authResponse = new AuthResponse("access", "refresh",
                new UserResponse(userId, "A", "a@b.com", UserRole.USER));
        doNothing().when(authService).register("a@b.com", "Secret123!", "A");
        when(authService.loginWithPassword("a@b.com", "Secret123!")).thenReturn(authResponse);

        mvc.perform(post("/api/v1/public/auth/register").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"a@b.com\",\"password\":\"Secret123!\",\"fullName\":\"A\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.message").exists())
                .andExpect(jsonPath("$.accessToken").doesNotExist());

        mvc.perform(post("/api/v1/public/auth/login").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"a@b.com\",\"password\":\"Secret123!\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.accessToken").value("access"));
    }

    @Test
    void registrationEnforcesEmailNameAndPasswordValidation() throws Exception {
        mvc.perform(post("/api/v1/public/auth/register").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"not-an-email\",\"password\":\"Aa1!bcde\",\"fullName\":\"A\"}"))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));
        mvc.perform(post("/api/v1/public/auth/register").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"a@b.com\",\"password\":\"Aa1!bcde\",\"fullName\":\"   \"}"))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));
        mvc.perform(post("/api/v1/public/auth/register").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"a@b.com\",\"password\":\"Aa1!bcde\",\"fullName\":\"" + "n".repeat(256) + "\"}"))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));
        mvc.perform(post("/api/v1/public/auth/register").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"a@b.com\",\"password\":\"Aa1!abc\",\"fullName\":\"A\"}"))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));
        mvc.perform(post("/api/v1/public/auth/register").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"a@b.com\",\"password\":\"password123\",\"fullName\":\"A\"}"))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));
        mvc.perform(post("/api/v1/public/auth/register").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"a@b.com\",\"password\":\"Aa1!" + "x".repeat(69) + "\",\"fullName\":\"A\"}"))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));
    }

    @Test
    void registrationAcceptsEightCharacterAndMaximumBcryptBytePasswords() throws Exception {
        String minPassword = "Aa1!bcde";
        String maxBytePassword = "Aa1!" + "x".repeat(68);
        doNothing().when(authService).register("a@b.com", minPassword, "A");
        doNothing().when(authService).register("a@b.com", maxBytePassword, "A");
        for (String password : List.of(minPassword, maxBytePassword)) {
            mvc.perform(post("/api/v1/public/auth/register").contentType(MediaType.APPLICATION_JSON)
                            .content("{\"email\":\"a@b.com\",\"password\":\"" + password + "\",\"fullName\":\"A\"}"))
                    .andExpect(status().isOk());
        }
    }

    @Test
    void loginDoesNotApplyNewPasswordStrengthRulesToExistingAccounts() throws Exception {
        AuthResponse authResponse = new AuthResponse("access", "refresh",
                new UserResponse(userId, "A", "a@b.com", UserRole.USER));
        when(authService.loginWithPassword("a@b.com", "old")).thenReturn(authResponse);
        mvc.perform(post("/api/v1/public/auth/login").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"a@b.com\",\"password\":\"old\"}"))
                .andExpect(status().isOk());
    }

    @Test
    void loginMapsInvalidCredentialsAndGoogleOnlyAccount() throws Exception {
        when(authService.loginWithPassword("a@b.com", "wrong"))
                .thenThrow(new ApiException(ErrorCode.UNAUTHORIZED));
        when(authService.loginWithPassword("missing@b.com", "wrong"))
                .thenThrow(new ApiException(ErrorCode.UNAUTHORIZED));
        when(authService.loginWithPassword("google@b.com", "password"))
                .thenThrow(new ApiException(ErrorCode.GOOGLE_ACCOUNT_ONLY));
        when(authService.loginWithPassword("pending@b.com", "correct-password"))
                .thenThrow(new ApiException(ErrorCode.EMAIL_NOT_VERIFIED));
        mvc.perform(post("/api/v1/public/auth/login").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"a@b.com\",\"password\":\"wrong\"}"))
                .andExpect(status().isUnauthorized()).andExpect(jsonPath("$.code").value("UNAUTHORIZED"));
        mvc.perform(post("/api/v1/public/auth/login").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"google@b.com\",\"password\":\"password\"}"))
                .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("GOOGLE_ACCOUNT_ONLY"));
        mvc.perform(post("/api/v1/public/auth/login").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"missing@b.com\",\"password\":\"wrong\"}"))
                .andExpect(status().isUnauthorized()).andExpect(jsonPath("$.code").value("UNAUTHORIZED"));
        mvc.perform(post("/api/v1/public/auth/login").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"pending@b.com\",\"password\":\"correct-password\"}"))
                .andExpect(status().isForbidden()).andExpect(jsonPath("$.code").value("EMAIL_NOT_VERIFIED"));
    }

    @Test
    void refreshRotatesAndLogoutRevokesRefreshSession() throws Exception {
        when(authService.refresh("old-refresh")).thenReturn(new AccessTokenResponse("new-access", "new-refresh"));
        mvc.perform(post("/api/v1/public/auth/refresh").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"refreshToken\":\"old-refresh\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.accessToken").value("new-access"))
                .andExpect(jsonPath("$.refreshToken").value("new-refresh"));
        mvc.perform(post("/api/v1/public/auth/logout").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"refreshToken\":\"new-refresh\"}"))
                .andExpect(status().isNoContent());
        verify(authService).logout("new-refresh");
    }

    @Test
    void duplicateEmailRegistrationIsConflict() throws Exception {
        doThrow(new DuplicateResourceException("EMAIL_ALREADY_REGISTERED", "dup")).when(authService)
                .register(org.mockito.ArgumentMatchers.any(), org.mockito.ArgumentMatchers.any(), org.mockito.ArgumentMatchers.any());

        mvc.perform(post("/api/v1/public/auth/register").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"a@b.com\",\"password\":\"Secret123!\",\"fullName\":\"A\"}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("EMAIL_ALREADY_REGISTERED"));
    }

    @Test
    void passwordResetRequestReturnsGenericConfirmation() throws Exception {
        mvc.perform(post("/api/v1/public/auth/password-reset/request").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"a@b.com\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.message").value("If the account is eligible, password reset instructions will be sent."));
        verify(passwordManagementService).requestReset("a@b.com");
    }

    @Test
    void invalidQueryParameterReturnsApiError() throws Exception {
        mvc.perform(get("/api/v1/admin/loans").param("status", "BOGUS"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"))
                .andExpect(jsonPath("$.fieldErrors.status").value("invalid value"));
        mvc.perform(get("/api/v1/admin/users").param("role", "BOGUS"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"))
                .andExpect(jsonPath("$.fieldErrors.role").value("invalid value"));
    }

    @Test
    void passwordResetConfirmValidatesNewPasswordLength() throws Exception {
        mvc.perform(post("/api/v1/public/auth/password-reset/confirm").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"token\":\"some-token\",\"newPassword\":\"short\"}"))
                .andExpect(status().isBadRequest());
    }
}
