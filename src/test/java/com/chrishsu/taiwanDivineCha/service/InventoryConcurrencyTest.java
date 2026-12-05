package com.chrishsu.taiwanDivineCha.service;

import com.chrishsu.taiwanDivineCha.constant.Role;
import com.chrishsu.taiwanDivineCha.model.Product;
import com.chrishsu.taiwanDivineCha.model.ProductVariant;
import com.chrishsu.taiwanDivineCha.repository.CartRepository;
import com.chrishsu.taiwanDivineCha.repository.InventoryMovementRepository;
import com.chrishsu.taiwanDivineCha.repository.OrderRepository;
import com.chrishsu.taiwanDivineCha.repository.ProductRepository;
import com.chrishsu.taiwanDivineCha.repository.ProductVariantRepository;
import com.chrishsu.taiwanDivineCha.repository.UserRepository;
import com.chrishsu.taiwanDivineCha.security.JwtUtil;
import com.chrishsu.taiwanDivineCha.service.impl.InventoryService;
import com.chrishsu.taiwanDivineCha.support.OrderFixtures;
import com.jayway.jsonpath.JsonPath;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.transaction.support.TransactionTemplate;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import static com.chrishsu.taiwanDivineCha.support.OrderFixtures.HOME_DELIVERY_ORDER;
import static com.chrishsu.taiwanDivineCha.support.OrderFixtures.authed;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * 結帳扣庫存的併發安全：多人搶最後一件只有一人成功、不超賣；
 * 購物車順序相反的兩批訂單同時結帳不會死結；而且庫存永遠等於庫存帳的總和。
 */
@SpringBootTest
@AutoConfigureMockMvc
class InventoryConcurrencyTest {

    private static final String LAST_ONE = "test-race-last-one";
    private static final String TEA_A = "test-race-a";
    private static final String TEA_B = "test-race-b";
    private static final int BUYERS = 20;

    @Autowired private MockMvc mockMvc;
    @Autowired private UserRepository userRepository;
    @Autowired private CartRepository cartRepository;
    @Autowired private OrderRepository orderRepository;
    @Autowired private ProductRepository productRepository;
    @Autowired private ProductVariantRepository variantRepository;
    @Autowired private InventoryMovementRepository movementRepository;
    @Autowired private InventoryService inventoryService;
    @Autowired private TransactionTemplate transactionTemplate;
    @Autowired private PasswordEncoder passwordEncoder;
    @Autowired private JwtUtil jwtUtil;

    private OrderFixtures fixtures;

    @BeforeEach
    void setUp() {
        fixtures = new OrderFixtures(mockMvc, userRepository, cartRepository, orderRepository, productRepository,
                passwordEncoder, jwtUtil, variantRepository, movementRepository);
        cleanUp();
    }

    @AfterEach
    void cleanUp() {
        fixtures.cleanUp(List.of(LAST_ONE, TEA_A, TEA_B));
    }

    /**
     * 後台編輯規格 (分離實體 merge，與 AdminProductServiceImpl.updateVariant 相同) 或上下架 (dirty check) 時，
     * 不可把讀取當下的庫存寫回去：期間被訂單扣掉的庫存會「回來」→ 超賣、庫存帳對不上。
     * 庫存只能經由 InventoryService 的條件式 UPDATE 改變 (stock 欄位 updatable = false)。
     */
    @Test
    void adminEntityWritesNeverOverwriteStockChangedMeanwhile() {
        Long variantId = productWithStock(TEA_A, 10);
        ProductVariant formCopy = variantRepository.findById(variantId).orElseThrow(); // 後台表單讀到 stock 10

        // 這時候有人下單買走 3 件
        transactionTemplate.executeWithoutResult(status -> inventoryService.deductForOrder(
                variantRepository.findWithProductById(variantId).orElseThrow(), 3, "20261205000099", null));

        formCopy.setLabel("改名後的規格");          // 後台送出修改 (版本相同 → 不會 409)
        variantRepository.saveAndFlush(formCopy);
        assertThat(fixtures.stockOf(TEA_A)).isEqualTo(7);

        transactionTemplate.executeWithoutResult(status -> {   // 上下架 (managed entity，dirty check)
            ProductVariant managed = variantRepository.findById(variantId).orElseThrow();
            inventoryService.deductForOrder(variantRepository.findWithProductById(variantId).orElseThrow(), 2,
                    "20261205000098", null);
            managed.setActive(false);
        });
        assertThat(fixtures.stockOf(TEA_A)).isEqualTo(5);
        assertThat(fixtures.ledgerSumOf(TEA_A)).isEqualTo(5);
    }

    /** 建立商品 (一個規格) 並記期初庫存帳，之後才能檢查「庫存 = 帳」。 */
    private Long productWithStock(String id, int stock) {
        fixtures.saveProduct(id, "併發測試 " + id, 500, stock);
        Long variantId = fixtures.variantIdOf(id);
        transactionTemplate.executeWithoutResult(status ->
                inventoryService.recordInitial(variantRepository.findById(variantId).orElseThrow(), null));
        return variantId;
    }

    private String buyer(int i) {
        return fixtures.tokenFor(fixtures.saveUser("race" + i + "@example.com", Role.USER));
    }

    private void addToCart(String token, Long variantId, int quantity) throws Exception {
        mockMvc.perform(authed(post("/api/cart/items"), token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"variantId\":" + variantId + ",\"quantity\":" + quantity + "}"))
                .andExpect(status().isCreated());
    }

