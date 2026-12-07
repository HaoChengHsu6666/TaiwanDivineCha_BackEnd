package com.chrishsu.taiwanDivineCha.notification;

import com.chrishsu.taiwanDivineCha.mapper.OrderMapper;
import com.chrishsu.taiwanDivineCha.config.OrderPolicy;
import com.chrishsu.taiwanDivineCha.model.Order;
import com.chrishsu.taiwanDivineCha.model.User;
import lombok.RequiredArgsConstructor;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Component;

/**
 * 在訂單交易內呼叫：建立寄信用的快照並發布事件。
 * 真正寄信在交易提交之後 (OrderNotificationListener)；交易回滾時事件被丟棄，不會寄出。
 */
@Component
@RequiredArgsConstructor
public class OrderNotificationPublisher {

    private final ApplicationEventPublisher eventPublisher;
    private final OrderPolicy orderPolicy;

    public void publish(OrderNotificationType type, Order order) {
        eventPublisher.publishEvent(new OrderNotificationEvent(type, snapshot(order)));
    }

    private OrderMailSnapshot snapshot(Order order) {
        User member = order.getUser();
        String memberName = member.getName();
        String customerName = memberName != null && !memberName.isBlank() ? memberName : order.getRecipientName();
        return new OrderMailSnapshot(
                order.getOrderNumber(),
                member.getEmail(),
                customerName,
                order.getCreatedDate(),
                order.getDeliveryMethod(),
                order.getPaymentMethod(),
                order.getRecipientName(),
                order.getRecipientPhone(),
                order.getDeliveryAddress(),
                order.getPickupStoreId(),
                order.getPickupStoreName(),
                order.getPickupStoreAddress(),
                order.getAtmAccountLast5(),
                order.getTotalAmount(),
                orderPolicy.paymentDeadline(order),
                order.getTrackingNumber(),
                order.getCancelReason(),
                order.getPaidAt() != null,
                order.getItems().stream()
                        .map(item -> new OrderMailSnapshot.Item(item.getProductName(), OrderMapper.variantLabel(item),
                                item.getUnitPrice(), item.getQuantity(), item.getSubtotal()))
                        .toList(),
                new OrderMailSnapshot.Pricing(
                        order.getSubtotalAmount() != null ? order.getSubtotalAmount() : order.getTotalAmount(),
                        order.getPromotionName(), zeroIfNull(order.getPromotionDiscount()), order.getCouponCode(),
                        zeroIfNull(order.getCouponDiscount()), zeroIfNull(order.getShippingFee())));
    }

    private static int zeroIfNull(Integer value) {
        return value == null ? 0 : value;
    }
}
