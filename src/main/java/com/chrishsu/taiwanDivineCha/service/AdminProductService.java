package com.chrishsu.taiwanDivineCha.service;

import com.chrishsu.taiwanDivineCha.constant.ProductCategory;
import com.chrishsu.taiwanDivineCha.dto.PageResponse;
import com.chrishsu.taiwanDivineCha.dto.ProductDto;
import com.chrishsu.taiwanDivineCha.dto.ProductVariantDto;
import com.chrishsu.taiwanDivineCha.dto.admin.AdminProductRequest;
import com.chrishsu.taiwanDivineCha.dto.admin.AdminVariantRequest;
import com.chrishsu.taiwanDivineCha.dto.admin.InventoryMovementDto;
import com.chrishsu.taiwanDivineCha.model.User;

import java.util.List;

/**
 * 後台商品與規格管理 (僅 ADMIN；權限由 SecurityConfig 的 /api/admin/** 規則控管)。
 * 不提供刪除：商品與規格都用下架代替 (購物車以外鍵參照，歷史訂單有自己的快照)。
 */
public interface AdminProductService {

    /** 全部商品 (含下架)，依建立順序。條件皆可省略；keyword 比對代碼或名稱。 */
    List<ProductDto> search(String keyword, ProductCategory category, Boolean active);

    ProductDto get(String id);

    /** 新增商品與它的規格 (至少一個)；代碼或料號重複 → 409。期初庫存記入庫存帳。 */
    ProductDto create(AdminProductRequest request, User actor);

    /** 只更新商品本身的欄位 (不動代碼與規格)。 */
    ProductDto update(String id, AdminProductRequest request);

    /** 整組取代茶品屬性與沖泡建議 (null = 清除)；不動商品其他欄位。 */
    ProductDto updateTeaProfile(String id, com.chrishsu.taiwanDivineCha.dto.admin.TeaProfileRequest request);

    ProductDto setActive(String id, boolean active);

    /** 為商品新增規格；料號重複 → 409。 */
    ProductVariantDto addVariant(String productId, AdminVariantRequest request, User actor);

    /** 修改規格 (不動料號與庫存)。request.version 與資料庫不同 → 409。 */
    ProductVariantDto updateVariant(Long variantId, AdminVariantRequest request);

    ProductVariantDto setVariantActive(Long variantId, boolean active);

    /** 以增減量調整規格庫存 (記入庫存帳)；調整後小於 0 → 409。 */
    ProductVariantDto adjustStock(Long variantId, int delta, String note, User actor);

    PageResponse<InventoryMovementDto> movements(Long variantId, int page, int size);

    /** 上架規格中庫存小於或等於門檻者，庫存少的在前。 */
    List<ProductVariantDto> lowStock();
}
