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

    /** 重量 (公克)：600 / 300 / 150。 */
    @Column(name = "weight", nullable = false)
    private Integer weight;

    /** 該重量的單價 (元)。 */
    @Column(name = "unit_price", nullable = false)
    private Integer unitPrice;

    @Column(name = "quantity", nullable = false)
    private Integer quantity;

    @Column(name = "subtotal", nullable = false)
    private Integer subtotal;
}
