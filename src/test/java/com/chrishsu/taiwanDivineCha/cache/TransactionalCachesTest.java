package com.chrishsu.taiwanDivineCha.cache;

import org.junit.jupiter.api.Test;
import org.springframework.cache.caffeine.CaffeineCacheManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.AbstractPlatformTransactionManager;
import org.springframework.transaction.support.DefaultTransactionStatus;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.util.concurrent.CompletableFuture;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * TransactionalCaches 的三個保證 (不需 Spring 容器，用一個不連資料庫的交易管理器)：
 * 提交後才失效、回滾不失效；失效期間載入的舊資料不放入快取；交易內有未提交的修改時不讀也不寫快取。
 */
class TransactionalCachesTest {

    private static final String CACHE = "c";

    private final TransactionalCaches caches = new TransactionalCaches(new CaffeineCacheManager(CACHE));
    private final TransactionTemplate tx = new TransactionTemplate(new NoDatabaseTransactionManager());

    @Test
    void loadsOnceThenServesFromTheCache() {
        AtomicInteger loads = new AtomicInteger();
        assertThat(caches.get(CACHE, "k", () -> "v" + loads.incrementAndGet())).isEqualTo("v1");
        assertThat(caches.get(CACHE, "k", () -> "v" + loads.incrementAndGet())).isEqualTo("v1");
        assertThat(loads).hasValue(1);
    }

    /** 經典競爭：讀取者在寫入提交前讀到舊資料，寫入提交並清除之後才要放入 → 不可放入。 */
    @Test
    void aValueLoadedBeforeAnInvalidationIsNotCached() {
        String stale = caches.get(CACHE, "k", () -> {
            caches.invalidate(CACHE); // 載入期間：另一個交易提交並清除了快取
            return "stale";
        });
        assertThat(stale).isEqualTo("stale");                         // 這次照樣回傳
        assertThat(caches.get(CACHE, "k", () -> "fresh")).isEqualTo("fresh"); // 但沒有被放進快取
    }

    @Test
    void invalidationWaitsForCommitAndTheWritingTransactionBypassesTheCache() {
        caches.get(CACHE, "k", () -> "committed");
        tx.executeWithoutResult(status -> {
            caches.invalidateAfterCommit(CACHE);
            caches.invalidateAfterCommit(CACHE);
            assertThat(TransactionSynchronizationManager.getSynchronizations()).as("registered once").hasSize(1);
            // 其他執行緒在提交前仍讀到已提交的值
            assertThat(CompletableFuture.supplyAsync(() -> caches.get(CACHE, "k", () -> "other")).join())
                    .isEqualTo("committed");
            // 寫入中的交易自己讀：直接載入 (看到自己的修改)，且不放入快取
            assertThat(caches.get(CACHE, "k", () -> "uncommitted")).isEqualTo("uncommitted");
        });
        assertThat(caches.get(CACHE, "k", () -> "after-commit")).isEqualTo("after-commit");
    }

    @Test
    void aRolledBackTransactionLeavesTheCacheUntouched() {
        caches.get(CACHE, "k", () -> "committed");
        tx.executeWithoutResult(status -> {
            caches.invalidateAfterCommit(CACHE);
            caches.get(CACHE, "k", () -> "uncommitted");
            status.setRollbackOnly();
        });
        assertThat(caches.get(CACHE, "k", () -> "reloaded")).isEqualTo("committed");
    }

    @Test
    void withoutATransactionInvalidationIsImmediate() {
        caches.get(CACHE, "k", () -> "v1");
        caches.invalidateAfterCommit(CACHE);
        assertThat(caches.get(CACHE, "k", () -> "v2")).isEqualTo("v2");
    }

    /** 只管理交易同步、不連資料庫的交易管理器 (每次 execute 都是新交易)。 */
    static class NoDatabaseTransactionManager extends AbstractPlatformTransactionManager {
        @Override
        protected Object doGetTransaction() {
            return new Object();
        }

        @Override
        protected void doBegin(Object transaction, TransactionDefinition definition) {
        }

        @Override
        protected void doCommit(DefaultTransactionStatus status) {
        }

        @Override
        protected void doRollback(DefaultTransactionStatus status) {
        }
    }
}
