package com.chrishsu.taiwanDivineCha.controller;

import com.chrishsu.taiwanDivineCha.constant.StoreChain;
import com.chrishsu.taiwanDivineCha.store.CityDistricts;
import com.chrishsu.taiwanDivineCha.store.ConvenienceStore;
import com.chrishsu.taiwanDivineCha.store.StoreCatalog;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * 超商門市查詢 (公開、唯讀；SecurityConfig 允許 GET /api/stores/**)。結帳頁的門市選擇視窗使用。
 * 錯誤 (例如不認得的 chain) 由 ApiExceptionHandler 轉成 400 {message}。
 */
@RestController
@RequestMapping("/api/stores")
@RequiredArgsConstructor
public class StoreController {

    private final StoreCatalog storeCatalog;

    /** 有門市的縣市與行政區；可依連鎖篩選。例：GET /api/stores/cities?chain=HI_LIFE */
    @GetMapping("/cities")
    public List<CityDistricts> cities(@RequestParam(required = false) StoreChain chain) {
        return storeCatalog.cities(chain);
    }

    /**
     * 搜尋門市，條件皆可省略，最多 limit 筆 (預設 100、上限 200)。
     * 例：GET /api/stores?chain=SEVEN_ELEVEN&city=台北市&district=中正區&q=博愛
     */
    @GetMapping
    public List<ConvenienceStore> search(@RequestParam(required = false) StoreChain chain,
                                         @RequestParam(required = false) String city,
                                         @RequestParam(required = false) String district,
                                         @RequestParam(name = "q", required = false) String keyword,
                                         @RequestParam(defaultValue = "100") int limit) {
        return storeCatalog.search(chain, city, district, keyword, limit);
    }
}
