package com.chrishsu.taiwanDivineCha.constant;

/**
 * 庫存異動原因 (inventory_movements.reason)。規格的 stock 永遠等於它所有異動 delta 的總和。
 */
public enum InventoryReason {
    /** 期初庫存：新增規格時的初始庫存，或 V2 migration 轉入的舊庫存。 */
    INITIAL("期初庫存"),
    /** 下單扣庫存。 */
    ORDER("訂單扣庫存"),
    /** 顧客或後台取消訂單，回補庫存。 */
    CANCEL("取消回補"),
    /** 逾期未付款由系統取消，回補庫存。 */
    EXPIRY("逾期取消回補"),
    /** 後台入庫 / 盤點調整。 */
    ADMIN_ADJUST("後台調整");

    private final String label;

    InventoryReason(String label) {
        this.label = label;
    }

    public String getLabel() {
        return label;
    }
}
