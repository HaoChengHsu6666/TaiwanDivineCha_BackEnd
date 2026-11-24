package com.chrishsu.taiwanDivineCha.service;

import com.chrishsu.taiwanDivineCha.model.User;
import com.chrishsu.taiwanDivineCha.repository.CartRepository;
import com.chrishsu.taiwanDivineCha.repository.UserRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.http.MediaType;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import java.time.LocalDateTime;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.startsWith;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.reset;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * 驗證信過期的帳號不再卡住：register / forgot-password 會對未驗證帳號重寄驗證信 (有冷卻時間)，
 * 並確認 log 不含 token 或 Email。EmailService 以 mock 取代，不實際寄信。
 */
@SpringBootTest
@AutoConfigureMockMvc
@ExtendWith(OutputCaptureExtension.class)
class RegistrationRecoveryTest {

    private static final String EMAIL = "stuck@example.com";
    private static final String LINK_PREFIX = "http://localhost:4200/auth/reset-password/";

    @Autowired private MockMvc mockMvc;
    @Autowired private UserRepository userRepository;
    @Autowired private CartRepository cartRepository;
    @Autowired private PasswordEncoder passwordEncoder;

    @MockBean private EmailService emailService;

    @BeforeEach
    void setUp() {
        cartRepository.deleteAll();
        userRepository.deleteAll();
        reset(emailService);
    }

    private User saveUnverified(String token, LocalDateTime expiry) {
        User user = new User();
        user.setEmail(EMAIL);
        user.setIsEmailVerified(false);
        user.setEmailVerificationToken(token);
        user.setEmailVerificationTokenExpiry(expiry);
        return userRepository.save(user);
    }

    private User reload() {
        return userRepository.findByEmail(EMAIL).orElseThrow();
    }

    private static MockHttpServletRequestBuilder json(String url, String body) {
        return post(url).contentType(MediaType.APPLICATION_JSON).content(body);
    }

    private static String emailBody() {
        return "{\"email\":\"" + EMAIL + "\"}";
    }

    // --- register ---

    @Test
    void registerNewEmailCreatesUnverifiedUserAndSendsVerification() throws Exception {
        mockMvc.perform(json("/api/auth/register", emailBody())).andExpect(status().isCreated());

        User user = reload();
        assertThat(user.getIsEmailVerified()).isFalse();
        assertThat(user.getEmailVerificationToken()).isNotBlank();
        verify(emailService).sendEmailVerificationAndSetPasswordEmail(EMAIL, LINK_PREFIX + user.getEmailVerificationToken());
    }

    @Test
    void registerVerifiedEmailStillReturnsConflict() throws Exception {
        User user = new User();
        user.setEmail(EMAIL);
        user.setIsEmailVerified(true);
        user.setPassword(passwordEncoder.encode("Passw0rd!"));
        userRepository.save(user);

        mockMvc.perform(json("/api/auth/register", emailBody())).andExpect(status().isConflict());
        verify(emailService, never()).sendEmailVerificationAndSetPasswordEmail(anyString(), anyString());
    }

    @Test
    void registerUnverifiedEmailWithExpiredLinkResendsNewLink() throws Exception {
        saveUnverified("old-token", LocalDateTime.now().minusHours(1)); // 24 小時前寄出，已過期

        mockMvc.perform(json("/api/auth/register", emailBody())).andExpect(status().isCreated());

        User user = reload();
        assertThat(user.getEmailVerificationToken()).isNotEqualTo("old-token");
        assertThat(user.getEmailVerificationTokenExpiry()).isAfter(LocalDateTime.now().plusHours(23));
        verify(emailService).sendEmailVerificationAndSetPasswordEmail(EMAIL, LINK_PREFIX + user.getEmailVerificationToken());
    }

    @Test
    void resendIsSkippedWithinCooldown() throws Exception {
        saveUnverified("fresh-token", LocalDateTime.now().plusHours(24)); // 剛剛才寄出

        mockMvc.perform(json("/api/auth/register", emailBody())).andExpect(status().isCreated());
        mockMvc.perform(json("/api/auth/forgot-password", emailBody())).andExpect(status().isOk());

        assertThat(reload().getEmailVerificationToken()).isEqualTo("fresh-token");
        verify(emailService, never()).sendEmailVerificationAndSetPasswordEmail(anyString(), anyString());
    }

    // --- forgot-password ---

    @Test
    void forgotPasswordForUnverifiedAccountSendsVerificationInsteadOfReset() throws Exception {
        saveUnverified("old-token", LocalDateTime.now().minusHours(1));

        mockMvc.perform(json("/api/auth/forgot-password", emailBody())).andExpect(status().isOk());

        User user = reload();
        assertThat(user.getResetPasswordToken()).isNull();
        verify(emailService).sendEmailVerificationAndSetPasswordEmail(EMAIL, LINK_PREFIX + user.getEmailVerificationToken());
        verify(emailService, never()).sendResetPasswordEmail(anyString(), anyString());
    }