    /** 所有買家在同一時間按下結帳，回傳每個人的 HTTP 結果。 */
    private List<MvcResult> checkoutAtOnce(List<String> tokens) throws Exception {
        CountDownLatch start = new CountDownLatch(1);
        ExecutorService pool = Executors.newFixedThreadPool(tokens.size());
        try {
            List<Future<MvcResult>> futures = new ArrayList<>();
            for (String token : tokens) {
                Callable<MvcResult> checkout = () -> {
                    start.await();
                    return mockMvc.perform(authed(post("/api/orders"), token)
                            .contentType(MediaType.APPLICATION_JSON).content(HOME_DELIVERY_ORDER)).andReturn();
                };
                futures.add(pool.submit(checkout));
            }
            start.countDown();
            List<MvcResult> results = new ArrayList<>();
            for (Future<MvcResult> future : futures) {
                results.add(future.get(60, TimeUnit.SECONDS)); // 死結會在這裡逾時或回 500
            }
            return results;
        } finally {
            pool.shutdownNow();
        }
    }

    private void assertLedgerMatches(Long variantId) {
        int stock = variantRepository.currentStock(variantId).orElseThrow();
        assertThat(movementRepository.sumDelta(variantId)).as("stock == sum(delta)").isEqualTo(stock);
    }

    @Test
    void twentyBuyersRacingForTheLastItemCreateExactlyOneOrder() throws Exception {
        Long variantId = productWithStock(LAST_ONE, 1);
        List<String> tokens = new ArrayList<>();
        for (int i = 0; i < BUYERS; i++) {
            String token = buyer(i);
            addToCart(token, variantId, 1); // 加入購物車時庫存都還夠
            tokens.add(token);
        }

        List<MvcResult> results = checkoutAtOnce(tokens);

        List<Integer> statuses = results.stream().map(r -> r.getResponse().getStatus()).toList();
        assertThat(statuses).filteredOn(s -> s == 201).hasSize(1);
        assertThat(statuses).filteredOn(s -> s == 409).hasSize(BUYERS - 1); // 不是 500
        assertThat(orderRepository.count()).isEqualTo(1);
        assertThat(variantRepository.currentStock(variantId)).contains(0);
        assertLedgerMatches(variantId);

        // 得標者取消 → 回補 1 件，帳上多一筆 CANCEL
        MvcResult winner = results.stream().filter(r -> r.getResponse().getStatus() == 201).findFirst().orElseThrow();
        String orderNumber = JsonPath.read(winner.getResponse().getContentAsString(), "$.orderNumber");
        String winnerToken = tokens.get(results.indexOf(winner));
        mockMvc.perform(authed(post("/api/orders/" + orderNumber + "/cancel"), winnerToken))
                .andExpect(status().isOk());
        assertThat(variantRepository.currentStock(variantId)).contains(1);
        assertLedgerMatches(variantId);
        assertThat(movementRepository.findByOrderNumberOrderByIdAsc(orderNumber))
                .extracting(m -> m.getReason().name() + ":" + m.getDelta())
                .containsExactly("ORDER:-1", "CANCEL:1");
    }

    @Test
    void cartsWithOppositeItemOrderNeverDeadlock() throws Exception {
        Long a = productWithStock(TEA_A, 100);
        Long b = productWithStock(TEA_B, 100);
        List<String> tokens = new ArrayList<>();
        for (int i = 0; i < BUYERS; i++) {
            String token = buyer(i);
            // 一半的人先放 A 再放 B，另一半相反；結帳時一律依規格 id 由小到大扣庫存
            if (i % 2 == 0) {
                addToCart(token, a, 1);
                addToCart(token, b, 2);
            } else {
                addToCart(token, b, 2);
                addToCart(token, a, 1);
            }
            tokens.add(token);
        }

        List<MvcResult> results = checkoutAtOnce(tokens);

        assertThat(results).extracting(r -> r.getResponse().getStatus()).containsOnly(201);
        assertThat(orderRepository.count()).isEqualTo(BUYERS);
        assertThat(variantRepository.currentStock(a)).contains(100 - BUYERS);
        assertThat(variantRepository.currentStock(b)).contains(100 - 2 * BUYERS);
        assertLedgerMatches(a);
        assertLedgerMatches(b);
    }

    @Test
    void variantsKeepTheirOwnStock() {
        // 同商品的不同規格是不同的庫存列：扣 600g 不影響 150g
        Product product = new Product();
        product.setId(TEA_A);
        product.setName("兩規格");
        product.setCategory(com.chrishsu.taiwanDivineCha.constant.ProductCategory.GREEN_TEA);
        product.setImageUrl("/x.jpg");
        product.addVariant(OrderFixtures.variant(TEA_A + "-LL150", "150g", 150, 200, 3, 1));
        product.addVariant(OrderFixtures.variant(TEA_A + "-LL600", "600g", 600, 800, 3, 2));
        productRepository.save(product);
        List<ProductVariant> variants = variantRepository.findByProductIdOrderBySortOrderAscIdAsc(TEA_A);

        transactionTemplate.executeWithoutResult(status ->
                inventoryService.deductForOrder(variants.get(1), 3, null, null));

        assertThat(variantRepository.currentStock(variants.get(0).getId())).contains(3);
        assertThat(variantRepository.currentStock(variants.get(1).getId())).contains(0);
    }
}
