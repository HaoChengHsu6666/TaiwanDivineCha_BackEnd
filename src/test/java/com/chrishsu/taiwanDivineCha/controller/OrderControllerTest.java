package com.chrishsu.taiwanDivineCha.controller;

import com.chrishsu.taiwanDivineCha.constant.OrderStatus;
import com.chrishsu.taiwanDivineCha.constant.ProductCategory;
import com.chrishsu.taiwanDivineCha.model.Product;
import com.chrishsu.taiwanDivineCha.model.ProductVariant;
import com.chrishsu.taiwanDivineCha.model.User;
import com.chrishsu.taiwanDivineCha.repository.CartRepository;
import com.chrishsu.taiwanDivineCha.repository.OrderRepository;
import com.chrishsu.taiwanDivineCha.repository.InventoryMovementRepository;
import com.chrishsu.taiwanDivineCha.repository.ProductRepository;
import com.chrishsu.taiwanDivineCha.repository.ProductVariantRepository;
import com.chrishsu.taiwanDivineCha.repository.UserRepository;
import com.chrishsu.taiwanDivineCha.security.JwtUtil;
import com.chrishsu.taiwanDivineCha.support.OrderFixtures;
import com.jayway.jsonpath.JsonPath;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.matchesPattern;
import static org.hamcrest.Matchers.notNullValue;
import static org.hamcrest.Matchers.nullValue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * /api/orders：訂單由伺服器端購物車建立 (金額不採信前端)、扣庫存、清空購物車；
 * 庫存不足或資料不全時整筆不成立；只能查自己的訂單。
 */
@SpringBootTest
@AutoConfigureMockMvc
class OrderControllerTest {

    private static final String OOLONG = "test-order-oolong"; // 規格售價 150g 250 / 300g 500 / 600g 1000
    private static final String GREEN = "test-order-green";   // 規格售價 150g 200 / 300g 401 / 600g 801

    private static final String HOME_DELIVERY_ORDER = """
            {"deliveryMethod":"HOME_DELIVERY","paymentMethod":"ATM_TRANSFER",
             "recipientName":"  王小明 ","recipientEmail":"buyer@example.com","recipientPhone":"0912345678",
             "deliveryAddress":"台北市信義區市府路1號","atmAccountLast5":"12345","notes":"  ",
             "pickupStoreName":"不該被存","totalAmount":1,"cardNumber":"4111111111111111"}
            """;

    private static final String STORE_PICKUP_ORDER = """
            {"deliveryMethod":"STORE_PICKUP","paymentMethod":"PAY_AT_PICKUP",
             "recipientName":"王小明","recipientEmail":"buyer@example.com","recipientPhone":"0912345678",
             "pickupStoreChain":"SEVEN_ELEVEN","pickupStoreId":"109220",
             "pickupStoreName":"假門市","pickupStoreAddress":"假地址",
             "deliveryAddress":"不該被存","atmAccountLast5":"99999"}
            """;

    @Autowired private MockMvc mockMvc;
    @Autowired private UserRepository userRepository;
    @Autowired private CartRepository cartRepository;
    @Autowired private OrderRepository orderRepository;
    @Autowired private ProductRepository productRepository;
    @Autowired private ProductVariantRepository variantRepository;
    @Autowired private InventoryMovementRepository movementRepository;
    @Autowired private PasswordEncoder passwordEncoder;
    @Autowired private JwtUtil jwtUtil;
    @Autowired private org.springframework.jdbc.core.JdbcTemplate jdbcTemplate;

    private String buyerToken;
    private String otherToken;

    @BeforeEach
    void setUp() {
        cleanUp();
        buyerToken = tokenFor("buyer@example.com");
        otherToken = tokenFor("other@example.com");
        saveProduct(OOLONG, "測試烏龍", 250, 500, 1000, 10);
        saveProduct(GREEN, "測試綠茶", 200, 401, 801, 2);
    }

    /** 訂單 → 購物車 → 使用者 (外鍵順序)；其他測試類別會 deleteAll 使用者，不能留下訂單。 */
    @AfterEach
    void cleanUp() {
        orderRepository.deleteAll();
        cartRepository.deleteAll();
        userRepository.deleteAll();
        OrderFixtures.deleteProducts(productRepository, variantRepository, movementRepository, List.of(OOLONG, GREEN));
    }