    @Test
    void forgotPasswordForVerifiedAccountSendsResetEmail() throws Exception {
        User user = new User();
        user.setEmail(EMAIL);
        user.setIsEmailVerified(true);
        user.setPassword(passwordEncoder.encode("Passw0rd!"));
        userRepository.save(user);

        mockMvc.perform(json("/api/auth/forgot-password", emailBody())).andExpect(status().isOk());

        verify(emailService).sendResetPasswordEmail(eq(EMAIL), startsWith(LINK_PREFIX));
        verify(emailService, never()).sendEmailVerificationAndSetPasswordEmail(anyString(), anyString());
    }

    @Test
    void passwordResetEmailIsNotResentWithinCooldown() throws Exception {
        User user = new User();
        user.setEmail(EMAIL);
        user.setIsEmailVerified(true);
        user.setPassword(passwordEncoder.encode("Passw0rd!"));
        userRepository.save(user);

        mockMvc.perform(json("/api/auth/forgot-password", emailBody())).andExpect(status().isOk());
        String firstToken = reload().getResetPasswordToken();
        mockMvc.perform(json("/api/auth/forgot-password", emailBody())).andExpect(status().isOk());
        mockMvc.perform(json("/api/auth/forgot-password", emailBody())).andExpect(status().isOk());

        assertThat(reload().getResetPasswordToken()).isEqualTo(firstToken); // 第一封信的連結仍有效
        verify(emailService, times(1)).sendResetPasswordEmail(eq(EMAIL), anyString());
    }

    @Test
    void passwordResetEmailIsResentAfterCooldown() throws Exception {
        User user = new User();
        user.setEmail(EMAIL);
        user.setIsEmailVerified(true);
        user.setPassword(passwordEncoder.encode("Passw0rd!"));
        user.setResetPasswordToken("old-reset-token");
        user.setResetPasswordExpires(LocalDateTime.now().plusMinutes(8)); // 2 分鐘前寄出，已過冷卻
        userRepository.save(user);

        mockMvc.perform(json("/api/auth/forgot-password", emailBody())).andExpect(status().isOk());

        assertThat(reload().getResetPasswordToken()).isNotEqualTo("old-reset-token");
        verify(emailService).sendResetPasswordEmail(eq(EMAIL), startsWith(LINK_PREFIX));
    }

    @Test
    void resentLinkCompletesVerificationAndOldLinkNoLongerWorks() throws Exception {
        saveUnverified("old-token", LocalDateTime.now().minusHours(1));
        mockMvc.perform(json("/api/auth/forgot-password", emailBody())).andExpect(status().isOk());
        String newToken = reload().getEmailVerificationToken();

        mockMvc.perform(json("/api/auth/reset-password", "{\"token\":\"old-token\",\"newPassword\":\"Passw0rd!\"}"))
                .andExpect(status().isBadRequest());
        mockMvc.perform(json("/api/auth/reset-password", "{\"token\":\"" + newToken + "\",\"newPassword\":\"Passw0rd!\"}"))
                .andExpect(status().isOk());

        User user = reload();
        assertThat(user.getIsEmailVerified()).isTrue();
        assertThat(user.getEmailVerificationToken()).isNull();
        assertThat(passwordEncoder.matches("Passw0rd!", user.getPassword())).isTrue();
    }

    // --- log hygiene ---

    @Test
    void logsContainNeitherTokensNorEmailAddresses(CapturedOutput output) throws Exception {
        saveUnverified("old-token", LocalDateTime.now().minusHours(1));
        mockMvc.perform(json("/api/auth/forgot-password", emailBody())).andExpect(status().isOk());
        String newToken = reload().getEmailVerificationToken();
        mockMvc.perform(json("/api/auth/reset-password", "{\"token\":\"" + newToken + "\",\"newPassword\":\"Passw0rd!\"}"))
                .andExpect(status().isOk());
        mockMvc.perform(json("/api/auth/reset-password", "{\"token\":\"unknown-token-123\",\"newPassword\":\"Passw0rd!\"}"))
                .andExpect(status().isBadRequest());
        mockMvc.perform(json("/api/auth/forgot-password", "{\"email\":\"nobody@example.com\"}"))
                .andExpect(status().isOk());

        assertThat(output.getAll())
                .contains("Verification email issued for user") // 確認 log 確實有被擷取
                .doesNotContain(newToken)
                .doesNotContain("unknown-token-123")
                .doesNotContain(EMAIL)
                .doesNotContain("nobody@example.com");
    }
}
