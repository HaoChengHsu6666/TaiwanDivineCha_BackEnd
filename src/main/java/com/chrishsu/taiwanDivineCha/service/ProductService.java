package com.chrishsu.taiwanDivineCha.service;

import com.chrishsu.taiwanDivineCha.dto.ProductDto;

import java.util.List;

/** 前台商品查詢 (只回傳上架商品)。新增 / 修改 / 上下架 / 庫存調整在 AdminProductService。 */
public interface ProductService {

    /**
     * @param category 列舉名稱 (GREEN_TEA) 或中文名稱 (綠茶)；null 代表全部。不認得的分類回傳空清單。
     */
    List<ProductDto> getProducts(String category);

    /** 找不到或已下架都拋 404。 */
    ProductDto getProduct(String id);
}
