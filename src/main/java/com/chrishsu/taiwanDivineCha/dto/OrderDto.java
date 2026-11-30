package com.chrishsu.taiwanDivineCha.dto;

import com.chrishsu.taiwanDivineCha.constant.DeliveryMethod;
import com.chrishsu.taiwanDivineCha.constant.OrderStatus;
import com.chrishsu.taiwanDivineCha.constant.PaymentMethod;
import com.chrishsu.taiwanDivineCha.constant.StoreChain;
import lombok.Data;

import java.time.LocalDateTime;
import java.util.List;

/** 訂單回應 (建立訂單 / 查詢自己的訂單)。對應前端 core/models/order.model.ts。 */
@Data
public class OrderDto {
    private String orderNumber;
    private OrderStatus status;
    private DeliveryMethod deliveryMethod;
    private PaymentMethod paymentMethod;
    private String recipientName;
    private String recipientEmail;
    private String recipientPhone;
    private String deliveryAddress;
    private StoreChain pickupStoreChain;
    private String pickupStoreId;
    private String pickupStoreName;
    private String pickupStoreAddress;
    private String notes;
    private String atmAccountLast5;
    private Integer totalAmount;
    private String trackingNumber;
    private String cancelReason;
    /** 顧客可否在「我的訂單」自行取消 (util/OrderTransitions.customerCanCancel)。 */
    private boolean customerCancellable;
    /** 待付款的 ATM 訂單才有：逾期未付款會被系統自動取消。 */
    private LocalDateTime paymentDeadline;
    private LocalDateTime createdDate;
    private LocalDateTime paidAt;
    private LocalDateTime shippedAt;
    private LocalDateTime completedAt;
    private LocalDateTime cancelledAt;
    private List<Item> items;

    @Data
    public static class Item {
        private String productId;
        private String productName;
        private String imageUrl;
        private Integer weight;
        private Integer unitPrice;
        private Integer quantity;
        private Integer subtotal;
    }
}
