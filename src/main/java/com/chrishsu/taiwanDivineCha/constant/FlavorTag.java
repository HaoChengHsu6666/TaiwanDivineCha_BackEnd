package com.chrishsu.taiwanDivineCha.constant;

/**
 * 風味標籤 (products.flavor_tags，逗號分隔的列舉名稱)。風味輪與找茶測驗都用這組標籤。
 * 前端 core/models/tea-profile.model.ts 的同名型別與中文標籤需同步。
 */
public enum FlavorTag {
    FLORAL("花香"),
    FRUITY("果香"),
    HONEY("蜜香"),
    CREAMY("奶香"),
    ROASTED("焙火香"),
    WOODSY("木質香"),
    FRESH_GRASS("青草香"),
    NUTTY("堅果香"),
    SPICED("辛香");

    private final String label;

    FlavorTag(String label) {
        this.label = label;
    }

    public String getLabel() {
        return label;
    }
}
