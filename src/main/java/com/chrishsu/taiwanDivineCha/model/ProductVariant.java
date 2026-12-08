package com.chrishsu.taiwanDivineCha.model;

import com.chrishsu.taiwanDivineCha.constant.VariantType;
import jakarta.persistence.*;
import lombok.Getter;
import lombok.Setter;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import java.time.LocalDateTime;

/**
 * 商品規格 (SKU)：散茶 150g / 300g / 600g、茶包、禮盒…，各自有售價與庫存。
 * <p>
 * 庫存只能透過 {@code InventoryService} 以條件式 UPDATE 增減 (同時寫入 inventory_movements)，
 * 不要對實體 setStock 後 save：那會覆蓋同時間其他訂單扣掉的庫存。
 * {@code version} (樂觀鎖) 只保護後台編輯名稱 / 價格等欄位 — 兩個管理員同時改同一規格，後送出的會收到 409；
 * 庫存的批次 UPDATE 不會遞增 version，所以下單不會讓正在編輯的後台表單失效。
 */
@Getter
@Setter
@Entity
@Table(name = "product_variants")
@jakarta.persistence.EntityListeners(com.chrishsu.taiwanDivineCha.cache.CacheInvalidatingEntityListener.class) // 寫入後清除快取
public class ProductVariant {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "product_id", nullable = false)
    private Product product;

    /** 全站唯一的料號，例如 sanxia-biluochun-LL150。 */
    @Column(name = "sku", nullable = false, unique = true, length = 150)
    private String sku;

    @Enumerated(EnumType.STRING)
    @JdbcTypeCode(SqlTypes.VARCHAR)
    @Column(name = "type", nullable = false, length = 20)
    private VariantType type;

    /** 顯示名稱，例如「150g (四兩)」、「茶包 15 入」、「雙罐禮盒」。 */
    @Column(name = "label", nullable = false, length = 50)
    private String label;

    /** 淨重 (公克)；可為 null (例如禮盒不標示總重)。 */
    @Column(name = "net_weight_grams")
    private Integer netWeightGrams;

    /** 售價 (元)，每個規格明確訂價。 */
    @Column(name = "price", nullable = false)
    private Integer price;

    /**
     * 庫存只能經由 InventoryService 的條件式 UPDATE 改變 (同時記庫存帳)。updatable = false：實體寫回 (後台編輯規格的
     * merge、上下架的 dirty check) 不會把讀取當下的舊庫存寫回去，否則期間被訂單扣掉的數量會「回來」→ 超賣。
     * 新增規格時的期初庫存仍會隨 INSERT 寫入。
     */
    @Column(name = "stock", nullable = false, updatable = false)
    private Integer stock = 0;

    /** 庫存小於或等於此值時，後台列為低庫存。 */
    @Column(name = "low_stock_threshold", nullable = false)
    private Integer lowStockThreshold = 5;

    @Column(name = "active", nullable = false)
    private Boolean active = true;

    @Column(name = "sort_order", nullable = false)
    private Integer sortOrder = 0;

    @Version
    @Column(name = "version", nullable = false)
    private Long version;

    @Column(name = "created_date", nullable = false, updatable = false)
    private LocalDateTime createdDate;

    @Column(name = "last_modified_date", nullable = false)
    private LocalDateTime lastModifiedDate;

    @PrePersist
    protected void onCreate() {
        LocalDateTime now = LocalDateTime.now();
        this.createdDate = now;
        this.lastModifiedDate = now;
    }

    @PreUpdate
    protected void onUpdate() {
        this.lastModifiedDate = LocalDateTime.now();
    }

    /** 規格可購買：本身與所屬商品都上架。 */
    public boolean isPurchasable() {
        return Boolean.TRUE.equals(active) && product != null && Boolean.TRUE.equals(product.getActive());
    }

    public boolean isLowStock() {
        return stock != null && lowStockThreshold != null && stock <= lowStockThreshold;
    }
}
