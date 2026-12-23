package com.soa.gr6.lms.exception;

import java.util.Map;

/** Tham số phân trang `page`/`size` nằm ngoài miền hợp lệ (page >= 0, size >= 1). */
public class InvalidPaginationException extends RuntimeException {

    private final Map<String, String> fieldErrors;

    public InvalidPaginationException(Map<String, String> fieldErrors) {
        super("invalid pagination parameters");
        this.fieldErrors = fieldErrors;
    }

    public Map<String, String> getFieldErrors() {
        return fieldErrors;
    }
}
