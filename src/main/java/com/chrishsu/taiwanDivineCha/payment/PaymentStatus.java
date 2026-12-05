package com.chrishsu.taiwanDivineCha.payment;

/** 一次付款嘗試的狀態。 */
public enum PaymentStatus {
    PENDING("等待付款"),
    PAID("已付款"),
    FAILED("付款失敗"),
    /** 已退款 (模擬金流直接完成)。 */
    REFUNDED("已退款"),
    /** 需在金流商後台辦理退款 (stage / production 尚未串接退款 API)。 */
    REFUND_PENDING("待退款");

    private final String label;

    PaymentStatus(String label) {
        this.label = label;
    }

    public String getLabel() {
        return label;
    }

    public boolean isSettled() {
        return this == PAID || this == REFUNDED || this == REFUND_PENDING;
    }
}
