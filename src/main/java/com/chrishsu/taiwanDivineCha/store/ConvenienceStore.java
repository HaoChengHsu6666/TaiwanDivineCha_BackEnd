package com.chrishsu.taiwanDivineCha.store;

import com.chrishsu.taiwanDivineCha.constant.StoreChain;

/**
 * 一間超商門市 (唯讀目錄的一筆；也是 GET /api/stores 的 JSON)。
 *
 * @param storeId 6 位數店號 (同一連鎖內唯一)
 * @param name    門市名稱，含品牌，例如「7-ELEVEN 博愛門市」
 */
public record ConvenienceStore(String storeId, StoreChain chain, String name, String city, String district,
                               String address) {
}
