package com.soa.gr6.lms.exception;

import org.springframework.http.HttpStatus;

/* Lỗi khi proxy sang microservice ai-leak-predictor. Giữ nguyên thông điệp chi tiết */
public class LeakPredictionException extends RuntimeException {

    public static final String UNREACHABLE = "AI_SERVICE_UNREACHABLE";
    public static final String NOT_CONFIGURED = "AI_SERVICE_NOT_CONFIGURED";
    public static final String AUTH_FAILED = "AI_SERVICE_AUTH_FAILED";
    public static final String ANALYSIS_UNAVAILABLE = "AI_ANALYSIS_UNAVAILABLE";
    public static final String UPSTREAM_ERROR = "AI_SERVICE_ERROR";

    private final HttpStatus status;
    private final String code;

    public LeakPredictionException(HttpStatus status, String code, String message) {
        super(message);
        this.status = status;
        this.code = code;
    }

    public HttpStatus getStatus() {
        return status;
    }

    public String getCode() {
        return code;
    }
}
