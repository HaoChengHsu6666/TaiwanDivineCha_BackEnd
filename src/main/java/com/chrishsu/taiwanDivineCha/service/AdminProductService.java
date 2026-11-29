package com.chrishsu.taiwanDivineCha.service;

import com.chrishsu.taiwanDivineCha.constant.ProductCategory;
import com.chrishsu.taiwanDivineCha.dto.ProductDto;
import com.chrishsu.taiwanDivineCha.dto.admin.AdminProductRequest;

import java.util.List;

/**
 * 後台商品管理 (僅 ADMIN；權限由 SecurityConfig 的 /api/admin/** 規則控管)。
 * 不提供刪除：下架即可 (購物車以外鍵參照商品，歷史訂單有自己的快照)。
 */
public interface AdminProductService {

    /** 全部商品 (含下架)，依建立順序。條件皆可省略；keyword 比對代碼或名稱。 */
    List<ProductDto> search(String keyword, ProductCategory category, Boolean active);

    ProductDto get(String id);

    /** 代碼重複 → 409。 */
    ProductDto create(AdminProductRequest request);

    /** 不會改變代碼與庫存 (庫存請用 adjustStock)。 */
    ProductDto update(String id, AdminProductRequest request);

    /** 以增減量調整庫存；調整後小於 0 → 409。 */
    ProductDto adjustStock(String id, int delta);

    ProductDto setActive(String id, boolean active);
}
