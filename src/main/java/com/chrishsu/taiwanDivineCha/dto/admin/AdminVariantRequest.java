package com.chrishsu.taiwanDivineCha.dto.admin;

import com.chrishsu.taiwanDivineCha.constant.VariantType;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import lombok.Data;

/**
 * 後台新增 / 修改規格：POST /api/admin/products/{id}/variants、PUT /api/admin/variants/{variantId}，
 * 新增商品時也放在 AdminProductRequest.variants。前端 core/validators/product-rules.ts 需一致。
 * <ul>
 *   <li>sku 只在新增時使用，之後不可修改 (訂單明細以它為快照)。</li>
 *   <li>stock 只在新增時作為期初庫存；之後一律用 POST /api/admin/variants/{id}/stock 增減。</li>
 *   <li>version 只在修改時需要：與資料庫不同代表別人已改過 → 409。</li>
 * </ul>
 */
@Data
public class AdminVariantRequest {

    public static final String SKU_REGEX = "^[A-Za-z0-9][A-Za-z0-9_-]{1,63}$";

    @Pattern(regexp = SKU_REGEX, message = "料號需為 2–64 個英數字、- 或 _，且以英數字開頭 (例如 sanxia-biluochun-LL150)。")
    private String sku;

    @NotNull(message = "請選擇規格類型。")
    private VariantType type;

    @NotBlank(message = "請填寫規格名稱。")
    @Size(max = 50, message = "規格名稱最多 50 個字。")
    private String label;

    @Min(value = 1, message = "淨重需大於 0。")
    @Max(value = 100_000, message = "淨重不可超過 100,000 公克。")
    private Integer netWeightGrams;

    @NotNull(message = "請填寫售價。")
    @Min(value = 1, message = "售價需大於 0。")
    @Max(value = 1_000_000, message = "售價不可超過 1,000,000。")
    private Integer price;

    @Min(value = 0, message = "庫存不可小於 0。")
    @Max(value = 100_000, message = "庫存不可超過 100,000。")
    private Integer stock;

    @Min(value = 0, message = "低庫存門檻不可小於 0。")
    @Max(value = 100_000, message = "低庫存門檻不可超過 100,000。")
    private Integer lowStockThreshold;

    /** 未填時新增預設上架、修改時維持原狀。 */
    private Boolean active;

    @Min(value = 0, message = "排序需介於 0–999。")
    @Max(value = 999, message = "排序需介於 0–999。")
    private Integer sortOrder;

    private Long version;
}
