package com.chrishsu.taiwanDivineCha.dto;

import com.chrishsu.taiwanDivineCha.constant.VariantType;
import com.fasterxml.jackson.annotation.JsonInclude;
import lombok.Data;

/**
 * 商品規格 (前台與後台共用)。前台只會拿到上架的規格，且沒有 null 的後台欄位
 * (lowStockThreshold / lowStock / version / productId / productName)。對應前端 core/models/product.model.ts。
 */
@Data
@JsonInclude(JsonInclude.Include.NON_NULL)
public class ProductVariantDto {
    private Long id;
    private String sku;
    private VariantType type;
    /** 顯示名稱，例如「150g (四兩)」。 */
    private String label;
    /** 淨重 (公克)，可為 null。 */
    private Integer netWeightGrams;
    private Integer price;
    private Integer stock;
    private Boolean active;
    private Integer sortOrder;

    // --- 僅後台 ---
    private Integer lowStockThreshold;
    private Boolean lowStock;
    /** 樂觀鎖版本：PUT 時原樣帶回，期間被別人改過 → 409。 */
    private Long version;
    /** 低庫存清單用 (列出規格時附上所屬商品)。 */
    private String productId;
    private String productName;
}
