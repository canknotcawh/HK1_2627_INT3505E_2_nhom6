package com.soa.gr6.lms.controller.admin;

import java.io.IOException;
import java.io.InputStream;

import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

import com.soa.gr6.lms.service.PageMatchingService;

@RestController
@RequestMapping("/api/v1/admin/page-matching")
public class AdminPageMatchingController {
    private static final int MAX_IMAGE_BYTES = 10 * 1024 * 1024;
    private final PageMatchingService matching;

    public AdminPageMatchingController(PageMatchingService matching) {
        this.matching = matching;
    }

    @PostMapping(value = "/identify", consumes = {MediaType.IMAGE_PNG_VALUE, MediaType.IMAGE_JPEG_VALUE})
    public ResponseEntity<PageMatchingService.Result> identify(
            @RequestHeader("Content-Type") MediaType type, InputStream stream) throws IOException {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(matching.identify(type, readImage(stream)));
    }

    @PostMapping(value = "/align", consumes = {MediaType.IMAGE_PNG_VALUE, MediaType.IMAGE_JPEG_VALUE})
    public ResponseEntity<PageMatchingService.Result> align(
            @RequestHeader("Content-Type") MediaType type, InputStream stream) throws IOException {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(matching.align(type, readImage(stream)));
    }

    private static byte[] readImage(InputStream stream) throws IOException {
        byte[] image = stream.readNBytes(MAX_IMAGE_BYTES + 1);
        if (image.length > MAX_IMAGE_BYTES) {
            throw new ResponseStatusException(HttpStatus.PAYLOAD_TOO_LARGE, "Image exceeds 10 MiB");
        }
        return image;
    }

    @GetMapping(value = "/pages/{documentId}/{pageNumber}", produces = MediaType.IMAGE_PNG_VALUE)
    public ResponseEntity<byte[]> page(@PathVariable String documentId, @PathVariable int pageNumber) {
        requirePage(documentId, pageNumber);
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).contentType(MediaType.IMAGE_PNG)
                .body(matching.page(documentId, pageNumber));
    }

    private static void requirePage(String documentId, int pageNumber) {
        if (!documentId.matches("[0-9a-f]{64}") || pageNumber < 1) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND);
        }
    }
}
