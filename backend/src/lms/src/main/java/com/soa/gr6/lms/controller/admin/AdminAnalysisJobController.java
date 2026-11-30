package com.soa.gr6.lms.controller.admin;

import com.soa.gr6.lms.dto.AnalysisJobResponse;
import com.soa.gr6.lms.dto.AnalysisJobResponse.PageOption;
import com.soa.gr6.lms.security.AuthenticatedUser;
import com.soa.gr6.lms.service.imple.AnalysisJobService;
import org.springframework.context.annotation.Profile;
import org.springframework.http.CacheControl;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import java.util.List;
import java.util.UUID;

@RestController
@Profile("v5-benchmark")
@RequestMapping(AdminAnalysisJobController.PATH)
public class AdminAnalysisJobController {
    static final String PATH = "/api/v1/admin/dev/analysis-jobs";
    private final AnalysisJobService jobs;

    public AdminAnalysisJobController(AnalysisJobService jobs) {
        this.jobs = jobs;
    }

    @GetMapping("/pages")
    public ResponseEntity<List<PageOption>> pages() {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(jobs.options());
    }

    @PostMapping(consumes = {MediaType.IMAGE_PNG_VALUE, MediaType.IMAGE_JPEG_VALUE})
    public ResponseEntity<AnalysisJobResponse> create(@AuthenticationPrincipal AuthenticatedUser admin,
            @RequestHeader("Content-Type") MediaType type, @RequestHeader("Idempotency-Key") UUID key,
            @RequestParam(required = false) UUID bookId, @RequestParam(required = false) String pdfVersion,
            @RequestParam(required = false) Integer pageNumber, InputStream image) throws IOException {
        var job = jobs.create(admin.id(), key, type, image, bookId, pdfVersion, pageNumber);
        return ResponseEntity.accepted().location(URI.create(PATH + "/" + job.jobId()))
                .cacheControl(CacheControl.noStore()).body(job);
    }

    @GetMapping("/{jobId}")
    public ResponseEntity<AnalysisJobResponse> get(@AuthenticationPrincipal AuthenticatedUser admin,
                                                   @PathVariable UUID jobId) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(jobs.get(admin.id(), jobId));
    }

    @PostMapping("/{jobId}/cancel")
    public ResponseEntity<AnalysisJobResponse> cancel(@AuthenticationPrincipal AuthenticatedUser admin,
                                                      @PathVariable UUID jobId) throws IOException {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(jobs.cancel(admin.id(), jobId));
    }
}
