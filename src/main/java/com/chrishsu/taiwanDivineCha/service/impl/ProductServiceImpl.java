package com.chrishsu.taiwanDivineCha.service.impl;

import com.chrishsu.taiwanDivineCha.cache.CacheNames;
import com.chrishsu.taiwanDivineCha.cache.TransactionalCaches;
import com.chrishsu.taiwanDivineCha.constant.ProductCategory;
import com.chrishsu.taiwanDivineCha.dto.ProductDto;
import com.chrishsu.taiwanDivineCha.mapper.ProductMapper;
import com.chrishsu.taiwanDivineCha.repository.ProductRepository;
import com.chrishsu.taiwanDivineCha.service.ProductService;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;

/**
 * 前台商品目錄 (只有上架商品，依建立時間排序)。整份目錄快取為一筆 (CacheNames.PRODUCTS)，分類篩選與單一商品
 * 都從快取中的清單取得。命中時不開交易、不取資料庫連線 (UptimeRobot 每 5 分鐘打 /api/products 也只是讀記憶體)；
 * 未命中時才在唯讀交易中查詢。商品、規格或庫存一有寫入，交易提交後快取就會清除 (cache/ 套件)。
 */
@Service
public class ProductServiceImpl implements ProductService {

    static final String ACTIVE_CATALOG = "active";

    private final ProductRepository productRepository;
    private final ProductMapper productMapper;
    private final TransactionalCaches caches;
    private final TransactionTemplate readOnly;

    public ProductServiceImpl(ProductRepository productRepository, ProductMapper productMapper,
                              TransactionalCaches caches, PlatformTransactionManager transactionManager) {
        this.productRepository = productRepository;
        this.productMapper = productMapper;
        this.caches = caches;
        this.readOnly = new TransactionTemplate(transactionManager);
        this.readOnly.setReadOnly(true);
    }

    @Override
    public List<ProductDto> getProducts(String category) {
        List<ProductDto> catalog = activeCatalog();
        if (category == null || category.isBlank()) {
            return catalog;
        }
        ProductCategory parsed = ProductCategory.fromValue(category);
        if (parsed == null) {
            return List.of();
        }
        return catalog.stream().filter(product -> product.getCategory() == parsed).toList();
    }

    @Override
    public ProductDto getProduct(String id) {
        return activeCatalog().stream()
                .filter(product -> product.getId().equals(id))
                .findFirst()
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "找不到此商品，可能已下架。"));
    }

    /** 上架商品目錄 (不可變清單；快取中的 DTO 會被多個請求共用，不可修改)。 */
    private List<ProductDto> activeCatalog() {
        return caches.get(CacheNames.PRODUCTS, ACTIVE_CATALOG, () -> readOnly.execute(status ->
                List.copyOf(productRepository.findByActiveTrueOrderByCreatedDateAscIdAsc().stream()
                        .map(productMapper::toPublicDto)
                        .toList())));
    }
}
