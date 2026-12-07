package com.chrishsu.taiwanDivineCha.constant;

/**
 * 發酵 (氧化) 程度 (products.oxidation_level)。綠茶不發酵、紅茶全發酵、普洱熟茶為後發酵。
 * 前端 core/models/tea-profile.model.ts 的同名型別與中文標籤需同步。
 */
public enum OxidationLevel {
    UNFERMENTED("不發酵"),
    LIGHT("輕發酵"),
    MEDIUM("中發酵"),
    HEAVY("重發酵"),
    FULL("全發酵"),
    POST_FERMENTED("後發酵");

    private final String label;

    OxidationLevel(String label) {
        this.label = label;
    }

    public String getLabel() {
        return label;
    }
}
