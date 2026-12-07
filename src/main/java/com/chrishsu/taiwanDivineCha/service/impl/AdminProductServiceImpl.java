package com.chrishsu.taiwanDivineCha.service.impl;

import com.chrishsu.taiwanDivineCha.dto.admin.TeaProfileRequest;

import com.chrishsu.taiwanDivineCha.constant.ProductCategory;
import com.chrishsu.taiwanDivineCha.dto.PageResponse;
import com.chrishsu.taiwanDivineCha.dto.ProductDto;
import com.chrishsu.taiwanDivineCha.dto.ProductVariantDto;
import com.chrishsu.taiwanDivineCha.dto.admin.AdminProductRequest;
import com.chrishsu.taiwanDivineCha.dto.admin.AdminVariantRequest;
import com.chrishsu.taiwanDivineCha.dto.admin.InventoryMovementDto;
import com.chrishsu.taiwanDivineCha.mapper.ProductMapper;
import com.chrishsu.taiwanDivineCha.model.InventoryMovement;
import com.chrishsu.taiwanDivineCha.model.Product;
import com.chrishsu.taiwanDivineCha.model.ProductVariant;
import com.chrishsu.taiwanDivineCha.model.User;
import com.chrishsu.taiwanDivineCha.repository.InventoryMovementRepository;
import com.chrishsu.taiwanDivineCha.repository.ProductRepository;
import com.chrishsu.taiwanDivineCha.repository.ProductVariantRepository;
import com.chrishsu.taiwanDivineCha.service.AdminProductService;
import jakarta.persistence.EntityManager;
import jakarta.persistence.criteria.Predicate;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;

@Slf4j
@Service
@RequiredArgsConstructor
public class AdminProductServiceImpl implements AdminProductService {

    private static final int MAX_PAGE_SIZE = 100;

