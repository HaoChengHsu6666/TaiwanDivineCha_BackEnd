package com.chrishsu.taiwanDivineCha.model;

import com.chrishsu.taiwanDivineCha.constant.DiscountType;
import com.chrishsu.taiwanDivineCha.constant.PromotionRuleType;
import com.chrishsu.taiwanDivineCha.constant.VariantType;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.PrePersist;
import jakarta.persistence.PreUpdate;
import jakarta.persistence.Table;
import lombok.Data;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import java.time.LocalDateTime;

/** 購物車層級的自動促銷 (V6)。計算規則在 pricing/PricingService。 */
@Data
@Entity
@Table(name = "promotions")
@jakarta.persistence.EntityListeners(com.chrishsu.taiwanDivineCha.cache.CacheInvalidatingEntityListener.class) // 寫入後清除快取
public class Promotion {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "name", nullable = false, length = 100)
    private String name;

    @Column(name = "description")
    private String description;

    @Enumerated(EnumType.STRING)
    @JdbcTypeCode(SqlTypes.VARCHAR)
    @Column(name = "rule_type", nullable = false, length = 20)
    private PromotionRuleType ruleType;

    /** 只計算這種規格的商品 (例如散茶)；null = 全部商品。 */
    @Enumerated(EnumType.STRING)
    @JdbcTypeCode(SqlTypes.VARCHAR)
    @Column(name = "variant_type", length = 20)
    private VariantType variantType;

    @Column(name = "min_quantity")
    private Integer minQuantity;

    @Column(name = "min_amount")
    private Integer minAmount;

    @Enumerated(EnumType.STRING)
    @JdbcTypeCode(SqlTypes.VARCHAR)
    @Column(name = "discount_type", nullable = false, length = 20)
    private DiscountType discountType;

    @Column(name = "discount_value", nullable = false)
    private Integer discountValue;

    @Column(name = "max_discount_amount")
    private Integer maxDiscountAmount;

    @Column(name = "active", nullable = false)
    private Boolean active = true;

    @Column(name = "start_at")
    private LocalDateTime startAt;

    @Column(name = "end_at")
    private LocalDateTime endAt;

    /** 同時符合多個促銷時，數字大的優先 (同優先序取折扣較大者)。 */
    @Column(name = "priority", nullable = false)
    private Integer priority = 0;

    @Column(name = "created_date", nullable = false, updatable = false)
    private LocalDateTime createdDate;

    @Column(name = "last_modified_date", nullable = false)
    private LocalDateTime lastModifiedDate;

    @PrePersist
    protected void onCreate() {
        createdDate = LocalDateTime.now();
        lastModifiedDate = createdDate;
    }

    @PreUpdate
    protected void onUpdate() {
        lastModifiedDate = LocalDateTime.now();
    }
}
