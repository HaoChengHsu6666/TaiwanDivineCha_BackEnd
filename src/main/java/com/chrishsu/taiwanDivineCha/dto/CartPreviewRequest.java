package com.chrishsu.taiwanDivineCha.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.Data;

import java.util.List;

/**
 * POST /api/cart/preview (公開)。items 有值時計算這些商品 (訪客購物車)；省略時計算登入會員的伺服器購物車。
 */
@Data
public class CartPreviewRequest {

    @Size(max = 100, message = "購物車最多 100 項商品。")
    private List<@Valid @NotNull(message = "購物車資料不正確。") CartLineRequest> items;

    @Size(max = 32, message = "優惠碼最多 32 個字元。")
    private String couponCode;
}
