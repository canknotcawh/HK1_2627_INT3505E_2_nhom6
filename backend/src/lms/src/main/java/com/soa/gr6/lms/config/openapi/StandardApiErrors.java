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
 * Bộ response lỗi đầy đủ cho một endpoint có thay đổi dữ liệu và có thể xung đột trạng thái:
 * 400 (validation), 401 (thiếu/sai token), 409 (xung đột), 500 (lỗi server).
 *
 * <p>Gắn ở mức method để mỗi operation chỉ khai báo đúng mã lỗi của nó — endpoint chỉ đọc
 * dùng {@link StandardApiErrorsNoConflict} để không hiện 409 sai.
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
        @ApiResponse(responseCode = "409", description = ApiExamples.DESC_409,
                content = @Content(mediaType = "application/json", schema = @Schema(implementation = ApiError.class),
                        examples = @ExampleObject(name = "xung-dot-trang-thai", value = ApiExamples.ERROR_409))),
        @ApiResponse(responseCode = "500", description = ApiExamples.DESC_500,
                content = @Content(mediaType = "application/json",
                        examples = @ExampleObject(name = "loi-server", value = ApiExamples.ERROR_500)))
})
public @interface StandardApiErrors {
}
