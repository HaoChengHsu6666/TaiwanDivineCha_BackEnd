package com.chrishsu.taiwanDivineCha.constant;

/** 訂單狀態異動的執行者類型 (記錄在 order_status_history)。 */
public enum OrderActorType {
    CUSTOMER, // 顧客 (建立訂單)
    ADMIN,    // 後台管理員
    SYSTEM    // 系統排程 (例如逾期未付款自動取消)
}
