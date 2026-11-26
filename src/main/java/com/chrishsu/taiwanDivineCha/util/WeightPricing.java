package com.chrishsu.taiwanDivineCha.util;

import java.util.Set;

/**
 * 依重量換算單價：Product.price 是一斤 (600g) 的價格。
 * 購物車 (CartServiceImpl) 與訂單 (OrderServiceImpl) 都用這裡計算，確保結帳金額與購物車顯示一致。
 * 前端商品頁的重量選項 (600 / 300 / 150) 需與 SUPPORTED_WEIGHTS 同步。
 */
public final class WeightPricing {

    /** 一斤、半斤、四兩 (公克)。 */
    public static final Set<Integer> SUPPORTED_WEIGHTS = Set.of(600, 300, 150);

    private WeightPricing() {
    }

    public static boolean isSupported(Integer weight) {
        return weight != null && SUPPORTED_WEIGHTS.contains(weight);
    }

    /** 300g (半斤) ×0.5、150g (四兩) ×0.25，其他重量 ×1，四捨五入到元。 */
    public static int unitPrice(int pricePerJin, int weight) {
        double multiplier = 1.0;
        if (weight == 300) {
            multiplier = 0.5;
        } else if (weight == 150) {
            multiplier = 0.25;
        }
        return (int) Math.round(pricePerJin * multiplier);
    }
}
