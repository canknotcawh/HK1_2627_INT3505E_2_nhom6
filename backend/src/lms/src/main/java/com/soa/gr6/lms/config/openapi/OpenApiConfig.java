package com.soa.gr6.lms.config.openapi;

import io.swagger.v3.oas.annotations.enums.SecuritySchemeType;
import io.swagger.v3.oas.annotations.security.SecurityScheme;
import org.springframework.context.annotation.Configuration;

/**
 * Khai báo scheme xác thực Bearer JWT dùng chung cho Swagger UI.
 * Controller yêu cầu đăng nhập gắn {@code @SecurityRequirement(name = "bearerAuth")}.
 */
@Configuration
@SecurityScheme(
        name = "bearerAuth",
        type = SecuritySchemeType.HTTP,
        scheme = "bearer",
        bearerFormat = "JWT"
)
public class OpenApiConfig {
}
