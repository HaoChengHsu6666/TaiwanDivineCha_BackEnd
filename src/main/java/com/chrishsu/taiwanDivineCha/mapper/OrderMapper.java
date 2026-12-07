package com.chrishsu.taiwanDivineCha.mapper;

import com.chrishsu.taiwanDivineCha.config.OrderPolicy;
import com.chrishsu.taiwanDivineCha.dto.OrderDto;
import com.chrishsu.taiwanDivineCha.dto.admin.AdminOrderSummaryDto;
import com.chrishsu.taiwanDivineCha.dto.admin.OrderStatusHistoryDto;
import com.chrishsu.taiwanDivineCha.model.Order;
import com.chrishsu.taiwanDivineCha.model.OrderItem;
import com.chrishsu.taiwanDivineCha.model.OrderStatusHistory;
import com.chrishsu.taiwanDivineCha.util.OrderTransitions;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/** 訂單實體 → DTO (顧客端與後台共用)。需在交易內呼叫，因為會讀取延遲載入的明細。 */
@Component
@RequiredArgsConstructor
public class OrderMapper {

    private final OrderPolicy orderPolicy;

    public OrderDto toDto(Order order) {
        OrderDto dto = new OrderDto();
        dto.setOrderNumber(order.getOrderNumber());
        dto.setStatus(order.getStatus());
        dto.setDeliveryMethod(order.getDeliveryMethod());
        dto.setPaymentMethod(order.getPaymentMethod());
        dto.setRecipientName(order.getRecipientName());
        dto.setRecipientEmail(order.getRecipientEmail());
        dto.setRecipientPhone(order.getRecipientPhone());
        dto.setDeliveryAddress(order.getDeliveryAddress());
        dto.setPickupStoreChain(order.getPickupStoreChain());
        dto.setPickupStoreId(order.getPickupStoreId());
        dto.setPickupStoreName(order.getPickupStoreName());
        dto.setPickupStoreAddress(order.getPickupStoreAddress());
        dto.setNotes(order.getNotes());
        dto.setAtmAccountLast5(order.getAtmAccountLast5());
        dto.setTotalAmount(order.getTotalAmount());
        dto.setSubtotalAmount(order.getSubtotalAmount());
        dto.setPromotionName(order.getPromotionName());
        dto.setPromotionDiscount(order.getPromotionDiscount());
        dto.setCouponCode(order.getCouponCode());
        dto.setCouponDiscount(order.getCouponDiscount());
        dto.setShippingFee(order.getShippingFee());
        dto.setTrackingNumber(order.getTrackingNumber());
        dto.setCancelReason(order.getCancelReason());
        dto.setCustomerCancellable(OrderTransitions.customerCanCancel(order.getStatus()));
        dto.setPaymentDeadline(orderPolicy.paymentDeadline(order));
        dto.setCreatedDate(order.getCreatedDate());
        dto.setPaidAt(order.getPaidAt());
        dto.setShippedAt(order.getShippedAt());
        dto.setCompletedAt(order.getCompletedAt());
        dto.setCancelledAt(order.getCancelledAt());
        dto.setRefundedAt(order.getRefundedAt());
        dto.setStoreArrivedAt(order.getStoreArrivedAt());
        dto.setItems(order.getItems().stream().map(item -> {
            OrderDto.Item itemDto = new OrderDto.Item();
            itemDto.setProductId(item.getProductId());
            itemDto.setProductName(item.getProductName());
            itemDto.setImageUrl(item.getImageUrl());
            itemDto.setVariantId(item.getVariantId());
            itemDto.setSku(item.getSku());
            itemDto.setVariantLabel(variantLabel(item));
            itemDto.setWeight(item.getWeight());
            itemDto.setUnitPrice(item.getUnitPrice());
            itemDto.setQuantity(item.getQuantity());
            itemDto.setSubtotal(item.getSubtotal());
            return itemDto;
        }).toList());
        return dto;
    }

    /** 規格名稱；舊明細沒有快照時以重量代替 (例如「600g」)。 */
    public static String variantLabel(OrderItem item) {
        if (item.getVariantLabel() != null) {
            return item.getVariantLabel();
        }
        return item.getWeight() == null ? null : item.getWeight() + "g";
    }

    public AdminOrderSummaryDto toSummary(Order order) {
        AdminOrderSummaryDto dto = new AdminOrderSummaryDto();
        dto.setOrderNumber(order.getOrderNumber());
        dto.setCreatedDate(order.getCreatedDate());
        dto.setStatus(order.getStatus());
        dto.setDeliveryMethod(order.getDeliveryMethod());
        dto.setPaymentMethod(order.getPaymentMethod());
        dto.setRecipientName(order.getRecipientName());
        dto.setRecipientPhone(order.getRecipientPhone());
        dto.setTotalAmount(order.getTotalAmount());
        dto.setAtmAccountLast5(order.getAtmAccountLast5());
        dto.setPaymentDeadline(orderPolicy.paymentDeadline(order));
        dto.setTrackingNumber(order.getTrackingNumber());
        return dto;
    }

    public OrderStatusHistoryDto toHistoryDto(OrderStatusHistory history) {
        OrderStatusHistoryDto dto = new OrderStatusHistoryDto();
        dto.setFromStatus(history.getFromStatus());
        dto.setToStatus(history.getToStatus());
        dto.setActorType(history.getActorType());
        dto.setActorEmail(history.getActor() != null ? history.getActor().getEmail() : null);
        dto.setNote(history.getNote());
        dto.setCreatedDate(history.getCreatedDate());
        return dto;
    }
}
