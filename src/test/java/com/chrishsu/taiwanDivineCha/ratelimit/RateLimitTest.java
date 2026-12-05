package com.chrishsu.taiwanDivineCha.ratelimit;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.data.redis.RedisProperties;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import java.time.Duration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.options;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * 公開端點的限流：每個 IP 各自計算、超過 → 429 ProblemDetail + Retry-After (帶 CORS 標頭)、
 * 未列入的端點與 CORS 預檢不受影響、Redis 無法連線時放行。
 */
@SpringBootTest
@AutoConfigureMockMvc
@TestPropertySource(properties = {
        "app.rate-limit.enabled=true",
        "app.rate-limit.limits.login.capacity=3",
        "app.rate-limit.limits.login.period=1h",
        "app.rate-limit.limits.contact.capacity=2", // 只覆寫 capacity，period 沿用預設 1 小時
})
class RateLimitTest {

    private static final String ORIGIN = "http://localhost:4200";

    @Autowired private MockMvc mockMvc;
    @Autowired private RateLimiter rateLimiter;
    @Autowired private RateLimitProperties properties;

    @BeforeEach
    void reset() {
        ((InMemoryRateLimiter) rateLimiter).reset();
    }

    private static MockHttpServletRequestBuilder from(MockHttpServletRequestBuilder builder, String ip) {
        return builder.with(request -> {
            request.setRemoteAddr(ip);
            return request;
        });
    }

    private MockHttpServletRequestBuilder login(String ip) {
        // 沒有驗證碼 → 401 (不會碰到 Redis)；重點是有沒有被限流擋下
        return from(post("/api/auth/login"), ip).header(HttpHeaders.ORIGIN, ORIGIN)
                .contentType(MediaType.APPLICATION_JSON).content("{}");
    }

    /** 路徑變形 (百分比編碼的字母、結尾斜線) 不可繞過限流：比對的是容器解碼後的路徑，與 Spring MVC 路由一致。 */
    @Test
    void encodedPathVariantsCannotBypassTheLimit() throws Exception {
        String[] variants = {"/api/auth/%6cogin", "/api/auth/login/", "/api/auth/%6C%6F%67%69%6E"};
        for (String path : variants) {
            mockMvc.perform(from(post(java.net.URI.create(path)), "203.0.113.77")
                            .contentType(MediaType.APPLICATION_JSON).content("{}"))
                    .andExpect(status().is(not(429)))
                    .andExpect(status().is(not(404))); // 確實打到登入 API
        }
        mockMvc.perform(from(post(java.net.URI.create("/api/auth/%6cogin")), "203.0.113.77")
                        .contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isTooManyRequests());
    }

    @Test
    void loginIsLimitedPerIpWithProblemDetailAndRetryAfter() throws Exception {
        for (int i = 0; i < 3; i++) {
            mockMvc.perform(login("203.0.113.5")).andExpect(status().is(not(429)));
        }

        mockMvc.perform(login("203.0.113.5"))
                .andExpect(status().isTooManyRequests())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(header().exists(HttpHeaders.RETRY_AFTER))
                .andExpect(header().string(HttpHeaders.ACCESS_CONTROL_ALLOW_ORIGIN, ORIGIN)) // 前端讀得到訊息
                .andExpect(jsonPath("$.status").value(429))
                .andExpect(jsonPath("$.title").value("請求過於頻繁"))
                .andExpect(jsonPath("$.detail", containsString("操作太頻繁")))
                .andExpect(jsonPath("$.message", containsString("分鐘後再試")))
                .andExpect(jsonPath("$.instance").value("/api/auth/login"))
                .andExpect(jsonPath("$.retryAfterSeconds").isNumber());

        // 其他 IP 不受影響；其他受限端點各自計算
        mockMvc.perform(login("198.51.100.7")).andExpect(status().is(not(429)));
        mockMvc.perform(from(get("/api/auth/captcha"), "203.0.113.5"))
                .andExpect(status().is(not(429)));
    }

