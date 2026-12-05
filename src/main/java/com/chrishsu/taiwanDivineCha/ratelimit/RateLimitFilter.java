package com.chrishsu.taiwanDivineCha.ratelimit;

import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.net.URI;
import java.util.Map;
import com.chrishsu.taiwanDivineCha.web.Problems;

/**
 * 依 {@link RateLimitRule} 對公開端點限流 (每個來源 IP 一個 bucket)。
 * 放在 Spring Security 鏈中 CorsFilter 之後，所以 429 回應也帶 CORS 標頭，跨網域的前端讀得到訊息。
 * <p>
 * 超過額度 → 429 + Retry-After，body 為 RFC 9457 ProblemDetail (application/problem+json)，
 * 另附 message (與 detail 相同) 給沿用 {message} 的前端。
 * <p>
 * 來源 IP 用 request.getRemoteAddr()：server.forward-headers-strategy=native 時 Tomcat 只信任
 * 內網 / 本機代理送來的 X-Forwarded-For (Render、Railway 的負載平衡器)，直接連線的用戶無法偽造。
 */
@Slf4j
public class RateLimitFilter extends OncePerRequestFilter {

    public static final URI PROBLEM_TYPE = URI.create("https://taiwandivinecha.example/problems/too-many-requests");

    private final RateLimiter rateLimiter;
    private final RateLimitProperties properties;
    private final ObjectMapper objectMapper;

    public RateLimitFilter(RateLimiter rateLimiter, RateLimitProperties properties, ObjectMapper objectMapper) {
        this.rateLimiter = rateLimiter;
        this.properties = properties;
        this.objectMapper = objectMapper;
    }

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        return !properties.isEnabled() || "OPTIONS".equals(request.getMethod()); // CORS 預檢不計
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        // 用容器解碼、正規化後的路徑 (與 Security 規則、Spring MVC 路由一致)。不可用原始的 getRequestURI()：
        // /api/auth/%6cogin 會被路由到登入 API，但原始字串比對不到規則 → 繞過限流
        String path = request.getServletPath() + (request.getPathInfo() != null ? request.getPathInfo() : "");
        RateLimitRule rule = RateLimitRule.match(request.getMethod(), path);
        if (rule == null) {
            chain.doFilter(request, response);
            return;
        }
        RateLimiter.Decision decision = rateLimiter.tryConsume(
                "rate:" + rule.getKey() + ":" + request.getRemoteAddr(), properties.limitFor(rule));
        if (decision.allowed()) {
            chain.doFilter(request, response);
            return;
        }
        log.info("Rate limit exceeded for {} (retry after {}s)", rule, decision.retryAfterSeconds()); // 不記 IP
        writeTooManyRequests(request, response, decision.retryAfterSeconds());
    }

    private void writeTooManyRequests(HttpServletRequest request, HttpServletResponse response, long retryAfter)
            throws IOException {
        response.setHeader(HttpHeaders.RETRY_AFTER, String.valueOf(retryAfter));
        Problems.write(request, response, objectMapper, HttpStatus.TOO_MANY_REQUESTS, PROBLEM_TYPE,
                "操作太頻繁，請於 " + humanize(retryAfter) + "後再試。", Map.of("retryAfterSeconds", retryAfter));
    }

    static String humanize(long seconds) {
        if (seconds < 60) {
            return seconds + " 秒";
        }
        long minutes = (seconds + 59) / 60;
        return minutes + " 分鐘";
    }
}
