package com.chrishsu.taiwanDivineCha.ratelimit;

import io.github.bucket4j.Bandwidth;
import io.github.bucket4j.BucketConfiguration;

/** 取一個額度。實作：{@link RedisRateLimiter} (正式)、{@link InMemoryRateLimiter} (開發 / 測試)。 */
public interface RateLimiter {

    /**
     * @param key    例如 rate:login:203.0.113.5
     * @param limit  這條規則的額度
     */
    Decision tryConsume(String key, RateLimitProperties.Limit limit);

    /** @param retryAfterSeconds 被擋下時，多久之後會回補下一個額度 (至少 1 秒) */
    record Decision(boolean allowed, long retryAfterSeconds) {
        public static final Decision ALLOWED = new Decision(true, 0);
    }

    static BucketConfiguration configurationFor(RateLimitProperties.Limit limit) {
        return BucketConfiguration.builder()
                .addLimit(Bandwidth.builder()
                        .capacity(limit.getCapacity())
                        .refillGreedy(limit.getCapacity(), limit.getPeriod())
                        .build())
                .build();
    }

    static Decision toDecision(io.github.bucket4j.ConsumptionProbe probe) {
        if (probe.isConsumed()) {
            return Decision.ALLOWED;
        }
        long seconds = (probe.getNanosToWaitForRefill() + 999_999_999L) / 1_000_000_000L;
        return new Decision(false, Math.max(1, seconds));
    }
}
