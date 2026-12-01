package com.chrishsu.taiwanDivineCha.controller;

import com.chrishsu.taiwanDivineCha.constant.ProductCategory;
import com.chrishsu.taiwanDivineCha.dto.ProductDto;
import com.chrishsu.taiwanDivineCha.dto.admin.AdminProductRequest;
import com.chrishsu.taiwanDivineCha.dto.admin.ImageUploadResponse;
import com.chrishsu.taiwanDivineCha.dto.admin.ProductActiveRequest;
import com.chrishsu.taiwanDivineCha.dto.admin.StockAdjustmentRequest;
import com.chrishsu.taiwanDivineCha.service.AdminProductService;
import com.chrishsu.taiwanDivineCha.storage.ProductImageStorage;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.net.URI;
import java.util.List;

/**
 * 後台商品管理 API (/api/admin/** 僅 ROLE_ADMIN)。錯誤回應由 ApiExceptionHandler 統一轉成 {message}。
 * 沒有刪除：用下架 (PUT /{id}/active) 代替。
 */
@RestController
@RequestMapping("/api/admin/products")
@RequiredArgsConstructor
public class AdminProductController {

    private final AdminProductService adminProductService;
    private final ProductImageStorage productImageStorage;

    /** 例：GET /api/admin/products?q=烏龍&category=OOLONG_TEA&active=false */
    @GetMapping
    public List<ProductDto> search(@RequestParam(name = "q", required = false) String keyword,
                                   @RequestParam(required = false) ProductCategory category,
                                   @RequestParam(required = false) Boolean active) {
        return adminProductService.search(keyword, category, active);
    }

    /**
     * 上傳商品圖片 (multipart，欄位 file)：只接受 JPEG / PNG / WebP、5 MB 以內 → {"url": "/uploads/products/<uuid>.<ext>"}。
     * 回傳的網址可填入商品的主圖或細節圖；檔案由 GET /uploads/** 公開提供。
     */
    @PostMapping(value = "/images", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ImageUploadResponse uploadImage(@RequestParam("file") MultipartFile file) {
        return new ImageUploadResponse(productImageStorage.store(file));
    }

    @GetMapping("/{id}")
    public ProductDto get(@PathVariable String id) {
        return adminProductService.get(id);
    }

    @PostMapping
    public ResponseEntity<ProductDto> create(@Valid @RequestBody AdminProductRequest request) {
        ProductDto created = adminProductService.create(request);
        return ResponseEntity.created(URI.create("/api/admin/products/" + created.getId())).body(created);
    }

    @PutMapping("/{id}")
    public ProductDto update(@PathVariable String id, @Valid @RequestBody AdminProductRequest request) {
        return adminProductService.update(id, request);
    }

    /** 入庫 / 盤點調整：{delta: +20} 或 {delta: -3}。 */
    @PostMapping("/{id}/stock")
    public ProductDto adjustStock(@PathVariable String id, @Valid @RequestBody StockAdjustmentRequest request) {
        return adminProductService.adjustStock(id, request.getDelta());
    }

    @PutMapping("/{id}/active")
    public ProductDto setActive(@PathVariable String id, @Valid @RequestBody ProductActiveRequest request) {
        return adminProductService.setActive(id, request.getActive());
    }
}
