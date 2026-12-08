package com.chrishsu.taiwanDivineCha.cache;

import com.chrishsu.taiwanDivineCha.model.Promotion;
import jakarta.persistence.PostPersist;
import jakarta.persistence.PostRemove;
import jakarta.persistence.PostUpdate;
import org.springframework.stereotype.Component;

/**
 * 商品、規格、促銷經由 JPA 新增 / 修改 / 刪除時，交易提交後清除對應的快取。涵蓋後台商品與規格的所有寫入
 * (新增、修改、上下架、茶品資料)、ProductSeeder / PromotionSeeder，以及之後新增的程式。
 * 不經過實體的批次 UPDATE (規格庫存) 由 InventoryService 自己清除。
 * <p>
 * 由 Hibernate 透過 Spring 的 SpringBeanContainer 建立 (Spring Boot 預設)，所以可以注入 bean。
 */
@Component
public class CacheInvalidatingEntityListener {

    private final TransactionalCaches caches;

    public CacheInvalidatingEntityListener(TransactionalCaches caches) {
        this.caches = caches;
    }

    @PostPersist
    @PostUpdate
    @PostRemove
    void changed(Object entity) {
        caches.invalidateAfterCommit(entity instanceof Promotion ? CacheNames.ACTIVE_PROMOTIONS : CacheNames.PRODUCTS);
    }
}
