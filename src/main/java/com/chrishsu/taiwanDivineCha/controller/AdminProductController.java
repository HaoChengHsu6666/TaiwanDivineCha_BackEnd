package com.chrishsu.taiwanDivineCha.controller;

import com.chrishsu.taiwanDivineCha.constant.ProductCategory;
import com.chrishsu.taiwanDivineCha.dto.ProductDto;
import com.chrishsu.taiwanDivineCha.dto.ProductVariantDto;
import com.chrishsu.taiwanDivineCha.dto.admin.AdminVariantRequest;
import com.chrishsu.taiwanDivineCha.model.User;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import com.chrishsu.taiwanDivineCha.dto.admin.AdminProductRequest;
import com.chrishsu.taiwanDivineCha.dto.admin.ImageUploadResponse;
import com.chrishsu.taiwanDivineCha.dto.admin.ProductActiveRequest;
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
 * 沒有刪除：用下架 (PUT /{id}/active) 代替。規格 (售價、庫存) 的修改見 AdminVariantController。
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
    public ResponseEntity<ProductDto> create(@AuthenticationPrincipal User admin,
                                             @Valid @RequestBody AdminProductRequest request) {
        ProductDto created = adminProductService.create(request, admin);
        return ResponseEntity.created(URI.create("/api/admin/products/" + created.getId())).body(created);
    }

    @PutMapping("/{id}")
    public ProductDto update(@PathVariable String id, @Valid @RequestBody AdminProductRequest request) {
        return adminProductService.update(id, request);
    }

    /** 茶品屬性與沖泡建議：整組取代，null 代表清除 (商品本身的 PUT 不會動到這些資料)。 */
    @PutMapping("/{id}/tea-profile")
    public ProductDto updateTeaProfile(@PathVariable String id,
                                       @Valid @RequestBody com.chrishsu.taiwanDivineCha.dto.admin.TeaProfileRequest request) {
        return adminProductService.updateTeaProfile(id, request);
    }

    /** 為商品新增規格 (料號重複 → 409)；期初庫存記入庫存帳。 */
    @PostMapping("/{id}/variants")
    public ResponseEntity<ProductVariantDto> addVariant(@AuthenticationPrincipal User admin, @PathVariable String id,
                                                        @Valid @RequestBody AdminVariantRequest request) {
        ProductVariantDto created = adminProductService.addVariant(id, request, admin);
        return ResponseEntity.created(URI.create("/api/admin/variants/" + created.getId())).body(created);
    }

    @PutMapping("/{id}/active")
    public ProductDto setActive(@PathVariable String id, @Valid @RequestBody ProductActiveRequest request) {
        return adminProductService.setActive(id, request.getActive());
    }
}
