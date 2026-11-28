package com.chrishsu.taiwanDivineCha.constant;

/** 對訂單可執行的狀態操作 (後台、逾期排程、未來的金流回呼共用)。 */
public enum OrderAction {
    MARK_PAID("標記已付款", OrderStatus.PAID),
    SHIP("出貨", OrderStatus.SHIPPED),
    COMPLETE("完成訂單", OrderStatus.COMPLETED),
    CANCEL("取消訂單", OrderStatus.CANCELLED);

    private final String label;
    private final OrderStatus targetStatus;

    OrderAction(String label, OrderStatus targetStatus) {
        this.label = label;
        this.targetStatus = targetStatus;
    }

    public String getLabel() {
        return label;
    }

    public OrderStatus getTargetStatus() {
        return targetStatus;
    }
}
