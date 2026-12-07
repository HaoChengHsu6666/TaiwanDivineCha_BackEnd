package com.chrishsu.taiwanDivineCha.ratelimit;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;

import java.time.Duration;
import java.util.EnumMap;
import java.util.Map;

/**
 * 限流設定 (app.rate-limit.*)。每條規則是「period 內最多 capacity 次」，額度隨時間平均回補 (token bucket)。
 * 例如 app.rate-limit.limits.login.capacity=20、app.rate-limit.limits.login.period=10m 可覆寫登入的額度。
 */
@Data
@ConfigurationProperties(prefix = "app.rate-limit")
public class RateLimitProperties {

    /** RATE_LIMIT_ENABLED；測試設定關閉 (由 RateLimitTest 個別開啟)。 */
    private boolean enabled = true;

    /** redis (正式：多台後端共用額度) 或 memory (單機開發 / 測試，重啟即清空)。RATE_LIMIT_STORE。 */
    private String store = "redis";

    private Map<RateLimitRule, Limit> limits = defaults();

    /** 只覆寫 capacity 或 period 其中一項時，另一項沿用預設值。 */
    public Limit limitFor(RateLimitRule rule) {
        Limit fallback = defaults().get(rule);
        Limit configured = limits.get(rule);
        if (configured == null) {
            return fallback;
        }
        return new Limit(configured.getCapacity() > 0 ? configured.getCapacity() : fallback.getCapacity(),
                configured.getPeriod() != null && !configured.getPeriod().isZero() ? configured.getPeriod() : fallback.getPeriod());
    }

    private static Map<RateLimitRule, Limit> defaults() {
        Map<RateLimitRule, Limit> map = new EnumMap<>(RateLimitRule.class);
        map.put(RateLimitRule.LOGIN, new Limit(10, Duration.ofMinutes(5)));          // 每 5 分鐘 10 次
        map.put(RateLimitRule.CAPTCHA, new Limit(30, Duration.ofMinutes(5)));        // 換驗證碼也算
        map.put(RateLimitRule.REGISTER, new Limit(5, Duration.ofHours(1)));          // 每次都會寄信
        map.put(RateLimitRule.FORGOT_PASSWORD, new Limit(5, Duration.ofHours(1)));   // 每次都可能寄信
        map.put(RateLimitRule.CONTACT, new Limit(5, Duration.ofHours(1)));
        map.put(RateLimitRule.CART_PREVIEW, new Limit(120, Duration.ofMinutes(5))); // 購物車頁每次改數量都會預覽
        return map;
    }

    @Data
    public static class Limit {
        private int capacity;
        private Duration period;

        public Limit() {
        }

        public Limit(int capacity, Duration period) {
            this.capacity = capacity;
            this.period = period;
        }
    }
}
