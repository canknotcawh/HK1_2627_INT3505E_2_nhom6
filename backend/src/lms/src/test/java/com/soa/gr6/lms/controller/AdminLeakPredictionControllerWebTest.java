package com.soa.gr6.lms.controller;

import com.soa.gr6.lms.controller.admin.AdminLeakPredictionController;
import com.soa.gr6.lms.domain.enums.UserRole;
import com.soa.gr6.lms.dto.LeakAnalysisRequest;
import com.soa.gr6.lms.dto.LeakInvestigationResponse;
import com.soa.gr6.lms.exception.ApiException;
import com.soa.gr6.lms.exception.ErrorCode;
import com.soa.gr6.lms.exception.GlobalExceptionHandler;
import com.soa.gr6.lms.exception.LeakPredictionException;
import com.soa.gr6.lms.security.AuthenticatedUser;
import com.soa.gr6.lms.service.LeakInvestigationService;
import com.soa.gr6.lms.service.WatermarkTraceService;
import com.soa.gr6.lms.service.LeakPredictionService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.method.annotation.AuthenticationPrincipalArgumentResolver;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class AdminLeakPredictionControllerWebTest {

    private static final String URL = "/api/v1/admin/leak-predictions/analyze";

    private final LeakPredictionService service = mock(LeakPredictionService.class);
    private final LeakInvestigationService investigations = mock(LeakInvestigationService.class);
    private final WatermarkTraceService watermarks = mock(WatermarkTraceService.class);
    private final UUID adminId = UUID.randomUUID();
    private MockMvc mockMvc;

    @BeforeEach
    void setUp() {
        mockMvc = MockMvcBuilders
                .standaloneSetup(new AdminLeakPredictionController(service, investigations, watermarks))
                .setControllerAdvice(new GlobalExceptionHandler())
                .setCustomArgumentResolvers(new AuthenticationPrincipalArgumentResolver())
                .build();
        SecurityContextHolder.getContext().setAuthentication(UsernamePasswordAuthenticationToken.authenticated(
                new AuthenticatedUser(adminId, "admin@lms.local", UserRole.ADMIN), "N/A", List.of()));
    }

    @AfterEach
    void tearDown() {
        SecurityContextHolder.clearContext();
    }

    @Test
    void passesSnakeCaseBodyAndAdminIdAndReturnsAiJsonVerbatim() throws Exception {
        UUID bookId = UUID.randomUUID();
        String aiJson = "{\"summary\":\"ok\",\"ranked_suspects\":[]}";
        when(service.analyze(any(), eq(adminId))).thenReturn(aiJson);

        mockMvc.perform(post(URL).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"book_id\":\"" + bookId + "\",\"top_k\":10}"))
                .andExpect(status().isOk())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
                .andExpect(content().json(aiJson));

        verify(service).analyze(argThat((LeakAnalysisRequest r) -> bookId.equals(r.bookId()) && r.topK() == 10),
                eq(adminId));
    }

    @Test
    void bindsDirectMatchTokenId() throws Exception {
        UUID tokenId = UUID.randomUUID();
        when(service.analyze(any(), eq(adminId))).thenReturn("{}");

        mockMvc.perform(post(URL).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"direct_match_token_id\":\"" + tokenId + "\"}"))
                .andExpect(status().isOk());

        verify(service).analyze(argThat((LeakAnalysisRequest r) -> tokenId.equals(r.directMatchTokenId())),
                eq(adminId));
    }

    @Test
    void rejectsOutOfRangeTopKWithoutCallingAi() throws Exception {
        mockMvc.perform(post(URL).contentType(MediaType.APPLICATION_JSON).content("{\"top_k\":500}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));

        verifyNoInteractions(service);
    }

    @Test
    void mapsAiFailureToApiError() throws Exception {
        when(service.analyze(any(), any())).thenThrow(new LeakPredictionException(
                HttpStatus.SERVICE_UNAVAILABLE, LeakPredictionException.ANALYSIS_UNAVAILABLE, "Gemini high demand"));

        mockMvc.perform(post(URL))
                .andExpect(status().isServiceUnavailable())
                .andExpect(jsonPath("$.code").value("AI_ANALYSIS_UNAVAILABLE"))
                .andExpect(jsonPath("$.message").value("Gemini high demand"));
    }

    @Test
    void savesEachAnalysisAndPointsLocationAtIt() throws Exception {
        UUID tokenId = UUID.randomUUID();
        UUID investigationId = UUID.randomUUID();
        when(service.analyze(any(), eq(adminId))).thenReturn("{}");
        when(investigations.record(adminId, tokenId, "{}")).thenReturn(investigationId);

        mockMvc.perform(post(URL).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"direct_match_token_id\":\"" + tokenId + "\"}"))
                .andExpect(status().isOk())
                .andExpect(header().string("Location",
                        "/api/v1/admin/leak-predictions/investigations/" + investigationId));
    }

    @Test
    void historyFailureStillReturnsTheAnalysis() throws Exception {
        String aiJson = "{\"summary\":\"ok\"}";
        when(service.analyze(any(), eq(adminId))).thenReturn(aiJson);
        when(investigations.record(any(), any(), any())).thenThrow(new IllegalArgumentException("bad window"));

        mockMvc.perform(post(URL))
                .andExpect(status().isOk())
                .andExpect(header().doesNotExist("Location"))
                .andExpect(content().json(aiJson));
    }

    @Test
    void listsInvestigationsNewestFirstFilteredByBook() throws Exception {
        UUID bookId = UUID.randomUUID();
        LeakInvestigationResponse row = new LeakInvestigationResponse(UUID.randomUUID(),
                Instant.parse("2026-12-01T10:00:00Z"), adminId, "admin@lms.local", bookId, "Sách A", null,
                Instant.parse("2026-11-01T10:00:00Z"), Instant.parse("2026-12-01T10:00:00Z"), "gemini", 4, 4,
                UUID.randomUUID(), "reader@lms.local", new BigDecimal("41.7"), "Tóm tắt", null);
        when(investigations.list(1, bookId)).thenReturn(new PageImpl<>(List.of(row), PageRequest.of(1, 20), 21));

        mockMvc.perform(get(URL.replace("analyze", "investigations"))
                        .param("page", "1").param("bookId", bookId.toString()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[0].bookTitle").value("Sách A"))
                .andExpect(jsonPath("$.content[0].topSuspectScore").value(41.7))
                .andExpect(jsonPath("$.content[0].result").doesNotExist())
                .andExpect(jsonPath("$.page.totalElements").value(21));
    }

    @Test
    void unknownInvestigationIs404() throws Exception {
        UUID id = UUID.randomUUID();
        when(investigations.get(id)).thenThrow(new ApiException(ErrorCode.LEAK_INVESTIGATION_NOT_FOUND));

        mockMvc.perform(get(URL.replace("analyze", "investigations/" + id)))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("LEAK_INVESTIGATION_NOT_FOUND"));
    }
}
