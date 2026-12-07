package com.chrishsu.taiwanDivineCha.pricing;

import com.chrishsu.taiwanDivineCha.model.Coupon;
import com.chrishsu.taiwanDivineCha.model.Promotion;

/**
 * 計價結果：finalTotal = itemsSubtotal - promotionDiscount - couponDiscount + shippingFee。
 *
 * @param promotion     套用的自動促銷 (沒有為 null)
 * @param coupon        套用的優惠碼 (沒有輸入或不符合時為 null)
 * @param couponError   有輸入優惠碼但不能使用的原因 (中文，可直接顯示)；可以使用或沒輸入時為 null
 * @param promotionHint 尚未符合任何促銷時，離最近的促銷還差多少 (例如「再買 1 件散茶即可享…」)
 */
public record PricingResult(
        int itemsSubtotal,
        Promotion promotion,
        int promotionDiscount,
        Coupon coupon,
        int couponDiscount,
        String couponError,
        String promotionHint,
        int shippingFee,
        int finalTotal) {
}
