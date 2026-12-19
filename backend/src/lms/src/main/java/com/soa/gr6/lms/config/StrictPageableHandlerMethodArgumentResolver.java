package com.soa.gr6.lms.config;

import com.soa.gr6.lms.exception.InvalidPaginationException;
import org.springframework.core.MethodParameter;
import org.springframework.data.domain.Pageable;
import org.springframework.data.web.PageableHandlerMethodArgumentResolver;
import org.springframework.web.bind.support.WebDataBinderFactory;
import org.springframework.web.context.request.NativeWebRequest;
import org.springframework.web.method.support.ModelAndViewContainer;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Kiểm tra `page >= 0` và `size >= 1` trước khi Spring chuẩn hóa giá trị sai.
 * Giá trị sai trả 400 `VALIDATION_FAILED` thay vì âm thầm đổi về trang đầu.
 */
public class StrictPageableHandlerMethodArgumentResolver extends PageableHandlerMethodArgumentResolver {

    @Override
    public Pageable resolveArgument(MethodParameter parameter, ModelAndViewContainer mavContainer,
                                    NativeWebRequest webRequest, WebDataBinderFactory binderFactory) {
        Map<String, String> fieldErrors = new LinkedHashMap<>();
        validateInt(webRequest, "page", 0, fieldErrors);
        validateInt(webRequest, "size", 1, fieldErrors);
        if (!fieldErrors.isEmpty()) {
            throw new InvalidPaginationException(fieldErrors);
        }
        return super.resolveArgument(parameter, mavContainer, webRequest, binderFactory);
    }

    private static void validateInt(NativeWebRequest request, String name, int minimum, Map<String, String> errors) {
        String raw = request.getParameter(name);
        if (raw == null || raw.isBlank()) {
            return;
        }
        int value;
        try {
            value = Integer.parseInt(raw.trim());
        } catch (NumberFormatException e) {
            errors.put(name, "invalid value");
            return;
        }
        if (value < minimum) {
            errors.put(name, "must be greater than or equal to " + minimum);
        }
    }
}
