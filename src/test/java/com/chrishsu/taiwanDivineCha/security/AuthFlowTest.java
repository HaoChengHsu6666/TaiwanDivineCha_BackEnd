package com.chrishsu.taiwanDivineCha.security;

import com.chrishsu.taiwanDivineCha.model.User;
import com.chrishsu.taiwanDivineCha.repository.CartRepository;
import com.chrishsu.taiwanDivineCha.repository.UserRepository;
import com.chrishsu.taiwanDivineCha.service.AuthService;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.SignatureAlgorithm;
import io.jsonwebtoken.io.Decoders;
import io.jsonwebtoken.security.Keys;
import jakarta.servlet.http.Cookie;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import java.util.Date;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.hamcrest.Matchers.emptyOrNullString;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.BDDMockito.given;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * 登入錯誤處理與 JWT 驗證的端到端測試 (H2 真實使用者 + 真實 Security filter chain)。
 * AuthService 只 mock 驗證碼部分；/api/auth/profile 會呼叫 AuthService，因此用 /api/cart 做受保護端點。
 */
@SpringBootTest
@AutoConfigureMockMvc
class AuthFlowTest {

    private static final String VERIFIED_EMAIL = "verified@example.com";
    private static final String UNVERIFIED_EMAIL = "unverified@example.com";
    private static final String PASSWORD = "Passw0rd!";
    private static final String GOOD_CAPTCHA = "ABCD";

    @Autowired private MockMvc mockMvc;
    @Autowired private UserRepository userRepository;
    @Autowired private CartRepository cartRepository;
    @Autowired private PasswordEncoder passwordEncoder;
    @Autowired private JwtUtil jwtUtil;

    @MockBean private AuthService authService;

    @Value("${jwt.secret}")
    private String jwtSecret;

    @BeforeEach
    void setUp() {
        cartRepository.deleteAll(); // GET /api/cart 會自動建立購物車，需先刪除才能刪使用者
        userRepository.deleteAll();

        User verified = new User();
        verified.setEmail(VERIFIED_EMAIL);
        verified.setPassword(passwordEncoder.encode(PASSWORD));
        verified.setIsEmailVerified(true);
        userRepository.save(verified);

        // 剛註冊、尚未點驗證信：未驗證且沒有密碼
        User unverified = new User();
        unverified.setEmail(UNVERIFIED_EMAIL);
        unverified.setIsEmailVerified(false);
        userRepository.save(unverified);

        given(authService.validateCaptcha(anyString(), anyString())).willReturn(false);
        given(authService.validateCaptcha(anyString(), eq(GOOD_CAPTCHA))).willReturn(true);
    }

    private MockHttpServletRequestBuilder login(String email, String password, String captcha) {
        String body = """
                {"email":"%s","password":"%s","captcha":"%s"}
                """.formatted(email, password, captcha);
        return post("/api/auth/login")
                .cookie(new Cookie("captchaId", "test-captcha-id"))
                .contentType(MediaType.APPLICATION_JSON)
                .content(body);
    }

    private String tokenFor(String email) {
        return jwtUtil.generateToken(userRepository.findByEmail(email).orElseThrow());
    }

    private String expiredTokenFor(String email) {
        long now = System.currentTimeMillis();
        return Jwts.builder()
                .setSubject(email)
                .setIssuedAt(new Date(now - 2 * 3_600_000L))
                .setExpiration(new Date(now - 3_600_000L))
                .signWith(Keys.hmacShaKeyFor(Decoders.BASE64.decode(jwtSecret)), SignatureAlgorithm.HS256)
                .compact();
    }

    private static String bearer(String token) {
        return "Bearer " + token;
    }

    // --- Login error handling ---

