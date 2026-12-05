package com.chrishsu.taiwanDivineCha.dto;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import lombok.Data;

/** POST /api/cart/items：把某個規格加入購物車 (已在購物車則累加數量)。 */
@Data
public class AddToCartRequest {
    @NotNull(message = "請選擇商品規格。")
    private Long variantId;

    @NotNull(message = "請填寫數量。")
    @Min(value = 1, message = "數量至少為 1。")
    @Max(value = 999, message = "單次數量不可超過 999。")
    private Integer quantity;
}
