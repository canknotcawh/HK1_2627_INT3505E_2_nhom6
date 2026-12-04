package com.soa.gr6.lms.controller;

import com.soa.gr6.lms.controller.admin.AdminLeakPredictionController;
import com.soa.gr6.lms.domain.enums.UserRole;
import com.soa.gr6.lms.dto.LeakAnalysisRequest;
import com.soa.gr6.lms.exception.GlobalExceptionHandler;
import com.soa.gr6.lms.exception.LeakPredictionException;
import com.soa.gr6.lms.security.AuthenticatedUser;
import com.soa.gr6.lms.service.LeakPredictionService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.method.annotation.AuthenticationPrincipalArgumentResolver;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import java.util.List;
import java.util.UUID;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class AdminLeakPredictionControllerWebTest {

    private static final String URL = "/api/v1/admin/leak-predictions/analyze";

    private final LeakPredictionService service = mock(LeakPredictionService.class);
    private final UUID adminId = UUID.randomUUID();
    private MockMvc mockMvc;

    @BeforeEach
    void setUp() {
        mockMvc = MockMvcBuilders
                .standaloneSetup(new AdminLeakPredictionController(service))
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
}
