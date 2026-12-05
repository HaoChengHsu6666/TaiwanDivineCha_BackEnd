package com.chrishsu.taiwanDivineCha.model;

import com.chrishsu.taiwanDivineCha.constant.InventoryReason;
import jakarta.persistence.*;
import lombok.Getter;
import lombok.Setter;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import java.time.LocalDateTime;

/**
 * 庫存異動帳 (只新增、不修改)。每一次規格庫存的增減都寫一筆，
 * 所以「這個規格的庫存為什麼是這個數字」永遠查得到。由 {@code InventoryService} 寫入。
 */
@Getter
@Setter
@Entity
@Table(name = "inventory_movements")
public class InventoryMovement {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "variant_id", nullable = false)
    private ProductVariant variant;

    /** 增減量：入庫 / 回補為正，下單 / 盤損為負。 */
    @Column(name = "delta", nullable = false)
    private Integer delta;

    /** 這筆異動之後的庫存。 */
    @Column(name = "stock_after", nullable = false)
    private Integer stockAfter;

    @Enumerated(EnumType.STRING)
    @JdbcTypeCode(SqlTypes.VARCHAR)
    @Column(name = "reason", nullable = false, length = 20)
    private InventoryReason reason;

    @Column(name = "order_number", length = 20)
    private String orderNumber;

    /** 操作者的使用者 id (系統排程為 null)。不設外鍵，帳不因刪除會員而消失。 */
    @Column(name = "actor_user_id")
    private Integer actorUserId;

    @Column(name = "note", length = 200)
    private String note;

    @Column(name = "created_date", nullable = false, updatable = false)
    private LocalDateTime createdDate;

    @PrePersist
    protected void onCreate() {
        this.createdDate = LocalDateTime.now();
    }
}
