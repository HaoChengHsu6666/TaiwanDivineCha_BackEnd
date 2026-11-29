package com.chrishsu.taiwanDivineCha.mapper;

import com.chrishsu.taiwanDivineCha.dto.ProductDto;
import com.chrishsu.taiwanDivineCha.dto.admin.AdminProductRequest;
import com.chrishsu.taiwanDivineCha.model.Product;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Objects;

@Component
public class ProductMapper {

    public ProductDto toDto(Product product) {
        ProductDto dto = new ProductDto();
        dto.setId(product.getId());
        dto.setName(product.getName());
        dto.setCategory(product.getCategory());
        dto.setImageUrl(product.getImageUrl());
        dto.setDetailImages(product.getDetailImages() != null ? product.getDetailImages() : List.of());
        dto.setDescription(product.getDescription());
        dto.setPrice(product.getPrice());
        dto.setStock(product.getStock());
        dto.setWeight(product.getWeight());
        dto.setFeatures(product.getFeatures() != null ? product.getFeatures() : List.of());
        dto.setOrigin(product.getOrigin());
        dto.setActive(Boolean.TRUE.equals(product.getActive()));
        dto.setLastModifiedDate(product.getLastModifiedDate());
        return dto;
    }

    /**
     * 把後台表單內容套用到商品 (新增與修改共用)。不處理 id、stock、active：
     * id 不可修改、stock 只能用增減量調整、active 由呼叫端決定。字串去除前後空白，空白項目略過。
     */
    public void applyRequest(AdminProductRequest request, Product product) {
        product.setName(request.getName().trim());
        product.setCategory(request.getCategory());
        product.setImageUrl(request.getImageUrl().trim());
        product.setDetailImages(cleanList(request.getDetailImages()));
        product.setDescription(request.getDescription().trim());
        product.setPrice(request.getPrice());
        product.setWeight(trimToNull(request.getWeight()));
        product.setFeatures(cleanList(request.getFeatures()));
        product.setOrigin(trimToNull(request.getOrigin()));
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
