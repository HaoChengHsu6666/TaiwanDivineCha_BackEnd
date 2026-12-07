package com.chrishsu.taiwanDivineCha.model;

import com.chrishsu.taiwanDivineCha.constant.DeliveryMethod;
import com.chrishsu.taiwanDivineCha.constant.OrderStatus;
import com.chrishsu.taiwanDivineCha.constant.PaymentMethod;
import com.chrishsu.taiwanDivineCha.constant.StoreChain;
import jakarta.persistence.*;
import lombok.Data;
import lombok.EqualsAndHashCode;
import lombok.ToString;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

/**
 * 訂單。表名用 orders (order 是 SQL 保留字)。
 * 不存任何付款卡號 / 完整銀行帳號：ATM 轉帳只記轉出帳號後五碼供對帳。
 */
@Data
@Entity
@Table(name = "orders", indexes = @Index(name = "idx_orders_user", columnList = "user_id"))
public class Order {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Integer orderId;

    /** 對外顯示的訂單編號 (yyyyMMdd + 6 位亂數)，不暴露流水號。 */
    @Column(name = "order_number", nullable = false, unique = true, length = 20)
    private String orderNumber;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "user_id", nullable = false)
    @EqualsAndHashCode.Exclude
    @ToString.Exclude
    private User user;

    @Enumerated(EnumType.STRING)
    @JdbcTypeCode(SqlTypes.VARCHAR) // 存成 VARCHAR 而非 MySQL ENUM：之後新增列舉值 (例如信用卡) 不必改欄位型別
    @Column(name = "status", nullable = false, length = 30)
    private OrderStatus status;

    @Enumerated(EnumType.STRING)
    @JdbcTypeCode(SqlTypes.VARCHAR) // 存成 VARCHAR 而非 MySQL ENUM：之後新增列舉值 (例如信用卡) 不必改欄位型別
    @Column(name = "delivery_method", nullable = false, length = 30)
    private DeliveryMethod deliveryMethod;

    @Enumerated(EnumType.STRING)
    @JdbcTypeCode(SqlTypes.VARCHAR) // 存成 VARCHAR 而非 MySQL ENUM：之後新增列舉值 (例如信用卡) 不必改欄位型別
    @Column(name = "payment_method", nullable = false, length = 30)
    private PaymentMethod paymentMethod;

    @Column(name = "recipient_name", nullable = false, length = 50)
    private String recipientName;

    @Column(name = "recipient_email", nullable = false, length = 100)
    private String recipientEmail;

    @Column(name = "recipient_phone", nullable = false, length = 20)
    private String recipientPhone;

    /** 宅配地址 (HOME_DELIVERY 才有)。 */
    @Column(name = "delivery_address", length = 200)
    private String deliveryAddress;

    /** 取貨門市 (STORE_PICKUP 才有)：連鎖 + 店號 + 名稱 + 地址，皆為下單當下的快照。 */
    @Enumerated(EnumType.STRING)
    @JdbcTypeCode(SqlTypes.VARCHAR)
    @Column(name = "pickup_store_chain", length = 20)
    private StoreChain pickupStoreChain;

    @Column(name = "pickup_store_id", length = 20)
    private String pickupStoreId;

    @Column(name = "pickup_store_name", length = 100)
    private String pickupStoreName;

    @Column(name = "pickup_store_address", length = 200)
    private String pickupStoreAddress;

    @Column(name = "notes", length = 500)
    private String notes;

    /** ATM 轉出帳號後五碼 (ATM_TRANSFER 才有)。 */
    @Column(name = "atm_account_last5", length = 5)
    private String atmAccountLast5;

    /** 訂單總額 (元)，由伺服器依購物車與商品價格計算，不採用前端送來的金額。 */
    @Column(name = "total_amount", nullable = false)
    private Integer totalAmount;

    // ---- 金額明細快照 (V6)：totalAmount = subtotalAmount - promotionDiscount - couponDiscount + shippingFee ----

    /** 商品小計 (折扣前)。 */
    @Column(name = "subtotal_amount", nullable = false)
    private Integer subtotalAmount;

    /** 套用的自動促銷名稱 (下單當時)；沒有為 null。 */
    @Column(name = "promotion_name", length = 100)
    private String promotionName;

    @Column(name = "promotion_discount", nullable = false)
    private Integer promotionDiscount = 0;

    /** 使用的優惠碼 (大寫)；取消訂單時歸還使用次數。 */
    @Column(name = "coupon_code", length = 32)
    private String couponCode;

    @Column(name = "coupon_discount", nullable = false)
    private Integer couponDiscount = 0;

    @Column(name = "shipping_fee", nullable = false)
    private Integer shippingFee = 0;

    /** 物流單號 (出貨時由後台填寫)。 */
    @Column(name = "tracking_number", length = 50)
    private String trackingNumber;

    /** 取消原因 (顧客看得到，例如「逾期未付款，系統自動取消」)。 */
    @Column(name = "cancel_reason", length = 200)
    private String cancelReason;

    // 各狀態的時間點，由 OrderStatusService 設定；詳細異動紀錄在 order_status_history
    @Column(name = "paid_at")
    private LocalDateTime paidAt;

    @Column(name = "shipped_at")
    private LocalDateTime shippedAt;

    @Column(name = "completed_at")
    private LocalDateTime completedAt;

    @Column(name = "cancelled_at")
    private LocalDateTime cancelledAt;

    /** 已付款訂單取消後退款的時間 (狀態 REFUNDED)。 */
    @Column(name = "refunded_at")
    private LocalDateTime refundedAt;

    /** 超商取貨：物流通知商品已送達門市的時間。 */
    @Column(name = "store_arrived_at")
    private LocalDateTime storeArrivedAt;

    @OneToMany(mappedBy = "order", cascade = CascadeType.ALL, orphanRemoval = true)
    @OrderBy("orderItemId")
    @EqualsAndHashCode.Exclude
    @ToString.Exclude
    private List<OrderItem> items = new ArrayList<>();

    @Column(name = "created_date", nullable = false, updatable = false)
    private LocalDateTime createdDate;

    @Column(name = "last_modified_date", nullable = false)
    private LocalDateTime lastModifiedDate;

    public void addItem(OrderItem item) {
        item.setOrder(this);
        items.add(item);
    }

    @PrePersist
    protected void onCreate() {
        this.createdDate = LocalDateTime.now();
        this.lastModifiedDate = LocalDateTime.now();
        if (this.subtotalAmount == null) {
            this.subtotalAmount = this.totalAmount; // 沒有折扣明細 (例如測試直接建立的訂單)
        }
    }

    @PreUpdate
    protected void onUpdate() {
        this.lastModifiedDate = LocalDateTime.now();
    }
}
