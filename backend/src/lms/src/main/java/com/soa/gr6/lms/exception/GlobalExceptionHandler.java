package com.soa.gr6.lms.exception;

import java.util.LinkedHashMap;
import java.util.Map;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.validation.FieldError;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.MissingServletRequestParameterException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import org.springframework.web.multipart.MaxUploadSizeExceededException;
import com.soa.gr6.lms.service.identity.EmailVerificationDeliveryException;

@RestControllerAdvice
public class GlobalExceptionHandler {

    @ExceptionHandler(ApiException.class)
    public ResponseEntity<ApiError> handleApiException(ApiException e) {
        ErrorCode code = e.getErrorCode();
        return ResponseEntity.status(code.getStatus()).body(ApiError.of(code));
    }

    @ExceptionHandler(EmailVerificationDeliveryException.class)
    public ResponseEntity<ApiError> handleEmailVerificationDelivery(EmailVerificationDeliveryException e) {
        ErrorCode code = ErrorCode.EMAIL_VERIFICATION_DELIVERY_FAILED;
        return ResponseEntity.status(code.getStatus()).body(ApiError.of(code));
    }

    @ExceptionHandler(MaxUploadSizeExceededException.class)
    public ResponseEntity<ApiError> handleUploadTooLarge(MaxUploadSizeExceededException e) {
        ErrorCode code = ErrorCode.BOOK_FILE_TOO_LARGE;
        return ResponseEntity.status(code.getStatus()).body(ApiError.of(code));
    }

    @ExceptionHandler(LeakPredictionException.class)
    public ResponseEntity<ApiError> handleLeakPrediction(LeakPredictionException e) {
        return ResponseEntity.status(e.getStatus()).body(ApiError.of(e.getStatus(), e.getCode(), e.getMessage()));
    }

    @ExceptionHandler(DomainException.class)
    public ResponseEntity<ApiError> handleDomainException(DomainException e) {
        HttpStatus status = statusOf(e);
        return ResponseEntity.status(status).body(ApiError.of(status, e.getCode(), e.getMessage()));
    }

    private static HttpStatus statusOf(DomainException e) {
        return switch (e) {
            case LoanNotFoundException ignored -> HttpStatus.NOT_FOUND;
            case BookNotFoundException ignored -> HttpStatus.NOT_FOUND;
            case CategoryNotFoundException ignored -> HttpStatus.NOT_FOUND;
            case ReviewNotFoundException ignored -> HttpStatus.NOT_FOUND;
            case DuplicateResourceException ignored -> HttpStatus.CONFLICT;
            case LoanStateException ignored -> HttpStatus.CONFLICT;
            case UserSuspendedException ignored -> HttpStatus.FORBIDDEN;
            case ReviewPermissionDeniedException ignored -> HttpStatus.FORBIDDEN;
            case ReviewNotEligibleException ignored -> HttpStatus.FORBIDDEN;
            default -> HttpStatus.UNPROCESSABLE_CONTENT;
        };
    }

    @ExceptionHandler(MethodArgumentNotValidException.class)
    public ResponseEntity<ApiError> handleValidation(MethodArgumentNotValidException e) {
        Map<String, String> fieldErrors = new LinkedHashMap<>();
        for (FieldError error : e.getBindingResult().getFieldErrors()) {
            fieldErrors.putIfAbsent(error.getField(), error.getDefaultMessage());
        }
        return validationFailed(fieldErrors);
    }

    /** Tham số query sai kiểu/enum: giữ cùng hợp đồng ApiError thay vì body mặc định của Spring. */
    @ExceptionHandler(MethodArgumentTypeMismatchException.class)
    public ResponseEntity<ApiError> handleTypeMismatch(MethodArgumentTypeMismatchException e) {
        return validationFailed(Map.of(e.getName(), "invalid value"));
    }

    @ExceptionHandler(InvalidPaginationException.class)
    public ResponseEntity<ApiError> handleInvalidPagination(InvalidPaginationException e) {
        return validationFailed(e.getFieldErrors());
    }

    @ExceptionHandler(MissingServletRequestParameterException.class)
    public ResponseEntity<ApiError> handleMissingParameter(MissingServletRequestParameterException e) {
        return validationFailed(Map.of(e.getParameterName(), "is required"));
    }

    private static ResponseEntity<ApiError> validationFailed(Map<String, String> fieldErrors) {
        ErrorCode code = ErrorCode.VALIDATION_FAILED;
        return ResponseEntity.status(code.getStatus()).body(ApiError.of(code, fieldErrors));
    }

    @ExceptionHandler(HttpMessageNotReadableException.class)
    public ResponseEntity<ApiError> handleUnreadableBody(HttpMessageNotReadableException e) {
        ErrorCode code = ErrorCode.VALIDATION_FAILED;
        return ResponseEntity.status(code.getStatus()).body(ApiError.of(code));
    }
}
