package com.chrishsu.taiwanDivineCha.dto;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

/** 訪客購物車 (前端 localStorage) 的一列：規格與數量。 */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class CartLineRequest {

    @NotNull(message = "請選擇商品規格。")
    private Long variantId;

    @NotNull(message = "請填寫數量。")
    @Min(value = 1, message = "數量至少為 1。")
    @Max(value = 999, message = "單次數量不可超過 999。")
    private Integer quantity;
}
