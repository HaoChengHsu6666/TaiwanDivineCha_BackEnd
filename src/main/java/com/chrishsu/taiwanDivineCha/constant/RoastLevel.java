package com.chrishsu.taiwanDivineCha.constant;

/**
 * 焙火程度 (products.roast_level)。綠茶與清香型高山茶不焙火。
 * 前端 core/models/tea-profile.model.ts 的同名型別與中文標籤需同步。
 */
public enum RoastLevel {
    NONE("不焙火"),
    LIGHT("輕焙火"),
    MEDIUM("中焙火"),
    HEAVY("重焙火");

    private final String label;

    RoastLevel(String label) {
        this.label = label;
    }

    public String getLabel() {
        return label;
    }
}
