package com.chrishsu.taiwanDivineCha.dto;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;

/**
 * 購物車預覽 (伺服器計算的金額)：finalTotal = itemsSubtotal - promotionDiscount - couponDiscount + shippingFee。
 * lines 包含已下架 (active = false，不計入金額) 與庫存不足的項目，讓前端提示；訪客購物車中已不存在的規格不會出現。
 */
@Data
public class CartPreviewDto {

    private List<CartItemDto> lines;
    /** 所有項目的數量合計 (頁首購物車徽章)。 */
    private int totalQuantity;
    private int itemsSubtotal;
    private AppliedPromotion promotion;
    private int promotionDiscount;
    /** 尚未符合促銷時的提示，例如「再買 1 件散茶即可享「品茗三件組優惠」」。 */
    private String promotionHint;
    private AppliedCoupon coupon;
    private int couponDiscount;
    /** 有輸入優惠碼但不能使用時的原因 (中文)；此時 coupon 為 null。 */
    private String couponError;
    private int shippingFee;
    private int finalTotal;

    @Data
    @NoArgsConstructor
    @AllArgsConstructor
    public static class AppliedPromotion {
        private Long id;
        private String name;
        private String description;
    }

    @Data
    @NoArgsConstructor
    @AllArgsConstructor
    public static class AppliedCoupon {
        private String code;
        private String description;
    }
}
