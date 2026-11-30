package com.chrishsu.taiwanDivineCha.constant;

/** 超商連鎖 (超商取貨)。JSON 為列舉名稱；前端 core/models/store.model.ts 的 STORE_CHAIN_LABELS 需一致。 */
public enum StoreChain {
    SEVEN_ELEVEN("7-ELEVEN"),
    FAMILY_MART("全家便利商店"),
    HI_LIFE("萊爾富");

    private final String label;

    StoreChain(String label) {
        this.label = label;
    }

    public String getLabel() {
        return label;
    }
}
