package com.chrishsu.taiwanDivineCha.service;

import com.chrishsu.taiwanDivineCha.constant.OrderActorType;
import com.chrishsu.taiwanDivineCha.model.User;

/** 執行訂單狀態變更的人 (寫入 order_status_history)。系統排程沒有 user。 */
public record OrderActor(OrderActorType type, User user) {

    public static OrderActor customer(User user) {
        return new OrderActor(OrderActorType.CUSTOMER, user);
    }

    public static OrderActor admin(User user) {
        return new OrderActor(OrderActorType.ADMIN, user);
    }

    public static OrderActor system() {
        return new OrderActor(OrderActorType.SYSTEM, null);
    }

    /** 給 log 用：只記 id，不記 email。 */
    public String describe() {
        return user == null ? type.name() : type.name() + "#" + user.getUserId();
    }
}
