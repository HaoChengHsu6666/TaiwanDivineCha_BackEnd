package com.chrishsu.taiwanDivineCha.notification;

/** 訂單通知事件：在交易內發布，交易提交後由 OrderNotificationListener 寄信 (回滾則不寄)。 */
public record OrderNotificationEvent(OrderNotificationType type, OrderMailSnapshot order) {
}
