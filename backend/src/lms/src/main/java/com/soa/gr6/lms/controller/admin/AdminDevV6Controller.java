package com.soa.gr6.lms.controller.admin;

import com.soa.gr6.lms.dto.PreviewPageSelection.PageOption;
import com.soa.gr6.lms.dto.PreviewPageSelection.Selection;
import com.soa.gr6.lms.service.imple.DevV6PreviewService;
import com.soa.gr6.lms.service.imple.DevV6PreviewService.Preview;
import org.springframework.context.annotation.Profile;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import tools.jackson.databind.JsonNode;

import java.io.IOException;
import java.io.InputStream;
import java.util.List;
import java.util.UUID;

@RestController
@Profile("dev")
@RequestMapping("/api/v1/admin/dev-v6")
public class AdminDevV6Controller {
    private final DevV6PreviewService service;

    public AdminDevV6Controller(DevV6PreviewService service) {
        this.service = service;
    }

    @GetMapping("/pages")
    public ResponseEntity<List<PageOption>> pages() {
        return response(service.pages());
    }

    @GetMapping("/previews")
    public ResponseEntity<List<Preview>> previews(@RequestParam UUID bookId, @RequestParam String pdfVersion,
            @RequestParam int pageNumber) throws IOException {
        return response(service.list(new Selection(bookId, pdfVersion, pageNumber)));
    }

    @PostMapping("/previews")
    public ResponseEntity<Preview> issue(@RequestBody Selection selection) throws IOException {
        return ResponseEntity.status(HttpStatus.CREATED).cacheControl(CacheControl.noStore()).body(service.issue(selection));
    }

    @GetMapping(value = "/previews/{session}", produces = MediaType.IMAGE_PNG_VALUE)
    public ResponseEntity<byte[]> image(@PathVariable String session, @RequestParam UUID bookId,
            @RequestParam String pdfVersion, @RequestParam int pageNumber) throws IOException {
        return ResponseEntity.ok().contentType(MediaType.IMAGE_PNG).cacheControl(CacheControl.noStore())
                .body(service.image(new Selection(bookId, pdfVersion, pageNumber), session));
    }

    @PostMapping(value = "/traces", consumes = {MediaType.IMAGE_PNG_VALUE, MediaType.IMAGE_JPEG_VALUE})
    public ResponseEntity<JsonNode> trace(@RequestParam UUID bookId, @RequestParam String pdfVersion,
            @RequestParam int pageNumber, @RequestHeader("Content-Type") MediaType type, InputStream image)
            throws IOException {
        return response(service.trace(new Selection(bookId, pdfVersion, pageNumber), type, image));
    }

    private static <T> ResponseEntity<T> response(T result) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(result);
    }
}
