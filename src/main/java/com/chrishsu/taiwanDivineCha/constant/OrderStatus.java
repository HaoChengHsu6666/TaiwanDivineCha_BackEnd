package com.chrishsu.taiwanDivineCha.constant;

/** 訂單狀態。目前建立訂單一律為 PENDING_PAYMENT，其餘狀態留待後台 / 金流串接時使用。 */
public enum OrderStatus {
    PENDING_PAYMENT, // 待付款 (ATM 轉帳待入帳、超商取貨付款待取貨)
    PAID,            // 已付款
    SHIPPED,         // 已出貨
    COMPLETED,       // 已完成
    CANCELLED        // 已取消
}
