package com.chrishsu.taiwanDivineCha.cache;

import com.chrishsu.taiwanDivineCha.constant.DiscountType;
import com.chrishsu.taiwanDivineCha.constant.PromotionRuleType;
import com.chrishsu.taiwanDivineCha.constant.Role;
import com.chrishsu.taiwanDivineCha.constant.VariantType;
import com.chrishsu.taiwanDivineCha.model.Product;
import com.chrishsu.taiwanDivineCha.model.Promotion;
import com.chrishsu.taiwanDivineCha.repository.CartRepository;
import com.chrishsu.taiwanDivineCha.repository.InventoryMovementRepository;
import com.chrishsu.taiwanDivineCha.repository.OrderRepository;
import com.chrishsu.taiwanDivineCha.repository.ProductRepository;
import com.chrishsu.taiwanDivineCha.repository.ProductVariantRepository;
import com.chrishsu.taiwanDivineCha.repository.PromotionRepository;
import com.chrishsu.taiwanDivineCha.repository.UserRepository;
import com.chrishsu.taiwanDivineCha.security.JwtUtil;
import com.chrishsu.taiwanDivineCha.service.ProductService;
import com.chrishsu.taiwanDivineCha.support.OrderFixtures;
import com.github.benmanes.caffeine.cache.stats.CacheStats;
import com.jayway.jsonpath.JsonPath;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.cache.CacheManager;
import org.springframework.cache.caffeine.CaffeineCache;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.transaction.support.TransactionTemplate;

import java.nio.charset.StandardCharsets;
import java.time.LocalDateTime;
import java.util.List;
import java.util.concurrent.CompletableFuture;

import static com.chrishsu.taiwanDivineCha.support.OrderFixtures.authed;
import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.not;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * 前台商品目錄與自動促銷的 Caffeine 快取：重複讀取由記憶體提供；後台的每種修改、下單與取消、促銷異動
 * 都在交易提交後讓下一次讀取看到新資料；未提交 (之後回滾) 的修改不會進入快取。
 */
@SpringBootTest
@AutoConfigureMockMvc
class ProductCatalogCacheTest {

    private static final String P = "test-cache-tea";
    private static final String ORDER = """
            {"deliveryMethod":"HOME_DELIVERY","paymentMethod":"ATM_TRANSFER",
             "recipientName":"王小明","recipientEmail":"buyer@example.com","recipientPhone":"0912345678",
             "deliveryAddress":"台北市信義區市府路1號","atmAccountLast5":"12345"}""";

    @Autowired private MockMvc mockMvc;
    @Autowired private UserRepository userRepository;
    @Autowired private CartRepository cartRepository;
    @Autowired private OrderRepository orderRepository;
    @Autowired private ProductRepository productRepository;
    @Autowired private ProductVariantRepository variantRepository;
    @Autowired private InventoryMovementRepository movementRepository;
    @Autowired private PromotionRepository promotionRepository;
    @Autowired private PasswordEncoder passwordEncoder;
    @Autowired private JwtUtil jwtUtil;
    @Autowired private JdbcTemplate jdbc;
    @Autowired private CacheManager cacheManager;
    @Autowired private TransactionalCaches caches;
    @Autowired private TransactionTemplate transactionTemplate;
    @Autowired private ProductService productService;

    private OrderFixtures fixtures;
    private String adminToken;
    private String buyerToken;

    @BeforeEach
    void setUp() {
        fixtures = new OrderFixtures(mockMvc, userRepository, cartRepository, orderRepository, productRepository,
                passwordEncoder, jwtUtil, variantRepository, movementRepository);
        cleanUp();
        fixtures.saveProduct(P, "快取測試茶", 1000, 10);
        adminToken = fixtures.tokenFor(fixtures.saveUser("admin@example.com", Role.ADMIN));
        buyerToken = fixtures.tokenFor(fixtures.saveUser("buyer@example.com", Role.USER));
    }

    @AfterEach
    void cleanUp() {
        fixtures.cleanUp(List.of(P));
        promotionRepository.deleteAll();
    }

    private CacheStats stats() {
        return ((CaffeineCache) cacheManager.getCache(CacheNames.PRODUCTS)).getNativeCache().stats();
    }

    private ResultActions detail() throws Exception {
        return mockMvc.perform(get("/api/products/" + P));
    }

    private ResultActions admin(org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder builder,
                                String json) throws Exception {
        return mockMvc.perform(authed(builder, adminToken).contentType(MediaType.APPLICATION_JSON).content(json))
                .andExpect(status().is2xxSuccessful());
    }

