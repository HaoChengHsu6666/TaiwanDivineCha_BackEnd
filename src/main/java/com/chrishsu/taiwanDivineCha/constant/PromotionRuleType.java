package com.chrishsu.taiwanDivineCha.constant;

/** 自動促銷的條件 (promotions.rule_type)。 */
public enum PromotionRuleType {
    /** 符合範圍的商品件數 (數量加總) 達 min_quantity。 */
    MIN_QUANTITY,
    /** 符合範圍的商品金額達 min_amount。 */
    MIN_AMOUNT
}
