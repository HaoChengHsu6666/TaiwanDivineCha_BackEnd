package com.chrishsu.taiwanDivineCha.bootstrap;

import com.chrishsu.taiwanDivineCha.dto.BrewGuideDto;
import com.chrishsu.taiwanDivineCha.dto.TeaProfileDto;
import com.chrishsu.taiwanDivineCha.mapper.ProductMapper;

import com.chrishsu.taiwanDivineCha.constant.ProductCategory;
import com.chrishsu.taiwanDivineCha.constant.VariantType;
import com.chrishsu.taiwanDivineCha.model.Product;
import com.chrishsu.taiwanDivineCha.model.ProductVariant;
import com.chrishsu.taiwanDivineCha.service.impl.InventoryService;
import com.chrishsu.taiwanDivineCha.repository.ProductRepository;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.core.annotation.Order;
import org.springframework.core.io.ClassPathResource;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.time.LocalDateTime;
import java.util.List;

/**
 * 全新資料庫的預設商品：啟動時 (Flyway 建好資料表之後) 若 products 表是空的，
 * 就寫入 {@code seed/products.json} 的 8 款預設茶品與它們的規格 (皆為上架狀態)，期初庫存記入庫存帳。
 * <p>
 * 只要已經有任何商品 (包含下架的) 就什麼都不做，所以絕不會覆蓋後台的編輯。
 * 規格與售價和 V2__product_variants.sql 對既有商品的轉換一致 (600g 原價與原庫存、300g ×0.5、150g ×0.25、庫存 0)。
 * 關閉：{@code SEED_PRODUCTS_ENABLED=false}。
 */
@Slf4j
@Component
@Order(1)
public class ProductSeeder implements ApplicationRunner {

  static final String SEED_RESOURCE = "seed/products.json";

  private final ProductRepository productRepository;
  private final ObjectMapper objectMapper;
  private final TransactionTemplate transactionTemplate;
  private final InventoryService inventoryService;
  private final boolean enabled;

  public ProductSeeder(ProductRepository productRepository,
                       ObjectMapper objectMapper,
                       TransactionTemplate transactionTemplate,
                       InventoryService inventoryService,
                       @Value("${app.seed.products.enabled:true}") boolean enabled) {
    this.productRepository = productRepository;
    this.objectMapper = objectMapper;
    this.transactionTemplate = transactionTemplate;
    this.inventoryService = inventoryService;
    this.enabled = enabled;
  }

  @Override
  public void run(ApplicationArguments args) {
    if (enabled) {
      seedIfEmpty();
    }
  }

  /**
   * 商品表為空時寫入預設商品。
   * @return 寫入的筆數 (已有商品時為 0)
   */
  public int seedIfEmpty() {
    if (productRepository.count() > 0) {
      log.debug("Products already exist; skipping product seed");
      return 0;
    }
    List<SeedProduct> seeds = loadSeeds();
    try {
      transactionTemplate.executeWithoutResult(status -> {
        List<Product> saved = productRepository.saveAllAndFlush(seeds.stream().map(SeedProduct::toEntity).toList());
        saved.forEach(product -> product.getVariants().forEach(variant -> inventoryService.recordInitial(variant, null)));
      });
    } catch (DataIntegrityViolationException e) {
      // 多個執行個體同時啟動時，另一個已經先寫入了
      log.warn("Product seed skipped: products were inserted concurrently");
      return 0;
    }
    log.info("Seeded {} default products into an empty catalog", seeds.size());
    return seeds.size();
  }

  List<SeedProduct> loadSeeds() {
    try (InputStream in = new ClassPathResource(SEED_RESOURCE).getInputStream()) {
      return objectMapper.readValue(in, new TypeReference<List<SeedProduct>>() { });
    } catch (IOException e) {
      throw new UncheckedIOException("Cannot read " + SEED_RESOURCE, e);
    }
  }

  record SeedProduct(String id, String name, ProductCategory category, String imageUrl,
                     List<String> detailImages, String description, List<String> features, String origin,
                     LocalDateTime createdDate, List<SeedVariant> variants,
                     TeaProfileDto teaProfile, BrewGuideDto brewGuide) {

    Product toEntity() {
      Product product = new Product();
      product.setId(id);
      product.setName(name);
      product.setCategory(category);
      product.setImageUrl(imageUrl);
      product.setDetailImages(detailImages == null ? List.of() : detailImages);
      product.setDescription(description);
      product.setFeatures(features == null ? List.of() : features);
      product.setOrigin(origin);
      product.setActive(true);
      ProductMapper.applyTeaProfile(teaProfile, brewGuide, product); // 與 V5__tea_profiles.sql 的資料一致
      // 固定的建立時間 (依序遞增)，讓前台維持原本的排列順序
      product.setCreatedDate(createdDate);
      int order = 1;
      for (SeedVariant seed : variants) {
        product.addVariant(seed.toEntity(order++));
      }
      return product;
    }
  }

  record SeedVariant(String sku, VariantType type, String label, Integer netWeightGrams, Integer price, Integer stock) {

    ProductVariant toEntity(int sortOrder) {
      ProductVariant variant = new ProductVariant();
      variant.setSku(sku);
      variant.setType(type);
      variant.setLabel(label);
      variant.setNetWeightGrams(netWeightGrams);
      variant.setPrice(price);
      variant.setStock(stock == null ? 0 : stock);
      variant.setActive(true);
      variant.setSortOrder(sortOrder);
      return variant;
    }
  }
}
