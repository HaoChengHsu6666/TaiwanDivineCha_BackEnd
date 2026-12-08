package com.chrishsu.taiwanDivineCha.config;

import com.chrishsu.taiwanDivineCha.constant.Role;
import com.chrishsu.taiwanDivineCha.controller.AuthController;
import com.chrishsu.taiwanDivineCha.security.JwtAuthenticationFilter;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.authentication.AuthenticationProvider;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter;
import org.springframework.web.cors.CorsConfiguration;
import org.springframework.web.cors.CorsConfigurationSource;
import org.springframework.web.cors.UrlBasedCorsConfigurationSource;
import org.springframework.web.filter.CorsFilter;
import com.chrishsu.taiwanDivineCha.ratelimit.RateLimitFilter;
import com.chrishsu.taiwanDivineCha.ratelimit.RateLimitProperties;
import com.chrishsu.taiwanDivineCha.ratelimit.RateLimiter;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.chrishsu.taiwanDivineCha.web.Problems;

import java.util.Arrays;

@Configuration
@EnableWebSecurity
@RequiredArgsConstructor
public class SecurityConfig {

    private final JwtAuthenticationFilter jwtAuthFilter;
    private final AuthenticationProvider authenticationProvider;
    private final RateLimiter rateLimiter;
    private final RateLimitProperties rateLimitProperties;
    private final ObjectMapper objectMapper;

    /**
     * 允許跨域的前端來源 (逗號分隔，可用萬用字元，例如 https://taiwan-divine-cha-*.vercel.app 給 Vercel preview)。
     * application.properties: app.cors.allowed-origins ← CORS_ALLOWED_ORIGINS，預設等於 FRONTEND_URL。
     */
    @Value("${app.cors.allowed-origins:${app.frontend.url}}")
    private String allowedOrigins;

    @Bean
    public SecurityFilterChain filterChain(HttpSecurity http) throws Exception {
        http
                .csrf(csrf -> csrf.disable()) // 禁用 CSRF
                .cors(cors -> cors.configurationSource(corsConfigurationSource())) // 使用 CORS 配置
                .authorizeHttpRequests(auth -> auth
                        // --- 允許無需認證的公開 API 路徑 ---
                        .requestMatchers(
                                "/api/auth/login",
                                "/api/auth/register",
                                "/api/auth/validate-token",
                                "/api/auth/captcha",
                                "/api/auth/check-email",
                                "/api/auth/forgot-password",
                                "/api/auth/reset-password",       // 同時用於忘記密碼與註冊後的 Email 驗證 + 設定密碼
                                "/api/auth/validate-reset-token",
                                "/api/contactUs",
                                "/error"
                        ).permitAll()
                        // --- 商品/分類：僅 GET 公開。商品管理在 /api/admin/products；此處非 GET 一律需 ADMIN (防呆) ---
                        .requestMatchers(HttpMethod.GET, "/api/products/**", "/api/categories/**").permitAll()
                        // --- 上傳的商品圖片 (WebMvcConfig 提供 /uploads/**)：唯讀、公開 ---
                        .requestMatchers(HttpMethod.GET, "/uploads/**").permitAll()
                        // 健康檢查 (Render / Railway health check)
                        .requestMatchers(HttpMethod.GET, "/api/health").permitAll()
                        // --- Actuator：只有 health 與 info 公開 (未登入只看得到 {"status":"UP"}，ADMIN 才有細節)；
                        //     其他端點本來就不建立 (actuator.properties)，這裡再加一道：只有 ADMIN 能碰 ---
                        .requestMatchers("/actuator/health", "/actuator/health/**", "/actuator/info").permitAll()
                        .requestMatchers("/actuator", "/actuator/**").hasRole(Role.ADMIN.name())
                        // --- 超商門市查詢 (結帳選門市)：唯讀、公開 ---
                        .requestMatchers(HttpMethod.GET, "/api/stores/**").permitAll()
                        // --- 購物車計價預覽：訪客 (localStorage 購物車) 也能看到伺服器計算的優惠；有 token 時照樣辨識會員 ---
                        .requestMatchers(HttpMethod.POST, "/api/cart/preview").permitAll()
                        // --- 金流 / 物流：設定 (前台是否顯示信用卡)、綠界 server-to-server 回呼 (以 CheckMacValue 驗證)、
                        //     模擬付款頁 (只在 mock 模式，否則 404) ---
                        .requestMatchers(HttpMethod.GET, "/api/payments/config").permitAll()
                        .requestMatchers(HttpMethod.POST, "/api/payments/ecpay/notify", "/api/logistics/ecpay/notify")
                        .permitAll()
                        .requestMatchers("/api/payments/ecpay/mock/**").permitAll()
                        .requestMatchers("/api/products/**", "/api/categories/**").hasRole(Role.ADMIN.name())
                        // --- 後台管理 (訂單等)：僅 ADMIN ---
                        .requestMatchers("/api/admin/**").hasRole(Role.ADMIN.name())
                        // --- 其他所有請求都需要認證 ---
                        .anyRequest().authenticated()
                )
                // 未登入 (無 token、token 過期或無效) → 401；已登入但權限不足 → 403
                // 回應同樣是 ProblemDetail (web/Problems)，前端 AuthInterceptor 依 401 登出
                .exceptionHandling(ex -> ex
                        .authenticationEntryPoint((request, response, e) -> Problems.write(request, response,
                                objectMapper, HttpStatus.UNAUTHORIZED, Problems.UNAUTHORIZED, "請先登入，或登入已逾時請重新登入。"))
                        .accessDeniedHandler((request, response, e) -> Problems.write(request, response,
                                objectMapper, HttpStatus.FORBIDDEN, Problems.FORBIDDEN, "您沒有權限執行此操作。")))
                .sessionManagement(session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS)) // 設置為無狀態 Session
                .authenticationProvider(authenticationProvider) // 設置自定義的 AuthenticationProvider
                // 限流緊接在 CORS 之後 (429 也帶 CORS 標頭)，在解析 JWT 之前就擋下
                .addFilterAfter(new RateLimitFilter(rateLimiter, rateLimitProperties, objectMapper), CorsFilter.class)
                .addFilterBefore(jwtAuthFilter, UsernamePasswordAuthenticationFilter.class); // 在 UsernamePasswordAuthenticationFilter 前添加 JWT 過濾器

        return http.build();
    }

    @Bean
    public CorsConfigurationSource corsConfigurationSource() {
        CorsConfiguration configuration = new CorsConfiguration();
        configuration.setAllowedOriginPatterns(Arrays.stream(allowedOrigins.split(","))
                .map(String::trim)
                .filter(origin -> !origin.isEmpty())
                .toList());
        // PATCH：後台促銷 / 優惠碼的啟用切換 (前後端不同網域時預檢需要允許)
        configuration.setAllowedMethods(Arrays.asList("GET", "POST", "PUT", "PATCH", "DELETE", "OPTIONS"));
        configuration.setAllowedHeaders(Arrays.asList("Authorization", "Content-Type", "X-Requested-With", "Accept"));
        configuration.setAllowCredentials(true);
        configuration.setExposedHeaders(Arrays.asList("Authorization", AuthController.CAPTCHA_ID_HEADER));

        UrlBasedCorsConfigurationSource source = new UrlBasedCorsConfigurationSource();
        source.registerCorsConfiguration("/**", configuration);
        return source;
    }
}
