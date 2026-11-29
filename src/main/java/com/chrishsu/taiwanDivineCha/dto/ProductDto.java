package com.chrishsu.taiwanDivineCha.dto;

import com.chrishsu.taiwanDivineCha.constant.ProductCategory;
import lombok.Data;

import java.time.LocalDateTime;
import java.util.List;

/**
 * 商品回應 (前台與後台共用)。前台只會拿到 active = true 的商品。
 * 新增 / 修改商品的請求是 dto/admin/AdminProductRequest；對應前端 core/models/product.model.ts。
 */
@Data
public class ProductDto {
    private String id;
    private String name;
    /** JSON 為列舉名稱 (GREEN_TEA…)；中文名稱由前端 PRODUCT_CATEGORY_LABELS 顯示。 */
    private ProductCategory category;
    private String imageUrl;
    private List<String> detailImages;
    private String description;
    /** 一斤 (600g) 的價格；半斤、四兩依 util/WeightPricing 換算。 */
    private Integer price;
    /** 庫存 (件數，不分重量規格)。 */
    private Integer stock;
    /** 包裝規格說明 (選填、僅供顯示)。 */
    private String weight;
    private List<String> features;
    private String origin;
    private Boolean active;
    private LocalDateTime lastModifiedDate;
}
