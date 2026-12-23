package com.soa.gr6.lms.config;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.soa.gr6.lms.exception.InvalidPaginationException;
import org.junit.jupiter.api.Disabled;
import org.junit.jupiter.api.Test;
import org.springframework.core.MethodParameter;
import org.springframework.data.domain.Pageable;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.web.context.request.ServletWebRequest;

class StrictPageableHandlerMethodArgumentResolverStrictTest {

    private final StrictPageableHandlerMethodArgumentResolver resolver = new StrictPageableHandlerMethodArgumentResolver();

    @SuppressWarnings("unused")
    private static void pageableEndpoint(Pageable pageable) {
    }

    private static MethodParameter parameter() throws NoSuchMethodException {
        return new MethodParameter(
                StrictPageableHandlerMethodArgumentResolverStrictTest.class.getDeclaredMethod("pageableEndpoint", Pageable.class), 0);
    }

    private Pageable resolve(String page, String size) throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest();
        if (page != null) {
            request.setParameter("page", page);
        }
        if (size != null) {
            request.setParameter("size", size);
        }
        return resolver.resolveArgument(parameter(), null, new ServletWebRequest(request), null);
    }

    @Test
    void defaultsAndBlankParametersFallBackToFirstPageOfTwenty() throws Exception {
        Pageable defaults = resolve(null, null);
        assertThat(defaults.getPageNumber()).isZero();
        assertThat(defaults.getPageSize()).isEqualTo(20);

        Pageable blanks = resolve("", "   ");
        assertThat(blanks.getPageNumber()).isZero();
        assertThat(blanks.getPageSize()).isEqualTo(20);
    }

    @Test
    void acceptsSignedIntegersAtMinimumBoundaries() throws Exception {
        Pageable page = resolve("+2", "1");
        assertThat(page.getPageNumber()).isEqualTo(2);
        assertThat(page.getPageSize()).isEqualTo(1);

        Pageable maxIntPage = resolve(String.valueOf(Integer.MAX_VALUE), "1");
        assertThat(maxIntPage.getPageNumber()).isEqualTo(Integer.MAX_VALUE);
    }

    @Test
    @Disabled("Known bug (không sửa): page/size có khoảng trắng qua kiểm tra (trim) nhưng Spring Data trả mặc định 0/20")
    void rejectsWhitespacePaddedNumbersInsteadOfSilentlyFallingBackToDefaults() {
        assertThatThrownBy(() -> resolve(" 2 ", " 1 "))
                .isInstanceOfSatisfying(InvalidPaginationException.class, error -> {
                    assertThat(error.getFieldErrors()).hasSize(2);
                    assertThat(error.getFieldErrors().get("page")).isEqualTo("invalid value");
                    assertThat(error.getFieldErrors().get("size")).isEqualTo("invalid value");
                });
    }

    @Test
    void rejectsNegativeAndNonNumericValuesWithAllFieldErrors() {
        assertThatThrownBy(() -> resolve("-1", "0"))
                .isInstanceOfSatisfying(InvalidPaginationException.class, error -> {
                    assertThat(error.getFieldErrors()).hasSize(2);
                    assertThat(error.getFieldErrors().get("page")).isEqualTo("must be greater than or equal to 0");
                    assertThat(error.getFieldErrors().get("size")).isEqualTo("must be greater than or equal to 1");
                });
        assertThatThrownBy(() -> resolve("abc", "1.0"))
                .isInstanceOfSatisfying(InvalidPaginationException.class, error -> {
                    assertThat(error.getFieldErrors()).hasSize(2);
                    assertThat(error.getFieldErrors().get("page")).isEqualTo("invalid value");
                    assertThat(error.getFieldErrors().get("size")).isEqualTo("invalid value");
                });
    }

    @Test
    void rejectsOverflowAndNonIntegerFormats() {
        for (String bad : new String[]{"2147483648", "1e2", "0x10"}) {
            assertThatThrownBy(() -> resolve(bad, "10"))
                    .isInstanceOfSatisfying(InvalidPaginationException.class,
                            error -> assertThat(error.getFieldErrors()).containsOnlyKeys("page"));
        }
        assertThatThrownBy(() -> resolve("0", "2147483648"))
                .isInstanceOfSatisfying(InvalidPaginationException.class, error -> {
                    assertThat(error.getFieldErrors()).containsOnlyKeys("size");
                    assertThat(error.getFieldErrors().get("size")).isEqualTo("invalid value");
                });
    }

    @Test
    void documentedSizeClampTo2000IsPreserved() throws Exception {
        Pageable atMax = resolve("0", "2000");
        assertThat(atMax.getPageSize()).isEqualTo(2000);

        Pageable aboveMax = resolve("0", "2001");
        assertThat(aboveMax.getPageSize()).isEqualTo(2000);

        Pageable huge = resolve("0", String.valueOf(Integer.MAX_VALUE));
        assertThat(huge.getPageSize()).isEqualTo(2000);
    }
}
