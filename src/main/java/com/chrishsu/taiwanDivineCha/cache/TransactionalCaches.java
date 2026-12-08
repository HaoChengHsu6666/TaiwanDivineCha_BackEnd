package com.chrishsu.taiwanDivineCha.cache;

import org.springframework.cache.Cache;
import org.springframework.cache.CacheManager;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.util.Map;
import java.util.Objects;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.Supplier;

/**
 * 交易安全的快取存取 (cache-aside)。三個保證：
 * <ol>
 *   <li><b>提交後才失效</b>：{@link #invalidateAfterCommit} 在交易內呼叫時，登記 TransactionSynchronization，
 *       交易成功提交後才清除 (回滾則不清：資料沒有變)。沒有交易時立即清除。</li>
 *   <li><b>不放入失效前讀到的資料</b>：每個快取有世代號，清除時加一。{@link #get} 載入前記下世代號，
 *       載入後只有世代號沒變才放入 (檢查與放入、加一與清除都在同一把鎖內)。所以「交易提交前讀到舊資料、
 *       提交並清除之後才放入」的經典競爭不會發生。</li>
 *   <li><b>不放入未提交的資料</b>：目前的交易已經改過某個快取的資料 (登記了失效) 時，這個交易內的讀取
 *       不讀也不寫該快取，直接載入 — 否則回滾後快取裡會留著從未提交的內容。</li>
 * </ol>
 * 載入函式應該回傳不可變的資料 (例如 List.copyOf)：快取中的物件會被多個請求同時讀取。
 */
@Component
public class TransactionalCaches {

    private final CacheManager cacheManager;
    private final Map<String, AtomicLong> generations = new ConcurrentHashMap<>();
    private final Object lock = new Object();

    public TransactionalCaches(CacheManager cacheManager) {
        this.cacheManager = cacheManager;
    }

    /** 命中就回傳；否則呼叫 loader 載入，並在安全時放入快取。 */
    @SuppressWarnings("unchecked")
    public <T> T get(String cacheName, Object key, Supplier<T> loader) {
        if (pendingInvalidation(cacheName) != null) {
            return loader.get(); // 這個交易改過資料：不使用快取
        }
        Cache cache = cache(cacheName);
        Cache.ValueWrapper hit = cache.get(key);
        if (hit != null) {
            return (T) hit.get();
        }
        long generation = generation(cacheName).get();
        T value = loader.get();
        // 載入的查詢可能觸發 Hibernate 自動 flush，把這個交易尚未送出的修改寫出 (並登記失效)：此時不放入
        if (value != null && pendingInvalidation(cacheName) == null) {
            synchronized (lock) {
                if (generation(cacheName).get() == generation) {
                    cache.put(key, value);
                }
            }
        }
        return value;
    }

    /** 資料已改變：交易提交後清除 (同一交易只登記一次)；沒有交易時立即清除。 */
    public void invalidateAfterCommit(String cacheName) {
        if (!TransactionSynchronizationManager.isSynchronizationActive()) {
            invalidate(cacheName);
            return;
        }
        if (pendingInvalidation(cacheName) == null) {
            TransactionSynchronizationManager.registerSynchronization(new InvalidateAfterCommit(cacheName));
        }
    }

    /** 立即清除 (並讓清除前開始的載入不會被放入)。 */
    public void invalidate(String cacheName) {
        Cache cache = cache(cacheName);
        synchronized (lock) {
            generation(cacheName).incrementAndGet();
            cache.invalidate();
        }
    }

    private Cache cache(String cacheName) {
        return Objects.requireNonNull(cacheManager.getCache(cacheName), () -> "Unknown cache " + cacheName);
    }

    private AtomicLong generation(String cacheName) {
        return generations.computeIfAbsent(cacheName, name -> new AtomicLong());
    }

    /** 目前交易中已登記的失效 (以交易為範圍：REQUIRES_NEW 的內層交易有自己的清單)。 */
    private static InvalidateAfterCommit pendingInvalidation(String cacheName) {
        if (!TransactionSynchronizationManager.isSynchronizationActive()) {
            return null;
        }
        for (TransactionSynchronization synchronization : TransactionSynchronizationManager.getSynchronizations()) {
            if (synchronization instanceof InvalidateAfterCommit pending && pending.cacheName.equals(cacheName)) {
                return pending;
            }
        }
        return null;
    }

    private final class InvalidateAfterCommit implements TransactionSynchronization {
        private final String cacheName;

        private InvalidateAfterCommit(String cacheName) {
            this.cacheName = cacheName;
        }

        @Override
        public void afterCompletion(int status) {
            if (status != STATUS_ROLLED_BACK) { // 提交 (或狀態不明時保守起見) 才清除
                invalidate(cacheName);
            }
        }
    }
}