    @Test
    void contactFormUsesOverriddenCapacityAndDefaultPeriod() throws Exception {
        assertThat(properties.limitFor(RateLimitRule.CONTACT).getPeriod()).isEqualTo(Duration.ofHours(1));
        for (int i = 0; i < 2; i++) {
            mockMvc.perform(from(post("/api/contactUs"), "203.0.113.9").contentType(MediaType.APPLICATION_JSON).content("{}"))
                    .andExpect(status().isBadRequest());
        }
        mockMvc.perform(from(post("/api/contactUs"), "203.0.113.9").contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isTooManyRequests())
                .andExpect(header().string(HttpHeaders.RETRY_AFTER, not("0")));
    }

    @Test
    void otherEndpointsAndPreflightAreNeverLimited() throws Exception {
        for (int i = 0; i < 10; i++) {
            mockMvc.perform(from(get("/api/products"), "203.0.113.20")).andExpect(status().isOk());
            mockMvc.perform(from(options("/api/auth/login"), "203.0.113.20")
                            .header(HttpHeaders.ORIGIN, ORIGIN)
                            .header(HttpHeaders.ACCESS_CONTROL_REQUEST_METHOD, "POST"))
                    .andExpect(status().isOk());
        }
        mockMvc.perform(login("203.0.113.20")).andExpect(status().is(not(429))); // 預檢沒有用掉額度
    }

    @Test
    void redisLimiterFailsOpenWhenRedisIsDown() {
        RedisProperties unreachable = new RedisProperties();
        unreachable.setHost("127.0.0.1");
        unreachable.setPort(1); // 沒有服務 → 立即拒絕連線
        unreachable.setTimeout(Duration.ofMillis(500));
        RedisRateLimiter limiter = new RedisRateLimiter(unreachable);
        try {
            RateLimitProperties.Limit oneShot = new RateLimitProperties.Limit(1, Duration.ofHours(1));
            assertThat(limiter.tryConsume("rate:test:x", oneShot).allowed()).isTrue();
            assertThat(limiter.tryConsume("rate:test:x", oneShot).allowed()).isTrue(); // 照樣放行，不會丟例外
        } finally {
            limiter.destroy();
        }
    }

    /** Redis 卡住 (接受連線但不回應) 時也要在約 1 秒內放行，之後 10 秒內直接放行不再嘗試。 */
    @Test
    void redisLimiterFailsOpenQuicklyWhenRedisHangs() throws Exception {
        try (java.net.ServerSocket blackhole = new java.net.ServerSocket(0, 50,
                java.net.InetAddress.getLoopbackAddress())) {
            Thread acceptor = new Thread(() -> {
                java.util.List<java.net.Socket> held = new java.util.ArrayList<>();
                try {
                    while (!blackhole.isClosed()) {
                        held.add(blackhole.accept()); // 接受但永遠不回應
                    }
                } catch (java.io.IOException ignored) {
                    // 測試結束關閉
                }
            });
            acceptor.setDaemon(true);
            acceptor.start();

            RedisProperties hanging = new RedisProperties();
            hanging.setHost("127.0.0.1");
            hanging.setPort(blackhole.getLocalPort());
            RedisRateLimiter limiter = new RedisRateLimiter(hanging);
            try {
                RateLimitProperties.Limit oneShot = new RateLimitProperties.Limit(1, Duration.ofHours(1));
                long start = System.nanoTime();
                assertThat(limiter.tryConsume("rate:test:hang", oneShot).allowed()).isTrue();
                assertThat(Duration.ofNanos(System.nanoTime() - start)).isLessThan(Duration.ofSeconds(5));

                start = System.nanoTime();
                assertThat(limiter.tryConsume("rate:test:hang", oneShot).allowed()).isTrue();
                assertThat(Duration.ofNanos(System.nanoTime() - start)).as("skips Redis after a failure")
                        .isLessThan(Duration.ofMillis(100));
            } finally {
                limiter.destroy();
            }
        }
    }

    @Test
    void retryAfterIsHumanized() {
        assertThat(RateLimitFilter.humanize(45)).isEqualTo("45 秒");
        assertThat(RateLimitFilter.humanize(61)).isEqualTo("2 分鐘");
        assertThat(RateLimitRule.match("POST", "/api/auth/login/")).isEqualTo(RateLimitRule.LOGIN);
        assertThat(RateLimitRule.match("GET", "/api/auth/login")).isNull();
    }
}
