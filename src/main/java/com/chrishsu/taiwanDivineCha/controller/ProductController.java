package com.chrishsu.taiwanDivineCha.controller;

import com.chrishsu.taiwanDivineCha.dto.ProductDto;
import com.chrishsu.taiwanDivineCha.service.ProductService;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

import java.util.List;

/**
 * 前台商品 API (公開，不需登入)。只回傳上架商品。
 * 新增 / 修改 / 上下架 / 庫存在 AdminProductController (/api/admin/products，僅 ADMIN)。
 */
@RestController
@RequestMapping("/api/products")
@RequiredArgsConstructor
public class ProductController {

    private final ProductService productService;

    /** 例：GET /api/products?category=綠茶 (也接受 GREEN_TEA)。 */
    @GetMapping
    public List<ProductDto> getProducts(@RequestParam(required = false) String category) {
        return productService.getProducts(category);
    }

    @GetMapping("/{id}")
    public ProductDto getProduct(@PathVariable String id) {
        return productService.getProduct(id);
    }
}
