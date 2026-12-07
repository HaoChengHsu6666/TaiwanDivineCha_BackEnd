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
    /** 實付金額 = subtotalAmount - promotionDiscount - couponDiscount + shippingFee。 */
    private Integer totalAmount;
    private Integer subtotalAmount;
    private String promotionName;
    private Integer promotionDiscount;
    private String couponCode;
    private Integer couponDiscount;
    private Integer shippingFee;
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
    private LocalDateTime refundedAt;
    /** 超商取貨：商品已送達門市的時間 (前台提示取貨)。 */
    private LocalDateTime storeArrivedAt;
    private List<Item> items;

    @Data
    public static class Item {
        private String productId;
        private String productName;
        private String imageUrl;
        /** 規格 id 快照 (V2 之前對不到規格的舊明細為 null)。 */
        private Long variantId;
        private String sku;
        /** 規格名稱快照，例如「150g (四兩)」；前端顯示這個。 */
        private String variantLabel;
        /** 淨重 (公克)，可為 null (例如禮盒)。 */
        private Integer weight;
        private Integer unitPrice;
        private Integer quantity;
        private Integer subtotal;
    }
}
