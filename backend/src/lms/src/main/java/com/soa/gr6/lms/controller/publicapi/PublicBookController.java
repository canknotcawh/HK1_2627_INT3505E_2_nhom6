package com.soa.gr6.lms.controller.publicapi;

import com.soa.gr6.lms.dto.BookResponse;
import com.soa.gr6.lms.service.BookService;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.web.PageableDefault;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/public")
public class PublicBookController {
    private final BookService bookService;

    public PublicBookController(BookService bookService) {
        this.bookService = bookService;
    }

    @GetMapping("/books")
    public Page<BookResponse> searchBooks(
            @RequestParam(required = false) String q,
            @RequestParam(required = false) String category,
            @RequestParam(required = false) String availability,
            @PageableDefault(size = 20) Pageable pageable) {
        if (category == null && availability == null) {
            return bookService.searchBooks(q, null, null, pageable);
        }
        return bookService.searchBooks(q, category, availability, pageable);
    }

    @GetMapping("/categories")
    public List<String> getCategories() {
        return bookService.getCategories();
    }

    @GetMapping("/books/{bookId}")
    public BookResponse getBook(@PathVariable UUID bookId) {
        return bookService.getBook(bookId);
    }
}
