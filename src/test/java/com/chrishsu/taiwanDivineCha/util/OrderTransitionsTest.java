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
            // 超商取貨付款：不經過「已付款」；到店未取貨可取消 (退回)
            "STORE_PICKUP,  PENDING_PAYMENT, SHIP CANCEL",
            "STORE_PICKUP,  SHIPPED,         COMPLETE CANCEL",
            "STORE_PICKUP,  COMPLETED,       ''",
            "STORE_PICKUP,  CANCELLED,       ''",
    })
    void allowedActionsFollowTheFlow(DeliveryMethod delivery, OrderStatus status, String expected) {
        Set<OrderAction> expectedActions = EnumSet.noneOf(OrderAction.class);
        if (!expected.isBlank()) {
            Arrays.stream(expected.trim().split("\\s+")).map(OrderAction::valueOf).forEach(expectedActions::add);
        }
        assertThat(OrderTransitions.allowedActions(delivery, status)).isEqualTo(expectedActions);
    }

    @ParameterizedTest
    @CsvSource({"MARK_PAID, PAID", "SHIP, SHIPPED", "COMPLETE, COMPLETED", "CANCEL, CANCELLED"})
    void eachActionHasOneTargetStatus(OrderAction action, OrderStatus target) {
        assertThat(action.getTargetStatus()).isEqualTo(target);
    }
}
