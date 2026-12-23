package com.soa.gr6.lms.config;

import org.springframework.context.annotation.Configuration;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.web.method.support.HandlerMethodArgumentResolver;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

import java.util.List;

/** Đăng ký resolver phân trang chặt, ưu tiên trước resolver mặc định của Spring Data. */
@Configuration
@Order(Ordered.HIGHEST_PRECEDENCE)
public class PaginationWebConfig implements WebMvcConfigurer {

    @Override
    public void addArgumentResolvers(List<HandlerMethodArgumentResolver> resolvers) {
        resolvers.add(new StrictPageableHandlerMethodArgumentResolver());
    }
}
