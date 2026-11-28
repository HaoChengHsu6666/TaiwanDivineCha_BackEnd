package com.chrishsu.taiwanDivineCha.job;

import com.chrishsu.taiwanDivineCha.service.impl.OrderExpiryService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.scheduling.annotation.Scheduled;

/**
 * 定時取消逾期未付款的 ATM 訂單 (預設每小時整點；天數見 app.orders.unpaid-expiry-days)。
 * 測試環境以 app.orders.expiry-job.enabled=false 關閉排程，改為直接呼叫 OrderExpiryService。
 */
@Slf4j
@Configuration
@EnableScheduling
@RequiredArgsConstructor
@ConditionalOnProperty(name = "app.orders.expiry-job.enabled", havingValue = "true", matchIfMissing = true)
public class OrderExpiryJob {

    private final OrderExpiryService orderExpiryService;

    @Scheduled(cron = "${app.orders.expiry-job.cron:0 0 * * * *}", zone = "Asia/Taipei")
    public void cancelExpiredUnpaidOrders() {
        try {
            orderExpiryService.cancelExpiredUnpaidOrders();
        } catch (RuntimeException e) {
            log.error("Order expiry job failed", e); // 不讓例外中斷之後的排程
        }
    }
}
