package com.chrishsu.taiwanDivineCha.bootstrap;

import com.chrishsu.taiwanDivineCha.constant.Role;
import com.chrishsu.taiwanDivineCha.model.User;
import com.chrishsu.taiwanDivineCha.repository.CartRepository;
import com.chrishsu.taiwanDivineCha.repository.UserRepository;
import com.chrishsu.taiwanDivineCha.service.EmailService;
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
import org.springframework.test.web.servlet.MockMvc;

import java.time.LocalDateTime;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * INITIAL_ADMIN_EMAIL：驗證完成時與啟動時的自動升級。設定值刻意帶大小寫與空白，確認比對不分大小寫。
 */
@SpringBootTest(properties = "app.initial-admin-email=  Boss@Example.COM ")
@AutoConfigureMockMvc
@ExtendWith(OutputCaptureExtension.class)
class InitialAdminTest {

    private static final String BOSS = "boss@example.com";
    private static final String PASSWORD = "Passw0rd!";

    @Autowired private MockMvc mockMvc;
    @Autowired private UserRepository userRepository;
    @Autowired private CartRepository cartRepository;
    @Autowired private InitialAdminRunner runner;

    @MockBean private EmailService emailService;

    @BeforeEach
    void setUp() {
        cartRepository.deleteAll();
        userRepository.deleteAll();
    }

    private User saveUser(String email, boolean verified, Role role, String verificationToken) {
        User user = new User();
        user.setEmail(email);
        user.setIsEmailVerified(verified);
        user.setRole(role);
        if (verificationToken != null) {
            user.setEmailVerificationToken(verificationToken);
            user.setEmailVerificationTokenExpiry(LocalDateTime.now().plusHours(1));
        }
        return userRepository.save(user);
    }

    private void verify(String token) throws Exception {
        mockMvc.perform(post("/api/auth/reset-password").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"token\":\"" + token + "\",\"newPassword\":\"" + PASSWORD + "\"}"))
                .andExpect(status().isOk());
    }

    private Role roleOf(String email) {
        return userRepository.findByEmail(email).orElseThrow().getRole();
    }

    // --- 完成 Email 驗證時 ---

    @Test
    void verifyingTheInitialAdminEmailPromotesIt(CapturedOutput output) throws Exception {
        User boss = saveUser("Boss@example.com", false, Role.USER, "boss-token");

        verify("boss-token");

        User reloaded = userRepository.findById(boss.getUserId()).orElseThrow();
        assertThat(reloaded.getRole()).isEqualTo(Role.ADMIN);
        assertThat(reloaded.getIsEmailVerified()).isTrue();
        assertThat(output).contains("Initial admin: promoted user " + boss.getUserId() + " to ADMIN");
        assertThat(output.toString().toLowerCase()).doesNotContain(BOSS);
    }

    @Test
    void verifyingAnyOtherEmailStaysUser() throws Exception {
        saveUser("someone@example.com", false, Role.USER, "other-token");

        verify("other-token");

        assertThat(roleOf("someone@example.com")).isEqualTo(Role.USER);
    }

    @Test
    void noPromotionOnceAnAdminExists() throws Exception {
        saveUser("existing-admin@example.com", true, Role.ADMIN, null);
        saveUser(BOSS, false, Role.USER, "boss-token");

        verify("boss-token");

        assertThat(roleOf(BOSS)).isEqualTo(Role.USER);
    }

    @Test
    void passwordResetOfAnAlreadyVerifiedAccountDoesNotPromote() throws Exception {
        User boss = saveUser(BOSS, true, Role.USER, null);
        boss.setResetPasswordToken("reset-token");
        boss.setResetPasswordExpires(LocalDateTime.now().plusMinutes(5));
        userRepository.save(boss);

        verify("reset-token");

        // 只在「完成 Email 驗證」時升級；已驗證帳號由啟動檢查處理
        assertThat(roleOf(BOSS)).isEqualTo(Role.USER);
    }

    // --- 啟動時 ---

    @Test
    void startupPromotesAnExistingVerifiedAccount(CapturedOutput output) {
        User boss = saveUser(BOSS, true, Role.USER, null);

        runner.run(null);

        assertThat(roleOf(BOSS)).isEqualTo(Role.ADMIN);
        assertThat(output).contains("promoted user " + boss.getUserId());
        assertThat(output.toString().toLowerCase()).doesNotContain(BOSS);
    }

    @Test
    void startupLeavesAnUnverifiedAccountUntilItIsVerified() throws Exception {
        saveUser(BOSS, false, Role.USER, "boss-token");

        runner.run(null);
        assertThat(roleOf(BOSS)).isEqualTo(Role.USER);

        verify("boss-token");
        assertThat(roleOf(BOSS)).isEqualTo(Role.ADMIN);
    }

    @Test
    void startupDoesNotRePromoteAfterADemotion() {
        // 後台已有其他管理員並把初始管理員降級 → 重啟後維持降級
        saveUser("other-admin@example.com", true, Role.ADMIN, null);
        saveUser(BOSS, true, Role.USER, null);

        runner.run(null);

        assertThat(roleOf(BOSS)).isEqualTo(Role.USER);
    }

    @Test
    void startupWithNoMatchingAccountDoesNothing() {
        saveUser("someone@example.com", true, Role.USER, null);

        runner.run(null);

        assertThat(roleOf("someone@example.com")).isEqualTo(Role.USER);
        assertThat(userRepository.countByRole(Role.ADMIN)).isZero();
    }

    @Test
    void blankConfigurationIsDisabled() {
        User boss = saveUser(BOSS, true, Role.USER, null);
        InitialAdminPolicy disabled = new InitialAdminPolicy(userRepository, "  ");

        assertThat(disabled.isConfigured()).isFalse();
        assertThat(disabled.promoteIfEligible(boss)).isFalse();
        assertThat(boss.getRole()).isEqualTo(Role.USER);
    }
}
