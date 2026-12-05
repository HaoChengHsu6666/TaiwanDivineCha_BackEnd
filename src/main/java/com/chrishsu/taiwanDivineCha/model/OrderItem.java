package com.chrishsu.taiwanDivineCha.model;

import jakarta.persistence.*;
import lombok.Data;
import lombok.EqualsAndHashCode;
import lombok.ToString;

/**
 * 訂單明細。商品資訊與單價在下單當下複製一份 (快照)，
 * 之後商品改價、改名或下架都不影響歷史訂單，因此不對 products 建外鍵。
 */
@Data
@Entity
@Table(name = "order_items")
public class OrderItem {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Integer orderItemId;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "order_id", nullable = false)
    @EqualsAndHashCode.Exclude
    @ToString.Exclude
    private Order order;

    @Column(name = "product_id", nullable = false, length = 255)
    private String productId;

    @Column(name = "product_name", nullable = false)
    private String productName;

    @Column(name = "image_url")
    private String imageUrl;

    /** 下單時的規格 id (快照，不設外鍵)；取消時依此回補庫存。V2 之前、對不到規格的舊明細為 null。 */
    @Column(name = "variant_id")
    private Long variantId;

    /** 下單時的料號快照。 */
    @Column(name = "sku", length = 150)
    private String sku;

    /** 下單時的規格名稱快照，例如「150g (四兩)」、「雙罐禮盒」。 */
    @Column(name = "variant_label", length = 50)
    private String variantLabel;

    /** 淨重 (公克) 快照；沒有標示重量的規格 (例如禮盒) 為 null。 */
    @Column(name = "weight")
    private Integer weight;

    /** 該規格的單價 (元)。 */
    @Column(name = "unit_price", nullable = false)
    private Integer unitPrice;

    @Column(name = "quantity", nullable = false)
    private Integer quantity;

    @Column(name = "subtotal", nullable = false)
    private Integer subtotal;
}
