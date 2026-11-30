package com.chrishsu.taiwanDivineCha.store;

import com.chrishsu.taiwanDivineCha.constant.StoreChain;

import java.util.List;
import java.util.Optional;

/**
 * 超商門市目錄 (唯讀)。目前實作為 CsvStoreCatalog (啟動時載入 CSV)。
 * 日後改用綠界物流地圖時，門市由綠界回傳 (chain、店號、名稱、地址)，訂單欄位不需變更；
 * 屆時可改寫 find() 的驗證來源 (例如查詢暫存的綠界回傳結果)。
 */
public interface StoreCatalog {

    int MAX_RESULTS = 200;

    /** 有門市的縣市與行政區 (依目錄順序)。chain 為 null 代表所有連鎖。 */
    List<CityDistricts> cities(StoreChain chain);

    /**
     * 搜尋門市；條件皆可省略。keyword 比對門市名稱、地址或店號 (不分大小寫、「臺」視同「台」、忽略空白)。
     * 最多回傳 limit 筆 (1–{@value #MAX_RESULTS})。
     */
    List<ConvenienceStore> search(StoreChain chain, String city, String district, String keyword, int limit);

    /** 下單驗證用：依連鎖與店號找門市。 */
    Optional<ConvenienceStore> find(StoreChain chain, String storeId);
}
