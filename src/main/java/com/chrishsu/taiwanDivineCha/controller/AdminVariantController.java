package com.chrishsu.taiwanDivineCha.controller;

import com.chrishsu.taiwanDivineCha.dto.PageResponse;
import com.chrishsu.taiwanDivineCha.dto.ProductVariantDto;
import com.chrishsu.taiwanDivineCha.dto.admin.AdminVariantRequest;
import com.chrishsu.taiwanDivineCha.dto.admin.InventoryMovementDto;
import com.chrishsu.taiwanDivineCha.dto.admin.ProductActiveRequest;
import com.chrishsu.taiwanDivineCha.dto.admin.StockAdjustmentRequest;
import com.chrishsu.taiwanDivineCha.model.User;
import com.chrishsu.taiwanDivineCha.service.AdminProductService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.util.List;

/**
 * 後台規格 (SKU) 與庫存 API (/api/admin/** 僅 ROLE_ADMIN)。新增規格在 POST /api/admin/products/{id}/variants。
 * 沒有刪除：用下架代替 (購物車以外鍵參照規格，訂單明細有快照)。
 */
@RestController
@RequestMapping("/api/admin/variants")
@RequiredArgsConstructor
public class AdminVariantController {

    private final AdminProductService adminProductService;

    /** 低庫存提醒：上架規格中 stock <= lowStockThreshold 者 (附商品名稱)，庫存少的在前。 */
    @GetMapping("/low-stock")
    public List<ProductVariantDto> lowStock() {
        return adminProductService.lowStock();
    }

    /** 修改規格 (料號與庫存不變)。body 需帶讀取時的 version；期間被別人改過 → 409。 */
    @PutMapping("/{variantId}")
    public ProductVariantDto update(@PathVariable Long variantId, @Valid @RequestBody AdminVariantRequest request) {
        return adminProductService.updateVariant(variantId, request);
    }

    @PutMapping("/{variantId}/active")
    public ProductVariantDto setActive(@PathVariable Long variantId, @Valid @RequestBody ProductActiveRequest request) {
        return adminProductService.setVariantActive(variantId, request.getActive());
    }

    /** 入庫 / 盤點調整：{delta: +20, note?} 或 {delta: -3}；記入庫存帳 (ADMIN_ADJUST)。 */
    @PostMapping("/{variantId}/stock")
    public ProductVariantDto adjustStock(@AuthenticationPrincipal User admin, @PathVariable Long variantId,
                                         @Valid @RequestBody StockAdjustmentRequest request) {
        return adminProductService.adjustStock(variantId, request.getDelta(), request.getNote(), admin);
    }

    /** 庫存異動紀錄，新的在前。 */
    @GetMapping("/{variantId}/movements")
    public PageResponse<InventoryMovementDto> movements(@PathVariable Long variantId,
                                                        @RequestParam(defaultValue = "0") int page,
                                                        @RequestParam(defaultValue = "20") int size) {
        return adminProductService.movements(variantId, page, size);
    }
}
