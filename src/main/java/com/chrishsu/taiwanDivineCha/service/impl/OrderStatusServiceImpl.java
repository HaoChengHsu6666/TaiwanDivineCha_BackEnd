package com.chrishsu.taiwanDivineCha.service.impl;

import com.chrishsu.taiwanDivineCha.constant.OrderAction;
import com.chrishsu.taiwanDivineCha.constant.InventoryReason;
import com.chrishsu.taiwanDivineCha.constant.OrderActorType;
import com.chrishsu.taiwanDivineCha.constant.OrderStatus;
import com.chrishsu.taiwanDivineCha.model.Order;
import com.chrishsu.taiwanDivineCha.model.OrderItem;
import com.chrishsu.taiwanDivineCha.model.OrderStatusHistory;
import com.chrishsu.taiwanDivineCha.notification.OrderNotificationPublisher;
import com.chrishsu.taiwanDivineCha.notification.OrderNotificationType;
import com.chrishsu.taiwanDivineCha.payment.PaymentRefundService;
import com.chrishsu.taiwanDivineCha.repository.OrderRepository;
import com.chrishsu.taiwanDivineCha.repository.OrderStatusHistoryRepository;
import com.chrishsu.taiwanDivineCha.service.OrderActor;
import com.chrishsu.taiwanDivineCha.service.OrderStatusService;
import com.chrishsu.taiwanDivineCha.util.OrderTransitions;
import jakarta.persistence.EntityManager;
import jakarta.persistence.LockModeType;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.time.LocalDateTime;
import java.util.Comparator;
import java.util.List;

@Slf4j
@Service
@RequiredArgsConstructor
public class OrderStatusServiceImpl implements OrderStatusService {

    private final OrderRepository orderRepository;
    private final OrderStatusHistoryRepository historyRepository;
    private final InventoryService inventoryService;
    private final OrderNotificationPublisher notificationPublisher;
    private final PaymentRefundService paymentRefundService;
    private final EntityManager entityManager;
    private final com.chrishsu.taiwanDivineCha.repository.CouponRepository couponRepository;

    @Override
    @Transactional
    public Order apply(String orderNumber, OrderAction action, String trackingNumber, String note, OrderActor actor) {
        // 鎖住訂單列：同一筆訂單同時被操作時，後到的請求會看到新狀態而被擋下 (例如不會重複回補庫存)
        Order order = orderRepository.findByOrderNumberForUpdate(orderNumber)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "找不到這筆訂單。"));
        // 同一個持久化內容 (open-in-view、呼叫端較早的查詢) 已載入過這筆訂單時，上面的查詢回傳的是那份舊實體、不會更新；
        // 以鎖定讀取重新載入，狀態判斷才會用到鎖定後的最新資料 (MySQL REPEATABLE READ 下一般 SELECT 可能讀到舊快照)
        entityManager.refresh(order, LockModeType.PESSIMISTIC_WRITE);

        OrderStatus from = order.getStatus();
        if (actor.type() == OrderActorType.CUSTOMER) {
            // 顧客只能取消自己的「待付款」訂單；在鎖定後檢查，才不會與後台標記付款 / 逾期取消互相競爭
            if (actor.user() == null || !order.getUser().getUserId().equals(actor.user().getUserId())) {
                throw new ResponseStatusException(HttpStatus.NOT_FOUND, "找不到這筆訂單。"); // 不透露別人的訂單存在
            }
            if (action != OrderAction.CANCEL || !OrderTransitions.customerCanCancel(from)) {
                throw new ResponseStatusException(HttpStatus.CONFLICT,
                        "訂單目前為「" + from.getLabel() + "」，無法自行取消。如需協助請透過「聯絡我們」與我們聯繫。");
            }
        }
        if (actor.type() == OrderActorType.ADMIN && !OrderTransitions.adminMayApply(order.getPaymentMethod(), action)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "信用卡訂單會在付款完成時由金流通知自動標記為已付款。");
        }
        if (!OrderTransitions.isAllowed(order.getDeliveryMethod(), from, action)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "訂單目前為「" + from.getLabel() + "」，無法執行「" + action.getLabel() + "」。請重新整理後再試。");
        }

        String cleanNote = trimToNull(note);
        LocalDateTime now = LocalDateTime.now();
        switch (action) {
            case MARK_PAID -> order.setPaidAt(now);
            case SHIP -> {
                String cleanTracking = trimToNull(trackingNumber);
                if (cleanTracking == null) {
                    throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "請填寫物流單號。");
                }
                order.setTrackingNumber(cleanTracking);
                order.setShippedAt(now);
            }
            case COMPLETE -> {
                order.setCompletedAt(now);
                if (order.getPaidAt() == null) {
                    order.setPaidAt(now); // 超商取貨付款：完成取貨即代表已收款
                }
            }
            case CANCEL -> {
                if (cleanNote == null) {
                    throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "請填寫取消原因。");
                }
                order.setCancelledAt(now);
                order.setCancelReason(cleanNote);
                restoreStock(order, actor);
                if (order.getCouponCode() != null) {
                    couponRepository.release(order.getCouponCode(), now); // 取消的訂單歸還優惠碼使用次數
                }
                if (from == OrderStatus.PAID) {
                    // 已付款 → 已退款：線上付款的交易一併退款 (模擬金流直接完成；其餘標記待退款)，ATM 由店家匯回
                    order.setRefundedAt(now);
                    paymentRefundService.refundOrder(order);
                }
            }
        }
        order.setStatus(action == OrderAction.CANCEL
                ? OrderTransitions.cancelledStatus(from) : action.getTargetStatus());

        OrderStatusHistory history = new OrderStatusHistory();
        history.setOrder(order);
        history.setFromStatus(from);
        history.setToStatus(order.getStatus());
        history.setActorType(actor.type());
        history.setActor(actor.user());
        history.setNote(cleanNote);
        historyRepository.save(history);

        log.info("Order {} {} -> {} by {}", order.getOrderNumber(), from, order.getStatus(), actor.describe());

        // 付款確認 / 出貨 / 取消通知信 (完成訂單不寄)：交易提交後才在背景寄出，寄信失敗不影響狀態變更
        OrderNotificationType.forAction(action).ifPresent(type -> notificationPublisher.publish(type, order));
        return order;
    }

    /**
     * 下單時扣的庫存在取消時加回去 (依明細快照的規格 id，同樣由小到大以免死結)，並記入庫存帳：
     * 系統逾期取消記 EXPIRY，顧客 / 後台取消記 CANCEL。對不到規格的舊明細 (V2 之前、重量不支援) 只記 log。
     */
    private void restoreStock(Order order, OrderActor actor) {
        InventoryReason reason = actor.type() == OrderActorType.SYSTEM ? InventoryReason.EXPIRY : InventoryReason.CANCEL;
        Integer actorUserId = actor.user() == null ? null : actor.user().getUserId();
        List<OrderItem> items = order.getItems().stream()
                .sorted(Comparator.comparing(OrderItem::getVariantId, Comparator.nullsLast(Comparator.naturalOrder())))
                .toList();
        for (OrderItem item : items) {
            if (item.getVariantId() == null
                    || !inventoryService.restoreForOrder(item.getVariantId(), item.getQuantity(), reason,
                    order.getOrderNumber(), actorUserId)) {
                log.warn("Order {}: variant of product {} not found, stock not restored",
                        order.getOrderNumber(), item.getProductId());
            }
        }
    }

    private static String trimToNull(String value) {
        if (value == null) {
            return null;
        }
        String trimmed = value.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }
}
