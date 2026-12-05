package com.chrishsu.taiwanDivineCha.ratelimit;

import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.autoconfigure.data.redis.RedisProperties;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.util.Locale;

/** 依 app.rate-limit.store 選擇限流的存放位置。RateLimitFilter 由 SecurityConfig 放進安全鏈 (不註冊為一般 servlet filter)。 */
@Slf4j
@Configuration
@EnableConfigurationProperties(RateLimitProperties.class)
public class RateLimitConfig {

    @Bean
    public RateLimiter rateLimiter(RateLimitProperties properties, RedisProperties redisProperties) {
        String store = properties.getStore() == null ? "redis" : properties.getStore().trim().toLowerCase(Locale.ROOT);
        return switch (store) {
            case "redis" -> new RedisRateLimiter(redisProperties);
            case "memory" -> {
                log.warn("Rate limiting uses in-memory buckets (app.rate-limit.store=memory): "
                        + "limits are per instance and reset on restart. Use redis in production.");
                yield new InMemoryRateLimiter();
            }
            default -> throw new IllegalStateException(
                    "Unknown app.rate-limit.store '" + properties.getStore() + "' (expected redis or memory)");
        };
    }
}