    private Long variantId() {
        return fixtures.variantIdOf(P);
    }

    @Test
    void repeatedReadsAreServedFromMemory() throws Exception {
        caches.invalidate(CacheNames.PRODUCTS);
        CacheStats before = stats();

        mockMvc.perform(get("/api/products")).andExpect(status().isOk()).andExpect(jsonPath("$[*].id", hasItem(P)));
        mockMvc.perform(get("/api/products")).andExpect(status().isOk());
        detail().andExpect(status().isOk()).andExpect(jsonPath("$.minPrice").value(1000));
        mockMvc.perform(get("/api/products").param("category", "烏龍茶")).andExpect(jsonPath("$[*].id", hasItem(P)));
        mockMvc.perform(get("/api/products").param("category", "GREEN_TEA")).andExpect(jsonPath("$[*].id", not(hasItem(P))));

        CacheStats after = stats();
        assertThat(after.missCount() - before.missCount()).as("one load for list, detail and categories").isEqualTo(1);
        assertThat(after.hitCount() - before.hitCount()).isEqualTo(4);

        // 繞過程式直接改資料庫：快取仍回傳原值 (證明讀的是記憶體)；這種修改要等存活時間或手動清除
        jdbc.update("update product_variants set price = 1234 where id = ?", variantId());
        detail().andExpect(jsonPath("$.minPrice").value(1000));
        caches.invalidate(CacheNames.PRODUCTS);
        detail().andExpect(jsonPath("$.minPrice").value(1234));
        mockMvc.perform(get("/api/products/no-such-tea")).andExpect(status().isNotFound());
    }

    @Test
    void everyAdminChangeIsVisibleOnTheNextRead() throws Exception {
        detail().andExpect(jsonPath("$.name").value("快取測試茶")); // 快取已載入

        admin(put("/api/admin/products/" + P), """
                {"name":"改名後的茶","category":"OOLONG_TEA","imageUrl":"/x.jpg","description":"新描述"}""");
        detail().andExpect(jsonPath("$.name").value("改名後的茶")).andExpect(jsonPath("$.description").value("新描述"));

        admin(put("/api/admin/variants/" + variantId()), """
                {"type":"LOOSE_LEAF","label":"600g (一斤)","netWeightGrams":600,"price":1200,"version":0}""");
        detail().andExpect(jsonPath("$.minPrice").value(1200)).andExpect(jsonPath("$.variants[0].price").value(1200));

        admin(post("/api/admin/variants/" + variantId() + "/stock"), "{\"delta\":5,\"note\":\"進貨\"}");
        detail().andExpect(jsonPath("$.totalStock").value(15));

        admin(put("/api/admin/products/" + P + "/tea-profile"), """
                {"teaProfile":{"roastLevel":"HEAVY","oxidationLevel":"HEAVY","caffeineLevel":"MEDIUM","flavorTags":["ROASTED"]}}""");
        detail().andExpect(jsonPath("$.teaProfile.roastLevel").value("HEAVY"));

        admin(post("/api/admin/products/" + P + "/variants"), """
                {"sku":"test-cache-tea-TB","type":"TEA_BAG","label":"茶包 10 入","price":300,"stock":4}""");
        detail().andExpect(jsonPath("$.variants.length()").value(2)).andExpect(jsonPath("$.totalStock").value(19))
                .andExpect(jsonPath("$.minPrice").value(300));

        admin(put("/api/admin/variants/" + variantId() + "/active"), "{\"active\":false}");
        detail().andExpect(jsonPath("$.variants.length()").value(1)).andExpect(jsonPath("$.totalStock").value(4));

        admin(put("/api/admin/products/" + P + "/active"), "{\"active\":false}");
        detail().andExpect(status().isNotFound());
        mockMvc.perform(get("/api/products")).andExpect(jsonPath("$[*].id", not(hasItem(P))));

        admin(put("/api/admin/products/" + P + "/active"), "{\"active\":true}");
        detail().andExpect(status().isOk());
    }

    @Test
    void ordersAndCancellationsRefreshTheCachedStock() throws Exception {
        detail().andExpect(jsonPath("$.totalStock").value(10));
        mockMvc.perform(authed(post("/api/cart/items"), buyerToken).contentType(MediaType.APPLICATION_JSON)
                .content("{\"variantId\":" + variantId() + ",\"quantity\":3}")).andExpect(status().isCreated());
        String response = mockMvc.perform(authed(post("/api/orders"), buyerToken)
                        .contentType(MediaType.APPLICATION_JSON).content(ORDER))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);
        detail().andExpect(jsonPath("$.totalStock").value(7));