    private String tokenFor(String email) {
        User user = new User();
        user.setEmail(email);
        user.setPassword(passwordEncoder.encode("Passw0rd!"));
        user.setIsEmailVerified(true);
        return jwtUtil.generateToken(userRepository.save(user));
    }

    /** 商品與三個散茶規格 (料號 {id}-LL150/300/600)，每個規格庫存都是 stock。 */
    private void saveProduct(String id, String name, int price150, int price300, int price600, int stock) {
        Product product = new Product();
        product.setId(id);
        product.setName(name);
        product.setCategory(ProductCategory.OOLONG_TEA);
        product.setImageUrl("/assets/" + id + ".jpg");
        product.addVariant(OrderFixtures.variant(id + "-LL150", "150g (四兩)", 150, price150, stock, 1));
        product.addVariant(OrderFixtures.variant(id + "-LL300", "300g (半斤)", 300, price300, stock, 2));
        product.addVariant(OrderFixtures.variant(id + "-LL600", "600g (一斤)", 600, price600, stock, 3));
        productRepository.save(product);
    }

    private ProductVariant variant(String productId, int grams) {
        return variantRepository.findByProductIdOrderBySortOrderAscIdAsc(productId).stream()
                .filter(v -> v.getNetWeightGrams() == grams).findFirst().orElseThrow();
    }

    private void addToCart(String token, String productId, int quantity, int grams) throws Exception {
        mockMvc.perform(authed(post("/api/cart/items"), token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"variantId\":" + variant(productId, grams).getId() + ",\"quantity\":" + quantity + "}"))
                .andExpect(status().isCreated());
    }

    private static MockHttpServletRequestBuilder authed(MockHttpServletRequestBuilder builder, String token) {
        return builder.header(HttpHeaders.AUTHORIZATION, "Bearer " + token);
    }

    private MockHttpServletRequestBuilder placeOrder(String token, String body) {
        return authed(post("/api/orders"), token).contentType(MediaType.APPLICATION_JSON).content(body);
    }

    private int stockOf(String productId, int grams) {
        return variantRepository.currentStock(variant(productId, grams).getId()).orElseThrow();
    }

    /** 模擬「加入購物車後被別人買走」：直接改資料庫的庫存 (實體的 stock 欄位不可更新)。 */
    private void setStock(String productId, int grams, int stock) {
        jdbcTemplate.update("update product_variants set stock = ? where id = ?", stock, variant(productId, grams).getId());
    }

