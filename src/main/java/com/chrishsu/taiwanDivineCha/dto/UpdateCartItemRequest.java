package com.chrishsu.taiwanDivineCha.dto;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import lombok.Data;

/** PUT /api/cart/items：把購物車內某規格的數量改為 quantity (0 = 移除)。 */
@Data
public class UpdateCartItemRequest {
    @NotNull(message = "請選擇商品規格。")
    private Long variantId;

    @NotNull(message = "請填寫數量。")
    @Min(value = 0, message = "數量不可小於 0。") // 0 表示刪除該項目
    @Max(value = 999, message = "數量不可超過 999。")
    private Integer quantity;
}
