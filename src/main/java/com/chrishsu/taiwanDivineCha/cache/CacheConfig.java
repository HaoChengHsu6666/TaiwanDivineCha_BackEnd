package com.chrishsu.taiwanDivineCha.cache;

import com.github.benmanes.caffeine.cache.Caffeine;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.cache.CacheManager;
import org.springframework.cache.caffeine.CaffeineCacheManager;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.time.Duration;
import java.util.List;

/**
 * Caffeine 本機快取。Render 免費方案只有 512 MB：每個快取都有筆數上限 (每筆是一整份清單，只會有一兩筆)，
 * 也有存活時間 — 程式中的寫入都會立刻失效 (見 {@link TransactionalCaches})，存活時間只是直接改資料庫時的保險。
 * <p>
 * 只允許下面登記的快取 (靜態模式)，不會意外產生沒有上限的快取。不使用 {@code @Cacheable}：讀取一律經過
 * TransactionalCaches，才有「提交後才失效」與「失效期間載入的舊資料不放入快取」的保證。
 */
@Configuration
public class CacheConfig {

    @Bean
    public CacheManager cacheManager(@Value("${app.cache.products.ttl:10m}") Duration productsTtl,
                                     @Value("${app.cache.promotions.ttl:5m}") Duration promotionsTtl) {
        CaffeineCacheManager manager = new CaffeineCacheManager();
        manager.setAllowNullValues(false);
        manager.setCacheNames(List.of(CacheNames.PRODUCTS, CacheNames.ACTIVE_PROMOTIONS)); // 靜態：其他名稱回傳 null
        manager.registerCustomCache(CacheNames.PRODUCTS, Caffeine.newBuilder()
                .maximumSize(16).expireAfterWrite(productsTtl).recordStats().build());
        manager.registerCustomCache(CacheNames.ACTIVE_PROMOTIONS, Caffeine.newBuilder()
                .maximumSize(4).expireAfterWrite(promotionsTtl).recordStats().build());
        return manager;
    }
}