    private void assertCartHasItems(String token, int count) throws Exception {
        mockMvc.perform(authed(get("/api/cart"), token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.cartItems", hasSize(count)));
    }

    @Test
    void homeDeliveryOrderUsesServerPricesDecrementsStockAndClearsCart() throws Exception {
        addToCart(buyerToken, OOLONG, 2, 600); // 2 × 1000
        addToCart(buyerToken, GREEN, 1, 300);  // 1 × 401
        mockMvc.perform(authed(get("/api/cart"), buyerToken))
                .andExpect(jsonPath("$.totalAmount").value(2401)); // 購物車顯示的金額 = 訂單金額

        String body = mockMvc.perform(placeOrder(buyerToken, HOME_DELIVERY_ORDER))
                .andExpect(status().isCreated())
                .andExpect(header().string(HttpHeaders.LOCATION, matchesPattern("/api/orders/\\d{14}")))
                .andExpect(jsonPath("$.orderNumber", matchesPattern("\\d{14}")))
                .andExpect(jsonPath("$.status").value("PENDING_PAYMENT"))
                .andExpect(jsonPath("$.totalAmount").value(2401)) // 不採用請求中的 totalAmount
                .andExpect(jsonPath("$.recipientName").value("王小明"))
                .andExpect(jsonPath("$.deliveryAddress").value("台北市信義區市府路1號"))
                .andExpect(jsonPath("$.atmAccountLast5").value("12345"))
                .andExpect(jsonPath("$.paymentDeadline", notNullValue())) // ATM 轉帳有付款期限
                .andExpect(jsonPath("$.pickupStoreName", nullValue()))
                .andExpect(jsonPath("$.notes", nullValue()))
                .andExpect(jsonPath("$.items", hasSize(2)))
                .andExpect(jsonPath("$.items[1].productName").value("測試綠茶"))
                .andExpect(jsonPath("$.items[1].unitPrice").value(401))
                .andExpect(jsonPath("$.items[1].weight").value(300))
                .andExpect(jsonPath("$.items[1].sku").value(GREEN + "-LL300"))
                .andExpect(jsonPath("$.items[1].variantLabel").value("300g (半斤)"))
                .andReturn().getResponse().getContentAsString();
        assertThat(body).doesNotContain("4111"); // 卡號欄位不被接收也不會回傳

        assertThat(stockOf(OOLONG, 600)).isEqualTo(8);
        assertThat(stockOf(GREEN, 300)).isEqualTo(1);
        assertThat(stockOf(GREEN, 600)).isEqualTo(2); // 其他規格不受影響
        assertCartHasItems(buyerToken, 0);
        assertThat(orderRepository.findAll()).singleElement()
                .satisfies(order -> assertThat(order.getStatus()).isEqualTo(OrderStatus.PENDING_PAYMENT));

        String orderNumber = JsonPath.read(body, "$.orderNumber");
        mockMvc.perform(authed(get("/api/orders/" + orderNumber), buyerToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalAmount").value(2401))
                .andExpect(jsonPath("$.items", hasSize(2)));
    }

    @Test
    void storePickupOrderKeepsStoreAndDropsHomeDeliveryFields() throws Exception {
        addToCart(buyerToken, OOLONG, 1, 150); // 四兩規格售價 250

        mockMvc.perform(placeOrder(buyerToken, STORE_PICKUP_ORDER))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.paymentMethod").value("PAY_AT_PICKUP"))
                .andExpect(jsonPath("$.totalAmount").value(250))
                // 門市名稱與地址取自門市目錄，忽略用戶端送來的「假門市 / 假地址」
                .andExpect(jsonPath("$.pickupStoreChain").value("SEVEN_ELEVEN"))
                .andExpect(jsonPath("$.pickupStoreId").value("109220"))
                .andExpect(jsonPath("$.pickupStoreName").value("7-ELEVEN 博愛門市"))
                .andExpect(jsonPath("$.pickupStoreAddress").value("台北市中正區博愛路40號"))
                .andExpect(jsonPath("$.deliveryAddress", nullValue()))
                .andExpect(jsonPath("$.atmAccountLast5", nullValue()))
                .andExpect(jsonPath("$.paymentDeadline", nullValue())); // 取貨付款沒有轉帳期限
    }

    @Test
    void emptyCartIsRejected() throws Exception {
        mockMvc.perform(placeOrder(buyerToken, HOME_DELIVERY_ORDER))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("購物車是空的，無法建立訂單。"));
        assertThat(orderRepository.count()).isZero();
    }

    @Test
    void insufficientStockRollsBackTheWholeOrder() throws Exception {
        addToCart(buyerToken, OOLONG, 2, 600);
        addToCart(buyerToken, GREEN, 2, 600);
        setStock(GREEN, 600, 1); // 加入購物車後被別人買走

        mockMvc.perform(placeOrder(buyerToken, HOME_DELIVERY_ORDER))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.message", containsString("「測試綠茶（600g (一斤)）」庫存不足")));

        assertThat(stockOf(OOLONG, 600)).isEqualTo(10); // 已扣的品項也回滾
        assertThat(stockOf(GREEN, 600)).isEqualTo(1);
        assertCartHasItems(buyerToken, 2);
        assertThat(orderRepository.count()).isZero();
    }

    @Test
    void invalidOrDisallowedCombinationsAreRejectedWithChineseMessages() throws Exception {
        addToCart(buyerToken, OOLONG, 1, 600);

        mockMvc.perform(placeOrder(buyerToken, HOME_DELIVERY_ORDER.replace("台北市信義區市府路1號", " ")))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("請填寫宅配地址。"));
        mockMvc.perform(placeOrder(buyerToken, HOME_DELIVERY_ORDER.replace("\"atmAccountLast5\":\"12345\",", "")))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("請填寫轉出帳號後五碼。"));
        mockMvc.perform(placeOrder(buyerToken, HOME_DELIVERY_ORDER.replace("12345", "1234")))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors.atmAccountLast5").value("轉出帳號後五碼需為 5 位數字。"));
        mockMvc.perform(placeOrder(buyerToken, HOME_DELIVERY_ORDER.replace("0912345678", "0912-345-678")))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message", containsString("手機號碼格式不正確")))
                .andExpect(jsonPath("$.errors.recipientPhone", containsString("手機號碼格式不正確")));
        mockMvc.perform(placeOrder(buyerToken, STORE_PICKUP_ORDER.replace("PAY_AT_PICKUP", "ATM_TRANSFER")))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("超商取貨僅提供取貨付款。"));
        mockMvc.perform(placeOrder(buyerToken, STORE_PICKUP_ORDER.replace("\"pickupStoreId\":\"109220\",", "")))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("請選擇取貨門市。"));
        mockMvc.perform(placeOrder(buyerToken, STORE_PICKUP_ORDER.replace("\"pickupStoreChain\":\"SEVEN_ELEVEN\",", "")))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("請選擇取貨門市。"));
        mockMvc.perform(placeOrder(buyerToken, STORE_PICKUP_ORDER.replace("109220", "999999"))) // 目錄中沒有
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("找不到此取貨門市，請重新選擇門市。"));
        mockMvc.perform(placeOrder(buyerToken, STORE_PICKUP_ORDER.replace("SEVEN_ELEVEN", "FAMILY_MART"))) // 店號屬於別的連鎖
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("找不到此取貨門市，請重新選擇門市。"));
        mockMvc.perform(placeOrder(buyerToken, STORE_PICKUP_ORDER.replace("109220", "711-001"))) // 舊的示範店號格式
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors.pickupStoreId").value("取貨門市資料不正確，請重新選擇門市。"));
        mockMvc.perform(placeOrder(buyerToken, HOME_DELIVERY_ORDER.replace("HOME_DELIVERY", "delivery")))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message", containsString("資料格式不正確")));

        assertThat(stockOf(OOLONG, 600)).isEqualTo(10);
        assertCartHasItems(buyerToken, 1);
        assertThat(orderRepository.count()).isZero();
    }

    @Test
    void doubleSubmitCreatesOnlyOneOrder() throws Exception {
        addToCart(buyerToken, OOLONG, 1, 600);

        CountDownLatch start = new CountDownLatch(1);
        Callable<Integer> submit = () -> {
            start.await();
            return mockMvc.perform(placeOrder(buyerToken, HOME_DELIVERY_ORDER)).andReturn().getResponse().getStatus();
        };
        ExecutorService pool = Executors.newFixedThreadPool(2);
        try {
            List<Future<Integer>> results = new ArrayList<>(List.of(pool.submit(submit), pool.submit(submit)));
            start.countDown();
            List<Integer> statuses = new ArrayList<>();
            for (Future<Integer> result : results) {
                statuses.add(result.get());
            }
            assertThat(statuses).containsExactlyInAnyOrder(201, 400); // 第二次看到已清空的購物車
        } finally {
            pool.shutdownNow();
        }
        assertThat(orderRepository.count()).isEqualTo(1);
        assertThat(stockOf(OOLONG, 600)).isEqualTo(9);
    }

    @Test
    void myOrdersListsOnlyOwnOrdersNewestFirst() throws Exception {
        addToCart(buyerToken, OOLONG, 1, 600);
        String first = JsonPath.read(mockMvc.perform(placeOrder(buyerToken, HOME_DELIVERY_ORDER))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString(), "$.orderNumber");
        addToCart(buyerToken, GREEN, 1, 150);
        String second = JsonPath.read(mockMvc.perform(placeOrder(buyerToken, STORE_PICKUP_ORDER))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString(), "$.orderNumber");
        addToCart(otherToken, OOLONG, 1, 600);
        mockMvc.perform(placeOrder(otherToken, HOME_DELIVERY_ORDER)).andExpect(status().isCreated());

        mockMvc.perform(authed(get("/api/orders"), buyerToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(2)))
                .andExpect(jsonPath("$[0].orderNumber").value(second))
                .andExpect(jsonPath("$[0].items", hasSize(1)))
                .andExpect(jsonPath("$[0].items[0].productName").value("測試綠茶"))
                .andExpect(jsonPath("$[1].orderNumber").value(first))
                .andExpect(jsonPath("$[1].status").value("PENDING_PAYMENT"));
        mockMvc.perform(get("/api/orders")).andExpect(status().isUnauthorized());
    }

    @Test
    void ordersAreOnlyVisibleToTheirOwner() throws Exception {
        addToCart(buyerToken, OOLONG, 1, 600);
        String body = mockMvc.perform(placeOrder(buyerToken, HOME_DELIVERY_ORDER))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        String orderNumber = JsonPath.read(body, "$.orderNumber");

        mockMvc.perform(authed(get("/api/orders/" + orderNumber), otherToken))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.message").value("找不到這筆訂單。"));
        mockMvc.perform(get("/api/orders/" + orderNumber)).andExpect(status().isUnauthorized());
    }
}
