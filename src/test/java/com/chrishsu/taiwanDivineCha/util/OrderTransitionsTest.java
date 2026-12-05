package com.chrishsu.taiwanDivineCha.util;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import com.chrishsu.taiwanDivineCha.constant.DeliveryMethod;
import com.chrishsu.taiwanDivineCha.constant.OrderAction;
import com.chrishsu.taiwanDivineCha.constant.OrderStatus;

import java.util.Arrays;
import java.util.EnumSet;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;

/** 訂單狀態流程表：每個 (寄貨方式, 狀態) 可執行的操作。改流程時先改這張表。 */
class OrderTransitionsTest {

    @ParameterizedTest(name = "{0} / {1} → {2}")
    @CsvSource({
            // 宅配 + ATM：先付款再出貨；出貨後不可取消
            "HOME_DELIVERY, PENDING_PAYMENT, MARK_PAID CANCEL",
            "HOME_DELIVERY, PAID,            SHIP CANCEL",
            "HOME_DELIVERY, SHIPPED,         COMPLETE",
            "HOME_DELIVERY, COMPLETED,       ''",
            "HOME_DELIVERY, CANCELLED,       ''",
            "HOME_DELIVERY, REFUNDED,        ''",
            // 超商取貨付款：不經過「已付款」；到店未取貨可取消 (退回)
            "STORE_PICKUP,  PENDING_PAYMENT, SHIP CANCEL",
            "STORE_PICKUP,  SHIPPED,         COMPLETE CANCEL",
            "STORE_PICKUP,  COMPLETED,       ''",
            "STORE_PICKUP,  CANCELLED,       ''",
            "STORE_PICKUP,  REFUNDED,        ''",
    })
    void allowedActionsFollowTheFlow(DeliveryMethod delivery, OrderStatus status, String expected) {
        Set<OrderAction> expectedActions = EnumSet.noneOf(OrderAction.class);
        if (!expected.isBlank()) {
            Arrays.stream(expected.trim().split("\\s+")).map(OrderAction::valueOf).forEach(expectedActions::add);
        }
        assertThat(OrderTransitions.allowedActions(delivery, status)).isEqualTo(expectedActions);
    }

    /** 已付款的訂單取消 → 已退款；其他 → 已取消。 */
    @ParameterizedTest
    @CsvSource({"PENDING_PAYMENT, CANCELLED", "PAID, REFUNDED", "SHIPPED, CANCELLED"})
    void cancellingAPaidOrderRefundsIt(OrderStatus from, OrderStatus expected) {
        assertThat(OrderTransitions.cancelledStatus(from)).isEqualTo(expected);
    }

    /** 信用卡的「已付款」只能來自金流通知，後台不能手動標記；其他操作不受影響。 */
    @org.junit.jupiter.api.Test
    void adminCannotMarkCardOrdersPaid() {
        assertThat(OrderTransitions.adminMayApply(com.chrishsu.taiwanDivineCha.constant.PaymentMethod.CREDIT_CARD,
                OrderAction.MARK_PAID)).isFalse();
        assertThat(OrderTransitions.adminMayApply(com.chrishsu.taiwanDivineCha.constant.PaymentMethod.CREDIT_CARD,
                OrderAction.CANCEL)).isTrue();
        assertThat(OrderTransitions.adminMayApply(com.chrishsu.taiwanDivineCha.constant.PaymentMethod.ATM_TRANSFER,
                OrderAction.MARK_PAID)).isTrue();
    }

    @ParameterizedTest
    @CsvSource({"MARK_PAID, PAID", "SHIP, SHIPPED", "COMPLETE, COMPLETED", "CANCEL, CANCELLED"})
    void eachActionHasOneTargetStatus(OrderAction action, OrderStatus target) {
        assertThat(action.getTargetStatus()).isEqualTo(target);
    }
}
