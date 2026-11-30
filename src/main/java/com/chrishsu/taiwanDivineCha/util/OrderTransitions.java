package com.chrishsu.taiwanDivineCha.util;

import com.chrishsu.taiwanDivineCha.constant.DeliveryMethod;
import com.chrishsu.taiwanDivineCha.constant.OrderAction;
import com.chrishsu.taiwanDivineCha.constant.OrderStatus;

import java.util.EnumSet;
import java.util.Set;

/**
 * 訂單狀態流程 (唯一的規則來源；OrderStatusService 據此擋下不合法的變更，前端依 allowedActions 顯示按鈕)。
 *
 * <pre>
 * 宅配 + ATM：   PENDING_PAYMENT ─標記已付款→ PAID ─出貨→ SHIPPED ─完成→ COMPLETED
 *                 └────────── 取消 (待付款 / 已付款) ──────────→ CANCELLED
 * 超商取貨付款： PENDING_PAYMENT ─出貨→ SHIPPED ─完成 (取貨即付款)→ COMPLETED
 *                 └────────── 取消 (待出貨 / 已到店未取貨退回) ──→ CANCELLED
 * </pre>
 * 宅配訂單出貨後不可取消 (退貨需另行處理)；已完成 / 已取消為終止狀態。
 */
public final class OrderTransitions {

    private OrderTransitions() {
    }

    public static Set<OrderAction> allowedActions(DeliveryMethod deliveryMethod, OrderStatus status) {
        boolean pickup = deliveryMethod == DeliveryMethod.STORE_PICKUP;
        return switch (status) {
            case PENDING_PAYMENT -> pickup
                    ? EnumSet.of(OrderAction.SHIP, OrderAction.CANCEL)
                    : EnumSet.of(OrderAction.MARK_PAID, OrderAction.CANCEL);
            case PAID -> EnumSet.of(OrderAction.SHIP, OrderAction.CANCEL);
            case SHIPPED -> pickup
                    ? EnumSet.of(OrderAction.COMPLETE, OrderAction.CANCEL)
                    : EnumSet.of(OrderAction.COMPLETE);
            case COMPLETED, CANCELLED -> EnumSet.noneOf(OrderAction.class);
        };
    }

    public static boolean isAllowed(DeliveryMethod deliveryMethod, OrderStatus status, OrderAction action) {
        return allowedActions(deliveryMethod, status).contains(action);
    }

    /**
     * 顧客自行取消 (我的訂單)：只限尚未付款的訂單 (PENDING_PAYMENT，超商取貨即尚未出貨)。
     * 比後台規則嚴格：已付款需退款、已出貨需退回，都要由後台處理。顧客不能執行其他狀態操作。
     */
    public static boolean customerCanCancel(OrderStatus status) {
        return status == OrderStatus.PENDING_PAYMENT;
    }
}
