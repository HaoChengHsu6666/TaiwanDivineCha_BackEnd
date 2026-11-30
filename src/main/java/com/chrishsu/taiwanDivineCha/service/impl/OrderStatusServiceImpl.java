package com.chrishsu.taiwanDivineCha.service.impl;

import com.chrishsu.taiwanDivineCha.constant.OrderAction;
import com.chrishsu.taiwanDivineCha.constant.OrderActorType;
import com.chrishsu.taiwanDivineCha.constant.OrderStatus;
import com.chrishsu.taiwanDivineCha.model.Order;
import com.chrishsu.taiwanDivineCha.model.OrderItem;
import com.chrishsu.taiwanDivineCha.model.OrderStatusHistory;
import com.chrishsu.taiwanDivineCha.notification.OrderNotificationPublisher;
import com.chrishsu.taiwanDivineCha.notification.OrderNotificationType;
import com.chrishsu.taiwanDivineCha.repository.OrderRepository;
import com.chrishsu.taiwanDivineCha.repository.OrderStatusHistoryRepository;
import com.chrishsu.taiwanDivineCha.repository.ProductRepository;
import com.chrishsu.taiwanDivineCha.service.OrderActor;
import com.chrishsu.taiwanDivineCha.service.OrderStatusService;
import com.chrishsu.taiwanDivineCha.util.OrderTransitions;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.time.LocalDateTime;

@Slf4j
@Service
@RequiredArgsConstructor
public class OrderStatusServiceImpl implements OrderStatusService {

    private final OrderRepository orderRepository;
    private final OrderStatusHistoryRepository historyRepository;
    private final ProductRepository productRepository;
    private final OrderNotificationPublisher notificationPublisher;

    @Override
    @Transactional
    public Order apply(String orderNumber, OrderAction action, String trackingNumber, String note, OrderActor actor) {
        // 鎖住訂單列：同一筆訂單同時被操作時，後到的請求會看到新狀態而被擋下 (例如不會重複回補庫存)
        Order order = orderRepository.findByOrderNumberForUpdate(orderNumber)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "找不到這筆訂單。"));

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
                restoreStock(order, now);
            }
        }
        order.setStatus(action.getTargetStatus());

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

    /** 下單時扣的庫存在取消時加回去 (依明細快照的商品 id；商品已刪除則略過並記錄)。 */
    private void restoreStock(Order order, LocalDateTime now) {
        for (OrderItem item : order.getItems()) {
            if (productRepository.increaseStock(item.getProductId(), item.getQuantity(), now) == 0) {
                log.warn("Order {}: product {} no longer exists, stock not restored",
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
