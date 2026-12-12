package com.soa.gr6.lms.service.imple;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.io.ByteArrayInputStream;
import java.nio.file.Path;
import java.util.Base64;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.web.server.ResponseStatusException;

import com.soa.gr6.lms.service.PageMatchingService;

class DevV6PreviewServiceTest {
    @Test
    void cachedPageRechecksCurrentCandidatesWithoutSearchingAgain(@TempDir Path storageDirectory) throws Exception {
        var store = mock(BookPreviewForensicsStore.class);
        var worker = mock(PageMatchingService.class);
        var book = java.util.UUID.randomUUID();
        var document = "d".repeat(64);
        var page = new com.soa.gr6.lms.dto.PreviewPageSelection.PageOption(book, "Textbook", document, 1);
        var selection = new com.soa.gr6.lms.dto.PreviewPageSelection.Selection(book, document, 1);
        when(store.catalogRevision()).thenReturn(7L);
        when(store.cachedMatch(eq("worker-sift-v1:*"), any(), eq(7L))).thenReturn(java.util.Optional.of(selection));
        when(store.matchedPages(document, 1)).thenReturn(java.util.List.of(page));
        var canonical = new BookPreviewForensicsStore.Canonical(java.util.UUID.randomUUID(), "unused.png");
        when(store.findCanonical(eq(book), eq(1), any())).thenReturn(java.util.Optional.of(canonical));
        var service = new DevV6PreviewService(store, worker, storageDirectory.toString(), "python", "unused.py", "", "");
        byte[] png = Base64.getDecoder().decode(
                "iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAQAAAC1HAwCAAAAC0lEQVR42mP8/x8AAwMCAO+a/1sAAAAASUVORK5CYII=");
        var result = service.checkLeak(MediaType.IMAGE_PNG, new ByteArrayInputStream(png));
        assertEquals("no_candidates", result.path("status").asText());
        org.mockito.Mockito.verifyNoInteractions(worker);
    }

    @Test
    void returnsNoMatchWhenWorkerIsUnavailableAndLocalCatalogIsEmpty(@TempDir Path storageDirectory)
            throws Exception {
        var worker = mock(PageMatchingService.class);
        when(worker.identify(eq(MediaType.IMAGE_PNG), any(byte[].class)))
                .thenThrow(new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE));
        var service = new DevV6PreviewService(mock(BookPreviewForensicsStore.class), worker,
                storageDirectory.toString(), "python", "unused.py", "http://localhost:8092", "");
        byte[] png = Base64.getDecoder().decode(
                "iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAQAAAC1HAwCAAAAC0lEQVR42mP8/x8AAwMCAO+a/1sAAAAASUVORK5CYII=");

        var result = service.checkLeak(MediaType.IMAGE_PNG, new ByteArrayInputStream(png));

        assertEquals("page_not_found", result.path("status").asText());
    }
}
