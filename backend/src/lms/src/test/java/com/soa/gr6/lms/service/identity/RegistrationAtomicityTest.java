package com.soa.gr6.lms.service.identity;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;

import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.mail.MailSendException;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.mail.javamail.MimeMessagePreparator;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

import com.soa.gr6.lms.repository.EmailVerificationChallengeRepository;
import com.soa.gr6.lms.repository.UserRepository;

/**
 * F-01: đăng ký phải nguyên tử với việc gửi email xác thực — SMTP lỗi thì không được để lại
 * user đã commit (nếu không, lần đăng ký lại nhận 409 cho một tài khoản không thể đăng nhập).
 *
 * <p>Cần PostgreSQL thật và biến {@code LMS_IT=true}; không có thì test bị skip như các IT khác.
 */
@EnabledIfEnvironmentVariable(named = "LMS_IT", matches = "true")
@SpringBootTest
class RegistrationAtomicityTest {

    @Autowired
    private AuthService authService;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private EmailVerificationChallengeRepository challengeRepository;

    @MockitoBean
    private JavaMailSender mailSender;

    @Test
    void mailDeliveryFailureRollsBackUserAndChallenge() {
        String email = "atomic-" + UUID.randomUUID() + "@lms.local";
        long challengesBefore = challengeRepository.count();
        doThrow(new MailSendException("smtp down"))
                .when(mailSender).send(any(MimeMessagePreparator.class));

        assertThatThrownBy(() -> authService.register(email, "Secret123!", "Atomic Test"))
                .isInstanceOf(EmailVerificationDeliveryException.class);

        assertThat(userRepository.findByEmail(email)).isEmpty();
        assertThat(challengeRepository.count()).isEqualTo(challengesBefore);
    }
}
