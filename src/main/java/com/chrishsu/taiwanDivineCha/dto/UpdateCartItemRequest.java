package com.chrishsu.taiwanDivineCha.dto;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import lombok.Data;

@Data
public class UpdateCartItemRequest {

    @NotBlank(message = "缺少商品代碼。")
    private String productId;

    @NotNull(message = "請填寫數量。")
    @Min(value = 0, message = "數量不可小於 0。") // 允許數量為0，表示刪除該商品
    private Integer quantity;

    @NotNull(message = "請選擇重量規格。")
    private Integer weight;
}