    private final ProductRepository productRepository;
    private final ProductVariantRepository variantRepository;
    private final InventoryMovementRepository movementRepository;
    private final InventoryService inventoryService;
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
                .map(productMapper::toAdminDto)
                .toList();
    }

    @Override
    @Transactional(readOnly = true)
    public ProductDto get(String id) {
        return productMapper.toAdminDto(find(id));
    }

    @Override
    @Transactional
    public ProductDto create(AdminProductRequest request, User actor) {
        String id = request.getId() == null ? null : request.getId().trim();
        if (id == null || id.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "請填寫商品代碼。");
        }
        if (request.getVariants() == null || request.getVariants().isEmpty()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "請至少新增一個規格。");
        }
        if (productRepository.existsById(id)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "商品代碼「" + id + "」已被使用，請換一個。");
        }
        Set<String> skus = new HashSet<>();
        for (AdminVariantRequest variantRequest : request.getVariants()) {
            String sku = requireNewSku(variantRequest);
            if (!skus.add(sku.toLowerCase())) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "料號「" + sku + "」重複，請換一個。");
            }
        }

        Product product = new Product();
        product.setId(id);
        productMapper.applyRequest(request, product);
        ProductMapper.applyTeaProfile(request.getTeaProfile(), request.getBrewGuide(), product);
        product.setActive(request.getActive() == null || request.getActive());
        int order = 1;
        for (AdminVariantRequest variantRequest : request.getVariants()) {
            ProductVariant variant = newVariant(variantRequest, order++);
            product.addVariant(variant);
        }
        Product saved = productRepository.saveAndFlush(product); // 先寫入規格 (取得 id) 再記期初庫存帳
        Integer actorId = actor == null ? null : actor.getUserId();
        saved.getVariants().forEach(variant -> inventoryService.recordInitial(variant, actorId));
        log.info("Product {} created with {} variants (active {})", saved.getId(), saved.getVariants().size(),
                saved.getActive());
        return productMapper.toAdminDto(saved);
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
        return productMapper.toAdminDto(productRepository.save(product));
    }

    @Override
    @Transactional
    public ProductDto updateTeaProfile(String id, TeaProfileRequest request) {
        Product product = find(id);
        ProductMapper.applyTeaProfile(request.getTeaProfile(), request.getBrewGuide(), product);
        log.info("Product {} tea profile {}", id,
                request.getTeaProfile() == null && request.getBrewGuide() == null ? "cleared" : "updated");
        return productMapper.toAdminDto(productRepository.save(product));
    }

    @Override
    @Transactional
    public ProductDto setActive(String id, boolean active) {
        Product product = find(id);
        product.setActive(active);
        log.info("Product {} {}", id, active ? "listed" : "delisted");
        return productMapper.toAdminDto(productRepository.save(product));
    }

    @Override
    @Transactional
    public ProductVariantDto addVariant(String productId, AdminVariantRequest request, User actor) {
        Product product = find(productId);
        String sku = requireNewSku(request);
        int nextOrder = product.getVariants().stream().mapToInt(ProductVariant::getSortOrder).max().orElse(0) + 1;
        ProductVariant variant = newVariant(request, nextOrder);
        variant.setProduct(product);
        ProductVariant saved = variantRepository.saveAndFlush(variant);
        inventoryService.recordInitial(saved, actor == null ? null : actor.getUserId());
        log.info("Variant {} ({}) added to product {}", saved.getId(), sku, productId);
        return productMapper.toAdminVariantDto(saved, false);
    }

    @Override
    @Transactional
    public ProductVariantDto updateVariant(Long variantId, AdminVariantRequest request) {
        ProductVariant variant = findVariant(variantId);
        if (request.getVersion() == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "缺少版本資訊，請重新整理後再試。");
        }
        if (!Objects.equals(request.getVersion(), variant.getVersion())) {
            throw staleVariant();
        }
        // 讓 Hibernate 以表單讀到的版本做樂觀鎖檢查：檢查之後、寫入之前若被別人改過，flush 時一樣會擋下 (→ 409)
        entityManager.detach(variant);
        variant.setVersion(request.getVersion());
        productMapper.applyVariantRequest(request, variant);
        if (request.getActive() != null) {
            variant.setActive(request.getActive());
        }
        ProductVariant saved = variantRepository.saveAndFlush(variant);
        entityManager.refresh(saved); // 表單帶來的是舊庫存 (不會寫回)；回傳目前的實際庫存
        log.info("Variant {} updated", variantId);
        return productMapper.toAdminVariantDto(saved, false);
    }

    @Override
    @Transactional
    public ProductVariantDto setVariantActive(Long variantId, boolean active) {
        ProductVariant variant = findVariant(variantId);
        variant.setActive(active);
        ProductVariant saved = variantRepository.saveAndFlush(variant);
        entityManager.refresh(saved);
        log.info("Variant {} {}", variantId, active ? "listed" : "delisted");
        return productMapper.toAdminVariantDto(saved, false);
    }

    @Override
    @Transactional
    public ProductVariantDto adjustStock(Long variantId, int delta, String note, User actor) {
        ProductVariant variant = findVariant(variantId);
        int stockAfter = inventoryService.adjust(variant, delta, actor == null ? null : actor.getUserId(),
                trimToNull(note));
        entityManager.refresh(variant); // 批次 UPDATE 不會更新已載入的實體，重新讀取最新庫存
        log.info("Variant {} stock adjusted by {} -> {}", variantId, delta, stockAfter);
        return productMapper.toAdminVariantDto(variant, false);
    }

    @Override
    @Transactional(readOnly = true)
    public PageResponse<InventoryMovementDto> movements(Long variantId, int page, int size) {
        findVariant(variantId);
        PageRequest pageRequest = PageRequest.of(Math.max(page, 0), Math.min(Math.max(size, 1), MAX_PAGE_SIZE));
        return PageResponse.of(movementRepository.findByVariantIdOrderByIdDesc(variantId, pageRequest),
                AdminProductServiceImpl::toMovementDto);
    }

    @Override
    @Transactional(readOnly = true)
    public List<ProductVariantDto> lowStock() {
        return variantRepository.findLowStock().stream()
                .map(variant -> productMapper.toAdminVariantDto(variant, true))
                .toList();
    }

    private ProductVariant newVariant(AdminVariantRequest request, int defaultSortOrder) {
        ProductVariant variant = new ProductVariant();
        variant.setSku(request.getSku().trim());
        productMapper.applyVariantRequest(request, variant);
        if (request.getSortOrder() == null) {
            variant.setSortOrder(defaultSortOrder);
        }
        variant.setStock(request.getStock() != null ? request.getStock() : 0);
        variant.setActive(request.getActive() == null || request.getActive());
        return variant;
    }

    /** 新增規格時料號必填且不可與既有規格重複 (修改時料號不會變)。 */
    private String requireNewSku(AdminVariantRequest request) {
        String sku = request.getSku() == null ? null : request.getSku().trim();
        if (sku == null || sku.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "請填寫料號。");
        }
        if (variantRepository.existsBySku(sku)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "料號「" + sku + "」已被使用，請換一個。");
        }
        return sku;
    }

    private static InventoryMovementDto toMovementDto(InventoryMovement movement) {
        return new InventoryMovementDto(movement.getId(), movement.getDelta(), movement.getStockAfter(),
                movement.getReason(), movement.getReason().getLabel(), movement.getOrderNumber(),
                movement.getActorUserId(), movement.getNote(), movement.getCreatedDate());
    }

    static ResponseStatusException staleVariant() {
        return new ResponseStatusException(HttpStatus.CONFLICT, "此規格已被其他人修改，請重新整理後再試。");
    }

    private Product find(String id) {
        return productRepository.findById(id)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "找不到此商品。"));
    }

    private ProductVariant findVariant(Long id) {
        return variantRepository.findWithProductById(id)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "找不到此規格。"));
    }

    private static String escapeLike(String value) {
        return value.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_");
    }

    private static String trimToNull(String value) {
        if (value == null) {
            return null;
        }
        String trimmed = value.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }
}
