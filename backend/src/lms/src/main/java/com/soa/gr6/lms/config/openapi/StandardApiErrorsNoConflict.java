package com.soa.gr6.lms.config.openapi;

import com.soa.gr6.lms.exception.ApiError;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.ExampleObject;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * Bộ response lỗi cho endpoint không sinh xung đột trạng thái: 400 (validation),
 * 401 (thiếu/sai token), 500 (lỗi server).
 *
 * <p>Dùng cho các thao tác chỉ đọc và các thao tác không thể trả 409, để Swagger UI
 * không hiện mã 409 không bao giờ xảy ra.
 */
@Target(ElementType.METHOD)
@Retention(RetentionPolicy.RUNTIME)
@ApiResponses({
        @ApiResponse(responseCode = "400", description = ApiExamples.DESC_400,
                content = @Content(mediaType = "application/json", schema = @Schema(implementation = ApiError.class),
                        examples = @ExampleObject(name = "du-lieu-khong-hop-le", value = ApiExamples.ERROR_400))),
        @ApiResponse(responseCode = "401", description = ApiExamples.DESC_401,
                content = @Content(mediaType = "application/json", schema = @Schema(implementation = ApiError.class),
                        examples = @ExampleObject(name = "chua-xac-thuc", value = ApiExamples.ERROR_401))),
        @ApiResponse(responseCode = "500", description = ApiExamples.DESC_500,
                content = @Content(mediaType = "application/json",
                        examples = @ExampleObject(name = "loi-server", value = ApiExamples.ERROR_500)))
})
public @interface StandardApiErrorsNoConflict {
}
