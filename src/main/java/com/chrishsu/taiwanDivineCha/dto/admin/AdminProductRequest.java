package com.chrishsu.taiwanDivineCha.dto.admin;

import com.chrishsu.taiwanDivineCha.constant.ProductCategory;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import lombok.Data;

import java.util.List;

/**
 * 後台新增 / 修改商品 (POST、PUT /api/admin/products)。
 * - id 只在新增時使用 (之後不可修改：購物車與訂單明細都以它參照商品)。
 * - 售價與庫存在規格上：variants 只在新增時使用，之後用規格 API 管理。
 * 前端 admin-product-form 的驗證需與這裡一致。
 */
@Data
public class AdminProductRequest {

    public static final String ID_REGEX = "^[A-Za-z0-9][A-Za-z0-9_-]{1,99}$";

    @Pattern(regexp = ID_REGEX, message = "商品代碼需為 2–100 個英數字、- 或 _，且以英數字開頭 (例如 sanxia-biluochun)。")
    private String id;

    @NotBlank(message = "請填寫商品名稱。")
    @Size(max = 100, message = "商品名稱最多 100 個字。")
    private String name;

    @NotNull(message = "請選擇茶品分類。")
    private ProductCategory category;

    @NotBlank(message = "請填寫商品圖片路徑。")
    @Size(max = 255, message = "圖片路徑最多 255 個字元。")
    private String imageUrl;

    @Size(max = 10, message = "細節圖片最多 10 張。")
    private List<@Size(max = 255, message = "圖片路徑最多 255 個字元。") String> detailImages;

    @NotBlank(message = "請填寫商品描述。")
    @Size(max = 2000, message = "商品描述最多 2000 個字。")
    private String description;

    /** 只在新增時使用 (至少一個規格)；之後的規格以 /api/admin/products/{id}/variants、/api/admin/variants/{id} 管理。 */
    @Size(max = 20, message = "規格最多 20 個。")
    private List<@Valid AdminVariantRequest> variants;

    @Size(max = 10, message = "特色最多 10 項。")
    private List<@Size(max = 50, message = "每項特色最多 50 個字。") String> features;

    @Size(max = 100, message = "產地最多 100 個字。")
    private String origin;

    /** 茶品屬性：只在新增時使用 (可省略)；之後以 PUT /api/admin/products/{id}/tea-profile 修改。 */
    @Valid
    private com.chrishsu.taiwanDivineCha.dto.TeaProfileDto teaProfile;

    /** 沖泡建議：只在新增時使用 (可省略)；之後以 PUT /api/admin/products/{id}/tea-profile 修改。 */
    @Valid
    private com.chrishsu.taiwanDivineCha.dto.BrewGuideDto brewGuide;

    /** 未填時新增預設上架、修改時維持原狀。 */
    private Boolean active;
}
