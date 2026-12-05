package com.chrishsu.taiwanDivineCha.ratelimit;

import io.github.bucket4j.Bucket;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 單機記憶體版 (app.rate-limit.store=memory)：測試與沒有 Redis 的本機開發用。
 * 多台後端時每台各算各的，重啟就清空，所以正式環境請用 Redis。
 */
public class InMemoryRateLimiter implements RateLimiter {

    /** 防止大量不同 IP 撐爆記憶體：超過就整個清掉 (只影響限流精準度)。 */
    private static final int MAX_KEYS = 100_000;

    private final Map<String, Bucket> buckets = new ConcurrentHashMap<>();

    @Override
    public Decision tryConsume(String key, RateLimitProperties.Limit limit) {
        if (buckets.size() > MAX_KEYS) {
            buckets.clear();
        }
        Bucket bucket = buckets.computeIfAbsent(key, k -> Bucket.builder()
                .addLimit(RateLimiter.configurationFor(limit).getBandwidths()[0])
                .build());
        return RateLimiter.toDecision(bucket.tryConsumeAndReturnRemaining(1));
    }

    /** 測試用：清空所有額度。 */
    public void reset() {
        buckets.clear();
    }
}
