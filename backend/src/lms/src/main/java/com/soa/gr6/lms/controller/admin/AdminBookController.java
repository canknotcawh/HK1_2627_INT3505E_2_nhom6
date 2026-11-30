package com.soa.gr6.lms.controller.admin;

import com.soa.gr6.lms.config.openapi.ApiExamples;
import com.soa.gr6.lms.config.openapi.StandardApiErrors;
import com.soa.gr6.lms.config.openapi.StandardApiErrorsNoConflict;
import io.swagger.v3.oas.annotations.media.Schema;

import com.soa.gr6.lms.dto.BookRequest;
import com.soa.gr6.lms.dto.BookResponse;
import com.soa.gr6.lms.service.BookService;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Min;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.web.PageableDefault;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.util.UUID;

@SecurityRequirement(name = "bearerAuth")
@RestController
@RequestMapping("/api/v1/admin/books")
public class AdminBookController {
    private final BookService bookService;

    public AdminBookController(BookService bookService) {
        this.bookService = bookService;
    }

    @StandardApiErrorsNoConflict
    @GetMapping
    public Page<BookResponse> listBooks(
            @RequestParam(required = false) String q,
            @PageableDefault(size = 20, sort = "title") Pageable pageable) {
        return bookService.listAdminBooks(q, pageable);
    }

    @StandardApiErrors
    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public BookResponse createBook(@Valid @RequestBody BookRequest request) {
        return bookService.createBook(request);
    }

    @StandardApiErrors
    @PutMapping("/{bookId}")
    public BookResponse updateBook(@PathVariable UUID bookId, @Valid @RequestBody BookRequest request) {
        return bookService.updateBook(bookId, request);
    }

    @StandardApiErrors
    @PatchMapping("/{bookId}/copies")
    public BookResponse updateCopyCounts(@PathVariable UUID bookId, @Valid @RequestBody CopyCountsRequest request) {
        return bookService.updateCopyCounts(bookId, request.totalCopies(), request.availableCopies());
    }

    @StandardApiErrorsNoConflict
    @PostMapping("/{bookId}/retire")
    public BookResponse retireBook(@PathVariable UUID bookId) {
        return bookService.retireBook(bookId);
    }

    @StandardApiErrorsNoConflict
    @PostMapping("/{bookId}/activate")
    public BookResponse activateBook(@PathVariable UUID bookId) {
        return bookService.activateBook(bookId);
    }

    public record CopyCountsRequest(
            @Min(0) @Schema(example = ApiExamples.TOTAL_COPIES) int totalCopies,
            @Min(0) @Schema(example = ApiExamples.AVAILABLE_COPIES) int availableCopies) {
    }
}