        String orderNumber = JsonPath.read(response, "$.orderNumber");
        mockMvc.perform(authed(post("/api/orders/" + orderNumber + "/cancel"), buyerToken)).andExpect(status().isOk());
        detail().andExpect(jsonPath("$.totalStock").value(10));

        // 下單失敗 (庫存不足、整筆回滾)：庫存沒變，快取也照常
        mockMvc.perform(authed(post("/api/cart/items"), buyerToken).contentType(MediaType.APPLICATION_JSON)
                .content("{\"variantId\":" + variantId() + ",\"quantity\":10}")).andExpect(status().isCreated());
        jdbc.update("update product_variants set stock = 9 where id = ?", variantId()); // 加入購物車後被買走一件
        mockMvc.perform(authed(post("/api/orders"), buyerToken).contentType(MediaType.APPLICATION_JSON).content(ORDER))
                .andExpect(status().isConflict());
        detail().andExpect(jsonPath("$.totalStock").value(10)); // 回滾不清除：仍是快取中的值
    }

    @Test
    void promotionChangesReachPricingWithoutFreezingTime() throws Exception {
        String preview = "{\"items\":[{\"variantId\":" + variantId() + ",\"quantity\":3}]}";
        mockMvc.perform(post("/api/cart/preview").contentType(MediaType.APPLICATION_JSON).content(preview))
                .andExpect(jsonPath("$.promotionDiscount").value(0)); // 快取：沒有促銷

        Promotion promotion = new Promotion();
        promotion.setName("快取測試促銷");
        promotion.setRuleType(PromotionRuleType.MIN_QUANTITY);
        promotion.setVariantType(VariantType.LOOSE_LEAF);
        promotion.setMinQuantity(3);
        promotion.setDiscountType(DiscountType.FIXED_AMOUNT);
        promotion.setDiscountValue(200);
        promotion.setEndAt(LocalDateTime.now().plusSeconds(2));
        promotion = promotionRepository.save(promotion);
        mockMvc.perform(post("/api/cart/preview").contentType(MediaType.APPLICATION_JSON).content(preview))
                .andExpect(jsonPath("$.promotion.name").value("快取測試促銷"))
                .andExpect(jsonPath("$.promotionDiscount").value(200));

        // 直接改資料庫：仍是快取中的 200
        jdbc.update("update promotions set discount_value = 300 where id = ?", promotion.getId());
        mockMvc.perform(post("/api/cart/preview").contentType(MediaType.APPLICATION_JSON).content(preview))
                .andExpect(jsonPath("$.promotionDiscount").value(200));

        // 期間每次依現在時間判斷：快取中的促銷到期就不再套用
        Thread.sleep(2100);
        mockMvc.perform(post("/api/cart/preview").contentType(MediaType.APPLICATION_JSON).content(preview))
                .andExpect(jsonPath("$.promotion").doesNotExist())
                .andExpect(jsonPath("$.promotionDiscount").value(0));
    }

    /** 寫入中的交易讀到自己未提交的修改，但這份資料不能進入快取：回滾後其他人仍看到原本的值。 */
    @Test
    void uncommittedChangesNeverReachTheCache() throws Exception {
        detail().andExpect(jsonPath("$.name").value("快取測試茶"));

        transactionTemplate.executeWithoutResult(status -> {
            Product product = productRepository.findById(P).orElseThrow();
            product.setName("未提交的名稱");
            productRepository.saveAndFlush(product);
            assertThat(productService.getProduct(P).getName()).isEqualTo("未提交的名稱"); // 自己看得到
            String seenByOthers = CompletableFuture.supplyAsync(() -> productService.getProduct(P).getName()).join();
            assertThat(seenByOthers).isEqualTo("快取測試茶");
            status.setRollbackOnly();
        });
        detail().andExpect(jsonPath("$.name").value("快取測試茶"));

        transactionTemplate.executeWithoutResult(status -> {
            Product product = productRepository.findById(P).orElseThrow();
            product.setName("已提交的名稱");
            productRepository.saveAndFlush(product);
            productService.getProduct(P);
        });
        detail().andExpect(jsonPath("$.name").value("已提交的名稱"));
    }
}
