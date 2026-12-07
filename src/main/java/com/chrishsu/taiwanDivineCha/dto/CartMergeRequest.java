package com.chrishsu.taiwanDivineCha.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.Data;

import java.util.List;

/** POST /api/cart/merge：登入後把訪客購物車併入會員購物車。 */
@Data
public class CartMergeRequest {

    @NotNull(message = "請提供要合併的購物車內容。")
    @Size(max = 100, message = "購物車最多 100 項商品。")
    private List<@Valid @NotNull(message = "購物車資料不正確。") CartLineRequest> items;
}
