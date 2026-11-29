package com.soa.gr6.lms.dto;

import com.soa.gr6.lms.config.openapi.ApiExamples;
import io.swagger.v3.oas.annotations.media.ArraySchema;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

import java.util.List;

public record BookRequest(
        @Size(max = 13) @Schema(example = ApiExamples.ISBN13) String isbn13,
        @NotBlank @Size(max = 500) @Schema(example = ApiExamples.BOOK_TITLE) String title,
        @Size(max = 500) @Schema(example = ApiExamples.BOOK_SUBTITLE) String subtitle,
        @Schema(example = ApiExamples.BOOK_DESCRIPTION) String description,
        @Size(max = 10) @Schema(example = ApiExamples.BOOK_LANGUAGE) String language,
        @Schema(example = ApiExamples.BOOK_PUBLISHED_YEAR) Integer publishedYear,
        @Min(0) @Schema(example = ApiExamples.BOOK_PAGE_COUNT) Integer pageCount,
        @Size(max = 1000) @Schema(example = ApiExamples.BOOK_COVER_URL) String coverImageUrl,
        @Min(0) @Schema(example = ApiExamples.TOTAL_COPIES) int totalCopies,
        @Size(min = 12, max = 12) @Schema(example = ApiExamples.BOOK_GG_ID) String ggId,
        @ArraySchema(schema = @Schema(example = ApiExamples.BOOK_CATEGORY))
        List<@NotBlank @Size(max = 100) String> categories) {

    public BookRequest(String isbn13, String title, String subtitle, String description,
            String language, Integer publishedYear, Integer pageCount, String coverImageUrl,
            int totalCopies) {
        this(isbn13, title, subtitle, description, language, publishedYear, pageCount,
                coverImageUrl, totalCopies, null, null);
    }
}
