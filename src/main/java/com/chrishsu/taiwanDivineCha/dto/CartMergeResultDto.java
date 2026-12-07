package com.chrishsu.taiwanDivineCha.dto;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;

/** 合併結果：合併後的購物車、實際加入的項目數，以及庫存調整 / 已下架等提示 (中文)。 */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class CartMergeResultDto {
    private CartDto cart;
    private int mergedCount;
    private List<String> notices;
}
