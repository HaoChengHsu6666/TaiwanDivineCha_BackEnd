package com.chrishsu.taiwanDivineCha.constant;

public enum ProductCategory {
    GREEN_TEA("綠茶"), // 綠茶
    CHIN_TEA("青茶"), // 青茶
    OOLONG_TEA("烏龍茶"), // 烏龍茶
    BLACK_TEA("紅茶"); // 紅茶


    private final String displayName;

    ProductCategory(String displayName) {
        this.displayName = displayName;
    }

    public String getDisplayName() {
        return displayName;
    }

    /**
     * 解析查詢參數：接受列舉名稱 (GREEN_TEA) 或中文名稱 (綠茶)。
     * 前端選單沿用 ?category=綠茶 的網址，後台則送列舉名稱。
     *
     * @return 找不到時回傳 null
     */
    public static ProductCategory fromValue(String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        String trimmed = value.trim();
        for (ProductCategory category : values()) {
            if (category.name().equalsIgnoreCase(trimmed) || category.displayName.equals(trimmed)) {
                return category;
            }
        }
        return null;
    }
}