    @Test
    void captchaIdTravelsInHeaderAndLoginBodyForCrossOriginDeployments() throws Exception {
        given(authService.generateCaptcha()).willReturn(java.util.Map.of("captchaId", "header-captcha-id", "base64Image", "data:image/png;base64,AAAA"));
        given(authService.validateCaptcha(eq("header-captcha-id"), eq(GOOD_CAPTCHA))).willReturn(true);

        mockMvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get("/api/auth/captcha")
                        .header("Origin", "http://localhost:4200"))
                .andExpect(status().isOk())
                .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.header()
                        .string("X-Captcha-Id", "header-captcha-id"))
                .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.header()
                        .string("Access-Control-Expose-Headers", org.hamcrest.Matchers.containsString("X-Captcha-Id")));

        // 沒有 cookie (跨網域時瀏覽器不會送)，只靠請求本文的 captchaId 也能登入
        mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"email":"%s","password":"%s","captcha":"%s","captchaId":"header-captcha-id"}
                                """.formatted(VERIFIED_EMAIL, PASSWORD, GOOD_CAPTCHA)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.token").exists());
    }

    @Test
    void loginSucceedsWithCorrectCredentials() throws Exception {
        mockMvc.perform(login(VERIFIED_EMAIL, PASSWORD, GOOD_CAPTCHA))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.token", not(emptyOrNullString())))
                .andExpect(jsonPath("$.isProfileCompleted").value(false)) // 尚未填姓名 → 前端導向個人中心
                .andExpect(jsonPath("$.role").value("USER")); // 前端據此決定是否顯示後台入口
    }

    @Test
    void loginReportsCompletedProfile() throws Exception {
        User user = userRepository.findByEmail(VERIFIED_EMAIL).orElseThrow();
        user.setName("王小明");
        user.setIsProfileCompleted(true);
        userRepository.save(user);

        mockMvc.perform(login(VERIFIED_EMAIL, PASSWORD, GOOD_CAPTCHA))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.isProfileCompleted").value(true));
    }

    @Test
    void wrongPasswordReturns401NotServerError() throws Exception {
        mockMvc.perform(login(VERIFIED_EMAIL, "Wrong0rd!", GOOD_CAPTCHA))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.message").value("電子郵件或密碼錯誤。"));
    }

    @Test
    void unknownEmailReturnsSameMessageAsWrongPassword() throws Exception {
        mockMvc.perform(login("nobody@example.com", PASSWORD, GOOD_CAPTCHA))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.message").value("電子郵件或密碼錯誤。"));
    }

    @Test
    void unverifiedAccountReturns403WithVerificationHint() throws Exception {
        mockMvc.perform(login(UNVERIFIED_EMAIL, PASSWORD, GOOD_CAPTCHA))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.message", containsString("Email 驗證")));
    }

    @Test
    void wrongCaptchaReturns401() throws Exception {
        mockMvc.perform(login(VERIFIED_EMAIL, PASSWORD, "ZZZZ"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.message", containsString("驗證碼")));
    }

    // --- JWT handling ---

    @Test
    void validTokenAccessesProtectedEndpoint() throws Exception {
        mockMvc.perform(get("/api/cart").header(HttpHeaders.AUTHORIZATION, bearer(tokenFor(VERIFIED_EMAIL))))
                .andExpect(status().isOk());
    }

    @Test
    void expiredTokenOnProtectedEndpointReturns401() throws Exception {
        mockMvc.perform(get("/api/cart").header(HttpHeaders.AUTHORIZATION, bearer(expiredTokenFor(VERIFIED_EMAIL))))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void malformedTokenOnProtectedEndpointReturns401() throws Exception {
        mockMvc.perform(get("/api/cart").header(HttpHeaders.AUTHORIZATION, bearer("not-a-jwt")))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void tokenOfDeletedUserReturns401() throws Exception {
        String token = tokenFor(VERIFIED_EMAIL);
        cartRepository.deleteAll();
        userRepository.deleteAll();
        mockMvc.perform(get("/api/cart").header(HttpHeaders.AUTHORIZATION, bearer(token)))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void expiredTokenDoesNotBreakPublicEndpoints() throws Exception {
        mockMvc.perform(get("/api/products").header(HttpHeaders.AUTHORIZATION, bearer(expiredTokenFor(VERIFIED_EMAIL))))
                .andExpect(status().isOk());
    }

    @Test
    void expiredTokenDoesNotBlockLogin() throws Exception {
        mockMvc.perform(login(VERIFIED_EMAIL, PASSWORD, GOOD_CAPTCHA)
                        .header(HttpHeaders.AUTHORIZATION, bearer(expiredTokenFor(VERIFIED_EMAIL))))
                .andExpect(status().isOk());
    }

    // --- validate-token actually validates ---

    @Test
    void validateTokenReflectsTokenState() throws Exception {
        mockMvc.perform(post("/api/auth/validate-token")
                        .header(HttpHeaders.AUTHORIZATION, bearer(tokenFor(VERIFIED_EMAIL))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.isValid").value(true));

        mockMvc.perform(post("/api/auth/validate-token")
                        .header(HttpHeaders.AUTHORIZATION, bearer(expiredTokenFor(VERIFIED_EMAIL))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.isValid").value(false));

        mockMvc.perform(post("/api/auth/validate-token"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.isValid").value(false));
    }
}
