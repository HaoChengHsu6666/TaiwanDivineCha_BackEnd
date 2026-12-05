package com.chrishsu.taiwanDivineCha.payment;

import com.chrishsu.taiwanDivineCha.model.Order;
import jakarta.persistence.*;
import lombok.Getter;
import lombok.Setter;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import java.time.LocalDateTime;

/** 一次付款嘗試 (表 payment_transactions，V3)。不含任何卡號資料。 */
@Getter
@Setter
@Entity
@Table(name = "payment_transactions")
public class PaymentTransaction {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "order_id", nullable = false)
    private Order order;

    @Column(name = "provider", nullable = false, length = 20)
    private String provider;

    /** 我方送給金流的交易編號 (訂單編號 + T + 第幾次)，金流商內唯一。 */
    @Column(name = "merchant_trade_no", nullable = false, length = 20)
    private String merchantTradeNo;

    /** 金流商的交易序號 (付款通知才有)。 */
    @Column(name = "trade_no", length = 30)
    private String tradeNo;

    @Column(name = "amount", nullable = false)
    private Integer amount;

    @Enumerated(EnumType.STRING)
    @JdbcTypeCode(SqlTypes.VARCHAR)
    @Column(name = "status", nullable = false, length = 20)
    private PaymentStatus status;

    @Column(name = "payment_type", length = 40)
    private String paymentType;

    @Column(name = "rtn_code", length = 20)
    private String rtnCode;

    @Column(name = "rtn_msg", length = 200)
    private String rtnMsg;

    /** 綠界測試環境的模擬付款 (SimulatePaid=1)。 */
    @Column(name = "simulated", nullable = false)
    private Boolean simulated = false;

    @Column(name = "paid_at")
    private LocalDateTime paidAt;

    @Column(name = "refunded_at")
    private LocalDateTime refundedAt;

    @Column(name = "created_date", nullable = false, updatable = false)
    private LocalDateTime createdDate;

    @Column(name = "last_modified_date", nullable = false)
    private LocalDateTime lastModifiedDate;

    @PrePersist
    protected void onCreate() {
        createdDate = lastModifiedDate = LocalDateTime.now();
    }

    @PreUpdate
    protected void onUpdate() {
        lastModifiedDate = LocalDateTime.now();
    }
}
