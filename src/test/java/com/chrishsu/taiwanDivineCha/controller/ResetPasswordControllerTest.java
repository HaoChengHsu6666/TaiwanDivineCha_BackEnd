package com.chrishsu.taiwanDivineCha.controller;

import com.chrishsu.taiwanDivineCha.constant.PasswordPolicy;
import com.chrishsu.taiwanDivineCha.model.User;
import com.chrishsu.taiwanDivineCha.repository.CartRepository;
import com.chrishsu.taiwanDivineCha.repository.UserRepository;
import com.chrishsu.taiwanDivineCha.service.EmailService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import java.time.LocalDateTime;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * POST /api/auth/reset-password 的密碼規則與錯誤訊息：
 * 後端規則與前端一致 (PasswordPolicy)，錯誤一律回 {message} 中文訊息，且密碼不合規時不會消耗 token。
 */
@SpringBootTest
@AutoConfigureMockMvc
class ResetPasswordControllerTest {

    private static final String EMAIL = "newbie@example.com";
    private static final String TOKEN = "verify-token-123";

    @Autowired private MockMvc mockMvc;
    @Autowired private UserRepository userRepository;
    @Autowired private CartRepository cartRepository;

    @MockBean private EmailService emailService;

    @BeforeEach
    void setUp() {
        cartRepository.deleteAll();
        userRepository.deleteAll();
    }

    private void saveUnverified(LocalDateTime expiry) {
        User user = new User();
        user.setEmail(EMAIL);
        user.setIsEmailVerified(false);
        user.setEmailVerificationToken(TOKEN);
        user.setEmailVerificationTokenExpiry(expiry);
        userRepository.save(user);
    }

    private static MockHttpServletRequestBuilder reset(String token, String password) {
        return post("/api/auth/reset-password")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"token\":\"" + token + "\",\"newPassword\":\"" + password + "\"}");
    }

    private User reload() {
        return userRepository.findByEmail(EMAIL).orElseThrow();
    }

    @Test
    void sixCharacterPasswordIsRejectedAndTokenIsKept() throws Exception {
        saveUnverified(LocalDateTime.now().plusHours(1));

        // 舊的 @Size(min = 6) 會放行到 service 才被擋，且回英文訊息；現在 DTO 就用同一套規則擋下
        mockMvc.perform(reset(TOKEN, "Ab1!xy"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value(PasswordPolicy.MESSAGE))
                .andExpect(jsonPath("$.errors.newPassword").value(PasswordPolicy.MESSAGE));

        User user = reload();
        assertThat(user.getIsEmailVerified()).isFalse();
        assertThat(user.getEmailVerificationToken()).isEqualTo(TOKEN); // 連結仍可再用
        assertThat(user.getPassword()).isNull();
    }

    @Test
    void tooLongOrDisallowedCharactersAreRejected() throws Exception {
        saveUnverified(LocalDateTime.now().plusHours(1));

        mockMvc.perform(reset(TOKEN, "Aa1!" + "a".repeat(61))) // 65 字元
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value(PasswordPolicy.MESSAGE));
        mockMvc.perform(reset(TOKEN, "Passw0rd#"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value(PasswordPolicy.MESSAGE));

        assertThat(reload().getEmailVerificationToken()).isEqualTo(TOKEN);
    }

    @Test
    void validPasswordSetsPasswordAndVerifiesEmail() throws Exception {
        saveUnverified(LocalDateTime.now().plusHours(1));

        mockMvc.perform(reset(TOKEN, "Aa1@aaaa")) // 剛好 8 字元
                .andExpect(status().isOk());

        User user = reload();
        assertThat(user.getIsEmailVerified()).isTrue();
        assertThat(user.getEmailVerificationToken()).isNull();
        assertThat(user.getPassword()).isNotNull();
    }

    @Test
    void unknownTokenReturnsChineseMessage() throws Exception {
        mockMvc.perform(reset("no-such-token", "Passw0rd!"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message", containsString("連結無效")));
    }

    @Test
    void expiredVerificationLinkPointsToForgotPassword() throws Exception {
        saveUnverified(LocalDateTime.now().minusMinutes(1));

        mockMvc.perform(reset(TOKEN, "Passw0rd!"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message", containsString("忘記密碼")));
    }

    @Test
    void otherValidationErrorsAlsoReturnMessage() throws Exception {
        mockMvc.perform(post("/api/auth/forgot-password")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"not-an-email\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("電子郵件格式不正確。"));
    }
}
