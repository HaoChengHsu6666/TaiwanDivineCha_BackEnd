package com.chrishsu.taiwanDivineCha.dto;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import lombok.Data;

@Data
public class AddToCartRequest {

    @NotBlank(message = "缺少商品代碼。")
    private String productId;

    @NotNull(message = "請填寫數量。")
    @Min(value = 1, message = "數量至少為 1。")
    private Integer quantity;

    @NotNull(message = "請選擇重量規格。")
    private Integer weight;
}
