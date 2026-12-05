package com.chrishsu.taiwanDivineCha.constant;

/**
 * 商品規格類型 (product_variants.type)。前端 core/models/product.model.ts 的 VariantType 需同步。
 */
public enum VariantType {
    LOOSE_LEAF("散茶"),
    TEA_BAG("茶包"),
    GIFT_BOX("禮盒");

    private final String label;

    VariantType(String label) {
        this.label = label;
    }

    public String getLabel() {
        return label;
    }
}
