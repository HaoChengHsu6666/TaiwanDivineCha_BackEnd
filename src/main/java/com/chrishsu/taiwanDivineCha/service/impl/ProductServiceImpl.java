package com.chrishsu.taiwanDivineCha.service.impl;

import com.chrishsu.taiwanDivineCha.constant.ProductCategory;
import com.chrishsu.taiwanDivineCha.dto.ProductDto;
import com.chrishsu.taiwanDivineCha.mapper.ProductMapper;
import com.chrishsu.taiwanDivineCha.model.Product;
import com.chrishsu.taiwanDivineCha.repository.ProductRepository;
import com.chrishsu.taiwanDivineCha.service.ProductService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;

@Service
@RequiredArgsConstructor
public class ProductServiceImpl implements ProductService {

    private final ProductRepository productRepository;
    private final ProductMapper productMapper;

    @Override
    @Transactional(readOnly = true)
    public List<ProductDto> getProducts(String category) {
        List<Product> products;
        if (category == null || category.isBlank()) {
            products = productRepository.findByActiveTrueOrderByCreatedDateAscIdAsc();
        } else {
            ProductCategory parsed = ProductCategory.fromValue(category);
            if (parsed == null) {
                return List.of();
            }
            products = productRepository.findByActiveTrueAndCategoryOrderByCreatedDateAscIdAsc(parsed);
        }
        return products.stream().map(productMapper::toPublicDto).toList();
    }

    @Override
    @Transactional(readOnly = true)
    public ProductDto getProduct(String id) {
        return productRepository.findByIdAndActiveTrue(id)
                .map(productMapper::toPublicDto)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "找不到此商品，可能已下架。"));
    }
}
