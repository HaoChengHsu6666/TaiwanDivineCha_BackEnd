package com.chrishsu.taiwanDivineCha.service.impl;

import com.chrishsu.taiwanDivineCha.constant.ProductCategory;
import com.chrishsu.taiwanDivineCha.dto.ProductDto;
import com.chrishsu.taiwanDivineCha.dto.admin.AdminProductRequest;
import com.chrishsu.taiwanDivineCha.mapper.ProductMapper;
import com.chrishsu.taiwanDivineCha.model.Product;
import com.chrishsu.taiwanDivineCha.repository.ProductRepository;
import com.chrishsu.taiwanDivineCha.service.AdminProductService;
import jakarta.persistence.EntityManager;
import jakarta.persistence.criteria.Predicate;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

@Slf4j
@Service
@RequiredArgsConstructor
public class AdminProductServiceImpl implements AdminProductService {

    private final ProductRepository productRepository;
    private final ProductMapper productMapper;
    private final EntityManager entityManager;

    @Override
    @Transactional(readOnly = true)
    public List<ProductDto> search(String keyword, ProductCategory category, Boolean active) {
        Specification<Product> spec = (root, query, cb) -> {
            List<Predicate> predicates = new ArrayList<>();
            if (category != null) {
                predicates.add(cb.equal(root.get("category"), category));
            }
            if (active != null) {
                predicates.add(cb.equal(root.get("active"), active));
            }
            if (keyword != null && !keyword.isBlank()) {
                String pattern = "%" + escapeLike(keyword.trim().toLowerCase()) + "%";
                predicates.add(cb.or(
                        cb.like(cb.lower(root.get("id")), pattern, '\\'),
                        cb.like(cb.lower(root.get("name")), pattern, '\\')));
            }
            return cb.and(predicates.toArray(new Predicate[0]));
        };
        return productRepository.findAll(spec, Sort.by(Sort.Order.asc("createdDate"), Sort.Order.asc("id"))).stream()
                .map(productMapper::toDto)
                .toList();
    }

    @Override
    @Transactional(readOnly = true)
    public ProductDto get(String id) {
        return productMapper.toDto(find(id));
    }

    @Override
    @Transactional
    public ProductDto create(AdminProductRequest request) {
        String id = request.getId() == null ? null : request.getId().trim();
        if (id == null || id.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "請填寫商品代碼。");
        }
        if (productRepository.existsById(id)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "商品代碼「" + id + "」已被使用，請換一個。");
        }
        Product product = new Product();
        product.setId(id);
        productMapper.applyRequest(request, product);
        product.setStock(request.getStock() != null ? request.getStock() : 0);
        product.setActive(request.getActive() == null || request.getActive());
        Product saved = productRepository.save(product);
        log.info("Product {} created (stock {}, active {})", saved.getId(), saved.getStock(), saved.getActive());
        return productMapper.toDto(saved);
    }

    @Override
    @Transactional
    public ProductDto update(String id, AdminProductRequest request) {
        Product product = find(id);
        productMapper.applyRequest(request, product);
        if (request.getActive() != null) {
            product.setActive(request.getActive());
        }
        log.info("Product {} updated", id);
        return productMapper.toDto(productRepository.save(product));
    }

    @Override
    @Transactional
    public ProductDto adjustStock(String id, int delta) {
        if (delta == 0) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "調整數量不可為 0。");
        }
        Product product = find(id);
        if (productRepository.adjustStock(id, delta, LocalDateTime.now()) == 0) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "庫存不足以扣除 " + Math.abs(delta) + " 件 (目前 " + product.getStock() + " 件)。");
        }
        entityManager.refresh(product); // 批次 UPDATE 不會更新已載入的實體，重新讀取最新庫存
        log.info("Product {} stock adjusted by {} -> {}", id, delta, product.getStock());
        return productMapper.toDto(product);
    }

    @Override
    @Transactional
    public ProductDto setActive(String id, boolean active) {
        Product product = find(id);
        product.setActive(active);
        log.info("Product {} {}", id, active ? "listed" : "delisted");
        return productMapper.toDto(productRepository.save(product));
    }

    private Product find(String id) {
        return productRepository.findById(id)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "找不到此商品。"));
    }

    private static String escapeLike(String value) {
        return value.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_");
    }
}
