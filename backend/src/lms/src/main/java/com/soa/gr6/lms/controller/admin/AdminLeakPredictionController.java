package com.soa.gr6.lms.controller.admin;

import com.soa.gr6.lms.dto.LeakAnalysisRequest;
import com.soa.gr6.lms.security.AuthenticatedUser;
import com.soa.gr6.lms.service.LeakPredictionService;
import jakarta.validation.Valid;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** Proxy có xác thực tới ai-leak-predictor; ROLE_ADMIN do rule /api/v1/admin/** của SecurityConfig áp. */
@RestController
@RequestMapping("/api/v1/admin/leak-predictions")
public class AdminLeakPredictionController {

    private final LeakPredictionService leakPredictionService;

    public AdminLeakPredictionController(LeakPredictionService leakPredictionService) {
        this.leakPredictionService = leakPredictionService;
    }

    @PostMapping(value = "/analyze", produces = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<String> analyze(@Valid @RequestBody(required = false) LeakAnalysisRequest request,
                                          @AuthenticationPrincipal AuthenticatedUser admin) {
        String body = leakPredictionService.analyze(request, admin == null ? null : admin.id());
        return ResponseEntity.ok().contentType(MediaType.APPLICATION_JSON).body(body);
    }
}
