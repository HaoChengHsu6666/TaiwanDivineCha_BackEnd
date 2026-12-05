package com.chrishsu.taiwanDivineCha.controller;

import com.chrishsu.taiwanDivineCha.constant.ProductCategory;
import com.chrishsu.taiwanDivineCha.model.Product;
import com.chrishsu.taiwanDivineCha.repository.InventoryMovementRepository;
import com.chrishsu.taiwanDivineCha.repository.ProductRepository;
import com.chrishsu.taiwanDivineCha.repository.ProductVariantRepository;
import com.chrishsu.taiwanDivineCha.support.OrderFixtures;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.web.servlet.MockMvc;

import java.util.List;

import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.empty;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** 前台 /api/products：公開、只回傳上架商品、依建立順序；分類參數接受中文或列舉名稱。 */
@SpringBootTest
@AutoConfigureMockMvc
class ProductControllerTest {

    private static final List<String> IDS = List.of("test-green-1", "test-chin-1", "test-green-hidden");

    @Autowired private MockMvc mockMvc;
    @Autowired private ProductRepository productRepository;
    @Autowired private ProductVariantRepository variantRepository;
    @Autowired private InventoryMovementRepository movementRepository;

    @BeforeEach
    void setUp() throws InterruptedException {
        cleanUp();
        save("test-green-1", "測試綠茶", ProductCategory.GREEN_TEA, true);
        Thread.sleep(5); // 建立時間不同，排序才有意義
        save("test-chin-1", "測試青茶", ProductCategory.CHIN_TEA, true);
        Thread.sleep(5);
        save("test-green-hidden", "已下架綠茶", ProductCategory.GREEN_TEA, false);
    }

    @AfterEach
    void cleanUp() {
        OrderFixtures.deleteProducts(productRepository, variantRepository, movementRepository, IDS);
    }

    private void save(String id, String name, ProductCategory category, boolean active) {
        Product product = new Product();
        product.setId(id);
        product.setName(name);
        product.setCategory(category);
        product.setImageUrl("assets/products/" + id + ".jpg");
        product.setDescription("描述");
        product.addVariant(OrderFixtures.variant(id + "-LL600", "600g (一斤)", 600, 1000, 5, 1));
        product.setFeatures(List.of("清香"));
        product.setActive(active);
        productRepository.save(product);
    }

    @Test
    void listsOnlyActiveProductsInCreationOrderWithoutLogin() throws Exception {
        mockMvc.perform(get("/api/products"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[*].id", contains("test-green-1", "test-chin-1")))
                .andExpect(jsonPath("$[0].category").value("GREEN_TEA"))
                .andExpect(jsonPath("$[0].features[0]").value("清香"))
                .andExpect(jsonPath("$[0].detailImages", empty()))
                .andExpect(jsonPath("$[0].active").value(true));
    }

    @Test
    void categoryAcceptsChineseNameOrEnumName() throws Exception {
        mockMvc.perform(get("/api/products").param("category", "綠茶"))
                .andExpect(jsonPath("$[*].id", contains("test-green-1"))); // 已下架的不會出現
        mockMvc.perform(get("/api/products").param("category", "CHIN_TEA"))
                .andExpect(jsonPath("$[*].id", contains("test-chin-1")));
        mockMvc.perform(get("/api/products").param("category", "不存在的分類"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", empty()));
    }

    @Test
    void hiddenOrUnknownProductIsNotFoundWithChineseMessage() throws Exception {
        mockMvc.perform(get("/api/products/test-green-1"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.name").value("測試綠茶"));
        mockMvc.perform(get("/api/products/test-green-hidden"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.message").value("找不到此商品，可能已下架。"));
        mockMvc.perform(get("/api/products/no-such-tea"))
                .andExpect(status().isNotFound());
    }
}
