package com.chrishsu.taiwanDivineCha.controller;

import com.chrishsu.taiwanDivineCha.constant.Role;
import com.chrishsu.taiwanDivineCha.model.User;
import com.chrishsu.taiwanDivineCha.repository.CartRepository;
import com.chrishsu.taiwanDivineCha.repository.UserRepository;
import com.chrishsu.taiwanDivineCha.security.JwtUtil;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * /api/auth/profile：首次登入填寫姓名後 isProfileCompleted 才變 true，
 * 且此旗標只由伺服器依姓名判定 (用戶端送來的值會被忽略)。
 */
@SpringBootTest
@AutoConfigureMockMvc
class ProfileControllerTest {

    private static final String EMAIL = "member@example.com";

    @Autowired private MockMvc mockMvc;
    @Autowired private UserRepository userRepository;
    @Autowired private CartRepository cartRepository;
    @Autowired private PasswordEncoder passwordEncoder;
    @Autowired private JwtUtil jwtUtil;

    private String token;

    @BeforeEach
    void setUp() {
        cartRepository.deleteAll();
        userRepository.deleteAll();

        User user = new User();
        user.setEmail(EMAIL);
        user.setPassword(passwordEncoder.encode("Passw0rd!"));
        user.setIsEmailVerified(true);
        token = jwtUtil.generateToken(userRepository.save(user));
    }

    private MockHttpServletRequestBuilder updateProfile(String body) {
        return put("/api/auth/profile")
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
                .contentType(MediaType.APPLICATION_JSON)
                .content(body);
    }

    private User reload() {
        return userRepository.findByEmail(EMAIL).orElseThrow();
    }

    @Test
    void newMemberProfileIsNotCompleted() throws Exception {
        mockMvc.perform(get("/api/auth/profile").header(HttpHeaders.AUTHORIZATION, "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.email").value(EMAIL))
                .andExpect(jsonPath("$.isProfileCompleted").value(false))
                .andExpect(jsonPath("$.role").value("USER"));
    }

    @Test
    void savingNameCompletesProfileAndTrimsIt() throws Exception {
        mockMvc.perform(updateProfile("{\"name\":\"  王小明  \",\"mobile\":\"0912345678\",\"birth\":\"1990-01-31\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.name").value("王小明"))
                .andExpect(jsonPath("$.isProfileCompleted").value(true));

        User user = reload();
        assertThat(user.getName()).isEqualTo("王小明");
        assertThat(user.getIsProfileCompleted()).isTrue();
    }

    @Test
    void blankNameLeavesProfileIncompleteEvenIfClientClaimsOtherwise() throws Exception {
        mockMvc.perform(updateProfile("{\"name\":\"   \",\"isProfileCompleted\":true}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.isProfileCompleted").value(false));

        User user = reload();
        assertThat(user.getName()).isNull();
        assertThat(user.getIsProfileCompleted()).isFalse();
    }

    @Test
    void clearingNameMarksProfileIncompleteAgain() throws Exception {
        mockMvc.perform(updateProfile("{\"name\":\"王小明\"}")).andExpect(status().isOk());
        mockMvc.perform(updateProfile("{\"name\":\"\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.isProfileCompleted").value(false));
    }

    @Test
    void roleCannotBeChangedThroughProfileUpdate() throws Exception {
        mockMvc.perform(updateProfile("{\"name\":\"王小明\",\"role\":\"ADMIN\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.role").value("USER"));

        assertThat(reload().getRole()).isEqualTo(Role.USER);
    }

    @Test
    void profileRequiresLogin() throws Exception {
        mockMvc.perform(get("/api/auth/profile")).andExpect(status().isUnauthorized());
    }
}
