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
    /** 上架規格中最低的售價 (列表顯示「NT$ xxx 起」)；沒有上架規格時為 null。 */
    private Integer minPrice;
    /** 上架規格的庫存總和 (列表判斷是否售完)。 */
    private Integer totalStock;
    /** 規格 (依 sortOrder)。前台只有上架的規格；後台包含下架的規格與後台欄位。 */
    private List<ProductVariantDto> variants;
    private List<String> features;
    private String origin;
    /** 焙火、發酵、咖啡因、風味標籤；沒有茶品資料時為 null。 */
    private TeaProfileDto teaProfile;
    /** 熱泡 / 冷泡建議；兩者都沒有時為 null。 */
    private BrewGuideDto brewGuide;
    private Boolean active;
    private LocalDateTime lastModifiedDate;
}
