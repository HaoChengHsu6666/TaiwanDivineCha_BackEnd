package com.chrishsu.taiwanDivineCha.bootstrap;

import com.chrishsu.taiwanDivineCha.constant.ProductCategory;
import com.chrishsu.taiwanDivineCha.model.Product;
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
 * 全新資料庫的預設商品：啟動時 (Hibernate 建好資料表之後) 若 products 表是空的，
 * 就寫入 {@code seed/products.json} 的 8 款預設茶品 (皆為上架狀態)。
 * <p>
 * 只要已經有任何商品 (包含下架的) 就什麼都不做，所以絕不會覆蓋後台的編輯。
 * 內容與 {@code sql/product.sql} 相同 (那份 SQL 使用 MySQL 專用語法，H2 測試無法執行；ProductSeederTest 會檢查兩者一致)。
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
  private final boolean enabled;

  public ProductSeeder(ProductRepository productRepository,
                       ObjectMapper objectMapper,
                       TransactionTemplate transactionTemplate,
                       @Value("${app.seed.products.enabled:true}") boolean enabled) {
    this.productRepository = productRepository;
    this.objectMapper = objectMapper;
    this.transactionTemplate = transactionTemplate;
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
      transactionTemplate.executeWithoutResult(status ->
          productRepository.saveAll(seeds.stream().map(SeedProduct::toEntity).toList()));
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
                     List<String> detailImages, String description, Integer price, Integer stock,
                     String weight, List<String> features, String origin, LocalDateTime createdDate) {

    Product toEntity() {
      Product product = new Product();
      product.setId(id);
      product.setName(name);
      product.setCategory(category);
      product.setImageUrl(imageUrl);
      product.setDetailImages(detailImages == null ? List.of() : detailImages);
      product.setDescription(description);
      product.setPrice(price);
      product.setStock(stock);
      product.setWeight(weight);
      product.setFeatures(features == null ? List.of() : features);
      product.setOrigin(origin);
      product.setActive(true);
      // 固定的建立時間 (依序遞增)，讓前台維持原本的排列順序
      product.setCreatedDate(createdDate);
      return product;
    }
  }
}
