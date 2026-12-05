package com.chrishsu.taiwanDivineCha.constant;

/**
 * 訂單狀態。可執行的狀態變更定義在 util/OrderTransitions。
 * JSON 輸出的是列舉名稱；label 只用於後端產生的中文訊息 (前端有自己的標籤表)。
 */
public enum OrderStatus {
    PENDING_PAYMENT("待付款"), // ATM 轉帳待入帳；超商取貨待出貨 (取貨時付款)
    PAID("已付款"),
    SHIPPED("已出貨"),
    COMPLETED("已完成"),
    CANCELLED("已取消"),
    REFUNDED("已退款");   // 已付款的訂單被取消：款項退回 (信用卡由金流退刷；ATM 由店家匯回)

    private final String label;

    OrderStatus(String label) {
        this.label = label;
    }

    public String getLabel() {
        return label;
    }
}
