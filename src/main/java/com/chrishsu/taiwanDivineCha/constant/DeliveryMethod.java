package com.chrishsu.taiwanDivineCha.constant;

/** 寄貨方式。前端 checkout 送出的值必須與這裡的名稱一致。 */
public enum DeliveryMethod {
    HOME_DELIVERY, // 宅配到府：需要宅配地址
    STORE_PICKUP   // 超商取貨：需要取貨門市，僅能取貨付款
}
