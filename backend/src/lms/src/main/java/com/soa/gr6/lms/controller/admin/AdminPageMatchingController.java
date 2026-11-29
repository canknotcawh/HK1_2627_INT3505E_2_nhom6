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
import com.soa.gr6.lms.dto.PreviewTraceResponse;
import com.soa.gr6.lms.service.imple.PreviewQrDecoder;
import com.soa.gr6.lms.service.imple.SpreadSpectrumDecoder;

@RestController
@RequestMapping("/api/v1/admin/page-matching")
public class AdminPageMatchingController {
    private static final int MAX_IMAGE_BYTES = 10 * 1024 * 1024;
    private static final int MAX_ALIGNED_BYTES = 25 * 1024 * 1024;
    private final PageMatchingService matching;
    private final PreviewQrDecoder qr;
    private final SpreadSpectrumDecoder decoder;

    public AdminPageMatchingController(PageMatchingService matching, PreviewQrDecoder qr, SpreadSpectrumDecoder decoder) {
        this.matching = matching;
        this.qr = qr;
        this.decoder = decoder;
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
        return readImage(stream, MAX_IMAGE_BYTES);
    }

    private static byte[] readImage(InputStream stream, int limit) throws IOException {
        byte[] image = stream.readNBytes(limit + 1);
        if (image.length > limit) {
            throw new ResponseStatusException(HttpStatus.PAYLOAD_TOO_LARGE, "Image exceeds upload limit");
        }
        return image;
    }

    @PostMapping(value = "/preprocess/{method}/{documentId}/{pageNumber}",
            consumes = MediaType.IMAGE_PNG_VALUE, produces = MediaType.IMAGE_PNG_VALUE)
    public ResponseEntity<byte[]> preprocess(@PathVariable String method, @PathVariable String documentId,
            @PathVariable int pageNumber, InputStream stream) throws IOException {
        requirePage(documentId, pageNumber);
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).contentType(MediaType.IMAGE_PNG)
                .body(matching.preprocess(method, documentId, pageNumber, readImage(stream, MAX_ALIGNED_BYTES)));
    }

    @PostMapping(value = "/analyze", consumes = {MediaType.IMAGE_PNG_VALUE, MediaType.IMAGE_JPEG_VALUE})
    public ResponseEntity<PreviewTraceResponse> analyze(@RequestHeader("Content-Type") MediaType type,
                                                        InputStream stream) throws IOException {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(decoder.analyze(type, stream));
    }

    @PostMapping(value = "/decode-qr", consumes = {MediaType.IMAGE_PNG_VALUE, MediaType.IMAGE_JPEG_VALUE})
    public ResponseEntity<PreviewQrDecoder.Result> decodeQr(InputStream stream) throws IOException {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(qr.decodeQr(readImage(stream)));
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
