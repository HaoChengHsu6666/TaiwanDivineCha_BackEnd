package com.chrishsu.taiwanDivineCha.pricing;

import com.chrishsu.taiwanDivineCha.model.ProductVariant;

/** 計價的一列：規格 (目前售價) × 數量。 */
public record PricingLine(ProductVariant variant, int quantity) {

    public int subtotal() {
        return variant.getPrice() * quantity;
    }
}
