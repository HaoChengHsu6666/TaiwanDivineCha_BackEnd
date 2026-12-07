package com.chrishsu.taiwanDivineCha.constant;

/** 折扣方式 (promotions / coupons 的 discount_type)。 */
public enum DiscountType {
    /** 折抵固定金額 (discount_value 元)。 */
    FIXED_AMOUNT,
    /** 打折：折抵 discount_value % (無條件捨去到元)，可用 max_discount_amount 設上限。 */
    PERCENTAGE
}
