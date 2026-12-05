package com.chrishsu.taiwanDivineCha.service.impl;

import com.chrishsu.taiwanDivineCha.config.OrderPolicy;
import com.chrishsu.taiwanDivineCha.constant.OrderAction;
import com.chrishsu.taiwanDivineCha.constant.OrderStatus;
import com.chrishsu.taiwanDivineCha.constant.PaymentMethod;
import com.chrishsu.taiwanDivineCha.repository.OrderRepository;
import com.chrishsu.taiwanDivineCha.service.OrderActor;
import com.chrishsu.taiwanDivineCha.service.OrderStatusService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

import java.time.LocalDateTime;
import java.util.List;

/**
 * 逾期未付款的 ATM 訂單自動取消 (並回補庫存)。由 job/OrderExpiryJob 定時呼叫，測試可直接呼叫。
 * 本方法刻意不開交易：每筆訂單透過 OrderStatusService 各自一個交易，單筆失敗不影響其他筆。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class OrderExpiryService {

    private final OrderRepository orderRepository;
    private final OrderStatusService orderStatusService;
    private final OrderPolicy orderPolicy;

    /** @return 本次取消的筆數 */
    public int cancelExpiredUnpaidOrders() {
        LocalDateTime cutoff = orderPolicy.expiryCutoff(LocalDateTime.now());
        List<String> candidates = new java.util.ArrayList<>();
        for (PaymentMethod method : OrderPolicy.EXPIRING_METHODS) {
            candidates.addAll(orderRepository.findOrderNumbersCreatedBefore(OrderStatus.PENDING_PAYMENT, method, cutoff));
        }

        int cancelled = 0;
        for (String orderNumber : candidates) {
            try {
                orderStatusService.apply(orderNumber, OrderAction.CANCEL, null,
                        OrderPolicy.EXPIRED_CANCEL_REASON, OrderActor.system());
                cancelled++;
            } catch (ResponseStatusException e) {
                // 例如查詢後、取消前剛好被後台標記為已付款 → 狀態已變，略過
                log.info("Skipped expiring order {}: {}", orderNumber, e.getReason());
            } catch (RuntimeException e) {
                log.error("Failed to expire order {}", orderNumber, e);
            }
        }
        if (!candidates.isEmpty()) {
            log.info("Order expiry: {} of {} overdue orders cancelled (unpaid > {} days)",
                    cancelled, candidates.size(), orderPolicy.getUnpaidExpiryDays());
        }
        return cancelled;
    }
}
