package com.chrishsu.taiwanDivineCha.mapper;

import com.chrishsu.taiwanDivineCha.dto.ProductDto;
import com.chrishsu.taiwanDivineCha.dto.ProductVariantDto;
import com.chrishsu.taiwanDivineCha.dto.admin.AdminProductRequest;
import com.chrishsu.taiwanDivineCha.dto.admin.AdminVariantRequest;
import com.chrishsu.taiwanDivineCha.model.Product;
import com.chrishsu.taiwanDivineCha.model.ProductVariant;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Objects;

@Component
public class ProductMapper {

    /** 前台：只含上架的規格，沒有後台欄位。 */
    public ProductDto toPublicDto(Product product) {
        return toDto(product, false);
    }

    /** 後台：包含下架的規格、低庫存門檻與樂觀鎖版本。 */
    public ProductDto toAdminDto(Product product) {
        return toDto(product, true);
    }

    private ProductDto toDto(Product product, boolean admin) {
        ProductDto dto = new ProductDto();
        dto.setId(product.getId());
        dto.setName(product.getName());
        dto.setCategory(product.getCategory());
        dto.setImageUrl(product.getImageUrl());
        dto.setDetailImages(product.getDetailImages() != null ? product.getDetailImages() : List.of());
        dto.setDescription(product.getDescription());
        dto.setFeatures(product.getFeatures() != null ? product.getFeatures() : List.of());
        dto.setOrigin(product.getOrigin());
        dto.setActive(Boolean.TRUE.equals(product.getActive()));
        dto.setLastModifiedDate(product.getLastModifiedDate());

        List<ProductVariant> listed = product.getVariants().stream()
                .filter(v -> Boolean.TRUE.equals(v.getActive()))
                .toList();
        dto.setMinPrice(listed.stream().map(ProductVariant::getPrice).min(Integer::compare).orElse(null));
        dto.setTotalStock(listed.stream().mapToInt(ProductVariant::getStock).sum());
        dto.setVariants((admin ? product.getVariants() : listed).stream()
                .map(v -> admin ? toAdminVariantDto(v, false) : toPublicVariantDto(v))
                .toList());
        return dto;
    }

    public ProductVariantDto toPublicVariantDto(ProductVariant variant) {
        ProductVariantDto dto = new ProductVariantDto();
        dto.setId(variant.getId());
        dto.setSku(variant.getSku());
        dto.setType(variant.getType());
        dto.setLabel(variant.getLabel());
        dto.setNetWeightGrams(variant.getNetWeightGrams());
        dto.setPrice(variant.getPrice());
        dto.setStock(variant.getStock());
        dto.setActive(Boolean.TRUE.equals(variant.getActive()));
        dto.setSortOrder(variant.getSortOrder());
        return dto;
    }

    /** @param withProduct 是否附上所屬商品的 id 與名稱 (低庫存清單用) */
    public ProductVariantDto toAdminVariantDto(ProductVariant variant, boolean withProduct) {
        ProductVariantDto dto = toPublicVariantDto(variant);
        dto.setLowStockThreshold(variant.getLowStockThreshold());
        dto.setLowStock(variant.isLowStock());
        dto.setVersion(variant.getVersion());
        if (withProduct) {
            dto.setProductId(variant.getProduct().getId());
            dto.setProductName(variant.getProduct().getName());
        }
        return dto;
    }

    /**
     * 把後台表單內容套用到商品 (新增與修改共用)。不處理 id、active、variants：
     * id 不可修改、active 由呼叫端決定、規格另有 API。字串去除前後空白，空白項目略過。
     */
    public void applyRequest(AdminProductRequest request, Product product) {
        product.setName(request.getName().trim());
        product.setCategory(request.getCategory());
        product.setImageUrl(request.getImageUrl().trim());
        product.setDetailImages(cleanList(request.getDetailImages()));
        product.setDescription(request.getDescription().trim());
        product.setFeatures(cleanList(request.getFeatures()));
        product.setOrigin(trimToNull(request.getOrigin()));
    }

    /**
     * 把規格表單套用到規格 (新增與修改共用)。不處理 sku、stock、active、version：
     * sku 不可修改、stock 只能用增減量調整、active 與 version 由呼叫端處理。
     */
    public void applyVariantRequest(AdminVariantRequest request, ProductVariant variant) {
        variant.setType(request.getType());
        variant.setLabel(request.getLabel().trim());
        variant.setNetWeightGrams(request.getNetWeightGrams());
        variant.setPrice(request.getPrice());
        if (request.getLowStockThreshold() != null) {
            variant.setLowStockThreshold(request.getLowStockThreshold());
        }
        if (request.getSortOrder() != null) {
            variant.setSortOrder(request.getSortOrder());
        }
    }

    private static List<String> cleanList(List<String> values) {
        if (values == null) {
            return List.of();
        }
        return values.stream()
                .filter(Objects::nonNull)
                .map(String::trim)
                .filter(value -> !value.isEmpty())
                .toList();
    }

    private static String trimToNull(String value) {
        if (value == null) {
            return null;
        }
        String trimmed = value.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }
}
