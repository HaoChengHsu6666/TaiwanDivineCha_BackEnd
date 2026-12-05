package com.chrishsu.taiwanDivineCha.dto;

import com.chrishsu.taiwanDivineCha.constant.ProductCategory;
import com.chrishsu.taiwanDivineCha.constant.VariantType;
import lombok.Data;

/** 購物車的一列 = 一個規格。對應前端 core/models/cart.model.ts。 */
@Data
public class CartItemDto {
    private String productId;
    private String productName;
    private String imageUrl;
    private ProductCategory category;
    private Long variantId;
    private String sku;
    private VariantType variantType;
    /** 規格名稱，例如「150g (四兩)」。 */
    private String variantLabel;
    /** 淨重 (公克)，可為 null。 */
    private Integer netWeightGrams;
    /** 該規格的單價。 */
    private Integer price;
    /** 該規格目前的庫存。 */
    private Integer stock;
    private Integer quantity;
    private Integer subtotal;
    /** 商品與規格是否都仍上架；false 時購物車頁提示移除，結帳回 409。 */
    private Boolean active;
}
