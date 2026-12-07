package com.chrishsu.taiwanDivineCha.constant;

/**
 * 咖啡因含量 (products.caffeine_level)，一般參考值；實際依沖泡方式而異 (冷泡較低)。
 * 前端 core/models/tea-profile.model.ts 的同名型別與中文標籤需同步。
 */
public enum CaffeineLevel {
    CAFFEINE_FREE("無咖啡因"),
    LOW("低"),
    MEDIUM("中"),
    HIGH("高");

    private final String label;

    CaffeineLevel(String label) {
        this.label = label;
    }

    public String getLabel() {
        return label;
    }
}
