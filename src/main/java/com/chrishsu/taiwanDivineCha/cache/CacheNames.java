package com.chrishsu.taiwanDivineCha.cache;

/** 快取名稱 (CacheConfig 中每個都有大小上限與存活時間)。 */
public final class CacheNames {

    /** 上架商品目錄 (含規格、售價、庫存、茶品資料)：GET /api/products、/api/products/{id} 都由它提供。 */
    public static final String PRODUCTS = "products";

    /** 啟用中的自動促銷 (期間由 PricingService 每次依現在時間判斷)。 */
    public static final String ACTIVE_PROMOTIONS = "activePromotions";

    private CacheNames() {
    }
}
