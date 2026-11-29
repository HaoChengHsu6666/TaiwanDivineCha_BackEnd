package com.chrishsu.taiwanDivineCha.notification;

import com.chrishsu.taiwanDivineCha.constant.OrderAction;

import java.util.Optional;

/** 會寄通知信給顧客的訂單事件。完成訂單 (COMPLETE) 不寄信。 */
public enum OrderNotificationType {
    CREATED("訂單成立通知"),
    PAID("付款確認通知"),
    SHIPPED("出貨通知"),
    CANCELLED("訂單取消通知");

    private final String title;

    OrderNotificationType(String title) {
        this.title = title;
    }

    public String getTitle() {
        return title;
    }

    /** 狀態操作 → 通知類型 (COMPLETE 沒有通知)。 */
    public static Optional<OrderNotificationType> forAction(OrderAction action) {
        return switch (action) {
            case MARK_PAID -> Optional.of(PAID);
            case SHIP -> Optional.of(SHIPPED);
            case CANCEL -> Optional.of(CANCELLED);
            case COMPLETE -> Optional.empty();
        };
    }
}
