package com.chrishsu.taiwanDivineCha.ratelimit;

import io.github.bucket4j.distributed.ExpirationAfterWriteStrategy;
import io.github.bucket4j.distributed.proxy.ProxyManager;
import io.github.bucket4j.redis.lettuce.cas.LettuceBasedProxyManager;
import io.lettuce.core.ClientOptions;
import io.lettuce.core.RedisClient;
import io.lettuce.core.RedisURI;
import io.lettuce.core.SocketOptions;
import io.lettuce.core.TimeoutOptions;
import io.lettuce.core.api.StatefulRedisConnection;
import io.lettuce.core.codec.ByteArrayCodec;
import io.lettuce.core.codec.RedisCodec;
import io.lettuce.core.codec.StringCodec;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.DisposableBean;
import org.springframework.boot.autoconfigure.data.redis.RedisProperties;

import java.time.Duration;

/**
 * Redis 版 (預設)：額度存在 Redis (key 例如 rate:login:203.0.113.5)，多台後端共用，
 * 額度回補滿後自動過期。連線在第一次使用時才建立，所以 Redis 暫時不在時應用程式照常啟動。
 * <p>
 * Redis 無法使用時 <b>放行</b> (fail-open) 並記 WARN：限流是防護層，不該因 Redis 故障讓所有人都無法登入
 * (登入另有驗證碼，驗證碼本身也存在 Redis)。log 不含 IP。
 * <p>
 * 必須「快速」放行：連線 / 指令逾時 1 秒、斷線時不排隊 (REJECT_COMMANDS、不自動重連)，
 * 失敗後 {@link #RETRY_AFTER_FAILURE} 內直接放行不再連 Redis，避免每個請求都卡在重連上。
 */
@Slf4j
public class RedisRateLimiter implements RateLimiter, DisposableBean {

    static final Duration TIMEOUT = Duration.ofSeconds(1);
    static final Duration RETRY_AFTER_FAILURE = Duration.ofSeconds(10);

    private final RedisProperties redis;
    /** 失敗後在這個時間點之前直接放行 (不連 Redis)。 */
    private volatile long skipUntil;
    private RedisClient client;
    private StatefulRedisConnection<String, byte[]> connection;
    private volatile ProxyManager<String> proxyManager;
    /** 避免 Redis 故障時每個請求都寫一行 WARN。 */
    private volatile long lastWarnAt;

    public RedisRateLimiter(RedisProperties redis) {
        this.redis = redis;
    }

    @Override
    public Decision tryConsume(String key, RateLimitProperties.Limit limit) {
        if (System.currentTimeMillis() < skipUntil) {
            return Decision.ALLOWED;
        }
        try {
            return RateLimiter.toDecision(proxyManager().builder()
                    .build(key, () -> RateLimiter.configurationFor(limit))
                    .tryConsumeAndReturnRemaining(1));
        } catch (RuntimeException ex) {
            long now = System.currentTimeMillis();
            skipUntil = now + RETRY_AFTER_FAILURE.toMillis();
            if (now - lastWarnAt > 60_000) {
                lastWarnAt = now;
                log.warn("Rate limiter unavailable, allowing requests ({})", ex.getClass().getSimpleName());
            }
            resetConnection();
            return Decision.ALLOWED;
        }
    }

    private ProxyManager<String> proxyManager() {
        ProxyManager<String> manager = proxyManager;
        if (manager == null) {
            synchronized (this) {
                if (proxyManager == null) {
                    RedisURI.Builder uri = RedisURI.builder()
                            .withHost(redis.getHost())
                            .withPort(redis.getPort())
                            .withSsl(redis.getSsl() != null && redis.getSsl().isEnabled())
                            .withTimeout(TIMEOUT);
                    if (redis.getPassword() != null && !redis.getPassword().isEmpty()) {
                        if (redis.getUsername() != null && !redis.getUsername().isEmpty()) {
                            uri.withAuthentication(redis.getUsername(), redis.getPassword().toCharArray());
                        } else {
                            uri.withPassword(redis.getPassword().toCharArray());
                        }
                    }
                    client = RedisClient.create(uri.build());
                    client.setOptions(ClientOptions.builder()
                            .autoReconnect(false) // 失敗後由 resetConnection 重建
                            .disconnectedBehavior(ClientOptions.DisconnectedBehavior.REJECT_COMMANDS)
                            .socketOptions(SocketOptions.builder().connectTimeout(TIMEOUT).build())
                            .timeoutOptions(TimeoutOptions.enabled(TIMEOUT))
                            .build());
                    connection = client.connect(RedisCodec.of(StringCodec.UTF8, ByteArrayCodec.INSTANCE));
                    proxyManager = LettuceBasedProxyManager.builderFor(connection)
                            .withExpirationStrategy(
                                    ExpirationAfterWriteStrategy.basedOnTimeForRefillingBucketUpToMax(Duration.ofSeconds(10)))
                            .build();
                }
                manager = proxyManager;
            }
        }
        return manager;
    }

    /** 連線失敗後丟掉舊連線，下一個請求重新嘗試。 */
    private synchronized void resetConnection() {
        proxyManager = null;
        closeQuietly();
    }

    private void closeQuietly() {
        try {
            if (connection != null) {
                connection.close();
            }
            if (client != null) {
                client.shutdown(Duration.ZERO, Duration.ofSeconds(1));
            }
        } catch (RuntimeException ignored) {
            // 關閉失敗不影響服務
        }
        connection = null;
        client = null;
    }

    @Override
    public synchronized void destroy() {
        closeQuietly();
    }
}
