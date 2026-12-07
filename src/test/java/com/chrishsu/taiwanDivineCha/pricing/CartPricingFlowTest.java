package com.chrishsu.taiwanDivineCha.pricing;

import com.chrishsu.taiwanDivineCha.constant.DiscountType;
import com.chrishsu.taiwanDivineCha.constant.ProductCategory;
import com.chrishsu.taiwanDivineCha.constant.PromotionRuleType;
import com.chrishsu.taiwanDivineCha.constant.Role;
import com.chrishsu.taiwanDivineCha.constant.VariantType;
import com.chrishsu.taiwanDivineCha.model.Coupon;
import com.chrishsu.taiwanDivineCha.model.Product;
import com.chrishsu.taiwanDivineCha.model.ProductVariant;
import com.chrishsu.taiwanDivineCha.model.Promotion;
import com.chrishsu.taiwanDivineCha.repository.CartRepository;
import com.chrishsu.taiwanDivineCha.repository.CouponRepository;
import com.chrishsu.taiwanDivineCha.repository.InventoryMovementRepository;
import com.chrishsu.taiwanDivineCha.repository.OrderRepository;
import com.chrishsu.taiwanDivineCha.repository.ProductRepository;
import com.chrishsu.taiwanDivineCha.repository.ProductVariantRepository;
import com.chrishsu.taiwanDivineCha.repository.PromotionRepository;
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
import org.springframework.http.MediaType;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.ResultActions;

import java.nio.charset.StandardCharsets;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.function.Consumer;

import static com.chrishsu.taiwanDivineCha.support.OrderFixtures.authed;
import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.containsInAnyOrder;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * 促銷與優惠碼的端對端規則：購物車預覽 (訪客 / 會員)、下單時伺服器計價與金額快照、優惠碼使用次數
 * (條件式扣次數、取消歸還、併發上限)、信用卡付款金額，以及登入後合併訪客購物車。
 */
@SpringBootTest
@AutoConfigureMockMvc
class CartPricingFlowTest {

    private static final String A = "test-price-a";       // 散茶 400 元，庫存 20
    private static final String B = "test-price-b";       // 散茶 500 元，庫存 2
    private static final String BAG = "test-price-bag";   // 茶包 300 元 (不算散茶)
    private static final String OFF = "test-price-off";   // 已下架
    private static final String SOLD = "test-price-sold"; // 售完
    private static final List<String> PRODUCTS = List.of(A, B, BAG, OFF, SOLD);

    private static final String HOME_ATM = """
            "deliveryMethod":"HOME_DELIVERY","paymentMethod":"ATM_TRANSFER",
            "recipientName":"王小明","recipientEmail":"buyer@example.com","recipientPhone":"0912345678",
            "deliveryAddress":"台北市信義區市府路1號","atmAccountLast5":"12345\"""";

    @Autowired private MockMvc mockMvc;
    @Autowired private UserRepository userRepository;
    @Autowired private CartRepository cartRepository;
    @Autowired private OrderRepository orderRepository;
    @Autowired private ProductRepository productRepository;
    @Autowired private ProductVariantRepository variantRepository;
    @Autowired private InventoryMovementRepository movementRepository;
    @Autowired private PromotionRepository promotionRepository;
    @Autowired private CouponRepository couponRepository;
    @Autowired private PasswordEncoder passwordEncoder;
    @Autowired private JwtUtil jwtUtil;

    private OrderFixtures fixtures;
    private String token;

    @BeforeEach
    void setUp() {
        fixtures = new OrderFixtures(mockMvc, userRepository, cartRepository, orderRepository, productRepository,
                passwordEncoder, jwtUtil, variantRepository, movementRepository);
        cleanUp();
        fixtures.saveProduct(A, "測試烏龍", 400, 20);
        fixtures.saveProduct(B, "測試紅茶", 500, 2);
        fixtures.saveProduct(SOLD, "售完的茶", 300, 0);
        fixtures.saveProduct(OFF, "下架的茶", 100, 5);
        Product off = productRepository.findById(OFF).orElseThrow();
        off.setActive(false);
        productRepository.save(off);
        Product bag = new Product();
        bag.setId(BAG);
        bag.setName("測試茶包");
        bag.setCategory(ProductCategory.GREEN_TEA);
        bag.setImageUrl("/assets/bag.jpg");
        ProductVariant tb = OrderFixtures.variant(BAG + "-TB10", "茶包 10 入", null, 300, 10, 1);
        tb.setType(VariantType.TEA_BAG);
        bag.addVariant(tb);
        productRepository.save(bag);
        token = fixtures.tokenFor(fixtures.saveUser("buyer@example.com", Role.USER));
    }

    @AfterEach
    void cleanUp() {
        fixtures.cleanUp(PRODUCTS); // 先刪訂單，優惠碼沒有外鍵
        promotionRepository.deleteAll();
        couponRepository.deleteAll();
    }

    // ---- helpers ----

    private Long id(String product) {
        return fixtures.variantIdOf(product);
    }

    private static String line(Long variantId, int quantity) {
        return "{\"variantId\":" + variantId + ",\"quantity\":" + quantity + "}";
    }

    private ResultActions guestPreview(String couponCode, String... lines) throws Exception {
        String coupon = couponCode == null ? "" : ",\"couponCode\":\"" + couponCode + "\"";
        return mockMvc.perform(post("/api/cart/preview").contentType(MediaType.APPLICATION_JSON)
                .content("{\"items\":[" + String.join(",", lines) + "]" + coupon + "}"));
    }

    private void addToCart(String token, Long variantId, int quantity) throws Exception {
        mockMvc.perform(authed(post("/api/cart/items"), token).contentType(MediaType.APPLICATION_JSON)
                .content(line(variantId, quantity))).andExpect(status().isCreated());
    }

    private ResultActions order(String token, String extra) throws Exception {
        return mockMvc.perform(authed(post("/api/orders"), token).contentType(MediaType.APPLICATION_JSON)
                .content("{" + HOME_ATM + extra + "}"));
    }

    private Promotion promotion(String name, Consumer<Promotion> customize) {
        Promotion p = new Promotion();
        p.setName(name);
        p.setRuleType(PromotionRuleType.MIN_QUANTITY);
        p.setVariantType(VariantType.LOOSE_LEAF);
        p.setMinQuantity(3);
        p.setDiscountType(DiscountType.FIXED_AMOUNT);
        p.setDiscountValue(200);
        p.setPriority(10);
        customize.accept(p);
        return promotionRepository.save(p);
    }

    private Promotion bundle() {
        return promotion("品茗三件組優惠", p -> p.setDescription("散裝茶任選 3 件現折 NT$200"));
    }

    private Coupon coupon(String code, Consumer<Coupon> customize) {
        Coupon c = new Coupon();
        c.setCode(code);
        c.setDescription("滿 NT$1,000 現折 NT$100");
        c.setDiscountType(DiscountType.FIXED_AMOUNT);
        c.setDiscountValue(100);
        c.setMinOrderAmount(1000);
        customize.accept(c);
        return couponRepository.save(c);
    }

    private int usedCount(String code) {
        return couponRepository.usedCount(code).orElseThrow();
    }

    // ---- promotions ----

    @Test
    void looseLeafBundleNeedsThreeLooseLeafItems() throws Exception {
        bundle();
        guestPreview(null, line(id(A), 2))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.itemsSubtotal").value(800))
                .andExpect(jsonPath("$.promotion").doesNotExist())
                .andExpect(jsonPath("$.promotionDiscount").value(0))
                .andExpect(jsonPath("$.promotionHint").value("再買 1 件散茶即可享「品茗三件組優惠」"))
                .andExpect(jsonPath("$.finalTotal").value(800));
        // 茶包不算散茶
        guestPreview(null, line(id(A), 2), line(id(BAG), 1))
                .andExpect(jsonPath("$.itemsSubtotal").value(1100))
                .andExpect(jsonPath("$.promotionDiscount").value(0))
                .andExpect(jsonPath("$.promotionHint").value("再買 1 件散茶即可享「品茗三件組優惠」"));
        guestPreview(null, line(id(A), 2), line(id(B), 1))
                .andExpect(jsonPath("$.itemsSubtotal").value(1300))
                .andExpect(jsonPath("$.promotion.name").value("品茗三件組優惠"))
                .andExpect(jsonPath("$.promotion.description").value("散裝茶任選 3 件現折 NT$200"))
                .andExpect(jsonPath("$.promotionDiscount").value(200))
                .andExpect(jsonPath("$.promotionHint").doesNotExist())
                .andExpect(jsonPath("$.shippingFee").value(0))
                .andExpect(jsonPath("$.finalTotal").value(1100));
    }

    @Test
    void onlyOneActivePromotionAppliesByPriorityThenLargestDiscount() throws Exception {
        Promotion percent = promotion("滿千九折", p -> {
            p.setRuleType(PromotionRuleType.MIN_AMOUNT);
            p.setVariantType(null);
            p.setMinQuantity(null);
            p.setMinAmount(1000);
            p.setDiscountType(DiscountType.PERCENTAGE);
            p.setDiscountValue(10);
            p.setMaxDiscountAmount(150);
            p.setPriority(5);
        });
        promotion("三件折 200", p -> p.setPriority(5));
        // 不在期間內或停用的不算
        promotion("已結束", p -> { p.setDiscountValue(999); p.setPriority(100); p.setEndAt(LocalDateTime.now().minusMinutes(1)); });
        promotion("未開始", p -> { p.setDiscountValue(999); p.setPriority(100); p.setStartAt(LocalDateTime.now().plusDays(1)); });
        promotion("停用", p -> { p.setDiscountValue(999); p.setPriority(100); p.setActive(false); });

        // 同優先序：取折扣較大者 (200 > 1200 的 10% = 120)
        guestPreview(null, line(id(A), 3))
                .andExpect(jsonPath("$.promotion.name").value("三件折 200"))
                .andExpect(jsonPath("$.promotionDiscount").value(200));
        // 百分比折扣的上限
        guestPreview(null, line(id(A), 2), line(id(BAG), 5))
                .andExpect(jsonPath("$.itemsSubtotal").value(2300))
                .andExpect(jsonPath("$.promotion.name").value("滿千九折"))
                .andExpect(jsonPath("$.promotionDiscount").value(150));
        // 優先序較高者勝出，即使折扣較小
        percent.setPriority(9);
        promotionRepository.save(percent);
        guestPreview(null, line(id(A), 3))
                .andExpect(jsonPath("$.promotion.name").value("滿千九折"))
                .andExpect(jsonPath("$.promotionDiscount").value(120))
                .andExpect(jsonPath("$.finalTotal").value(1080));
    }

    // ---- coupons ----

    @Test
    void couponThresholdIsCheckedAfterThePromotion() throws Exception {
        bundle();
        coupon("TEA100", c -> { });
        // 1300 - 200 = 1100 ≥ 1000；輸入不分大小寫
        guestPreview(" tea100 ", line(id(A), 2), line(id(B), 1))
                .andExpect(jsonPath("$.coupon.code").value("TEA100"))
                .andExpect(jsonPath("$.coupon.description").value("滿 NT$1,000 現折 NT$100"))
                .andExpect(jsonPath("$.couponDiscount").value(100))
                .andExpect(jsonPath("$.couponError").doesNotExist())
                .andExpect(jsonPath("$.finalTotal").value(1000));
        // 剛好達門檻：1200 - 200 = 1000
        guestPreview("TEA100", line(id(A), 3)).andExpect(jsonPath("$.couponDiscount").value(100))
                .andExpect(jsonPath("$.finalTotal").value(900));
        // 未達門檻：顯示原因，不套用
        guestPreview("TEA100", line(id(A), 2))
                .andExpect(jsonPath("$.coupon").doesNotExist())
                .andExpect(jsonPath("$.couponDiscount").value(0))
                .andExpect(jsonPath("$.couponError").value("此優惠碼需訂單金額滿 NT$1,000（目前 NT$800）。"))
                .andExpect(jsonPath("$.finalTotal").value(800));
    }

    @Test
    void couponValidationMessages() throws Exception {
        coupon("OLD", c -> c.setEndAt(LocalDateTime.now().minusDays(1)));
        coupon("SOON", c -> c.setStartAt(LocalDateTime.now().plusDays(1)));
        coupon("OFF", c -> c.setActive(false));
        coupon("GONE", c -> { c.setUsageLimit(5); c.setUsedCount(5); });
        coupon("PCT15", c -> { c.setDiscountType(DiscountType.PERCENTAGE); c.setDiscountValue(15);
            c.setMaxDiscountAmount(100); c.setMinOrderAmount(0); });
        String[][] cases = {
                {"NOPE", "找不到此優惠碼，請確認後再試。"},
                {"OLD", "此優惠碼已過期。"},
                {"SOON", "此優惠碼尚未開始使用。"},
                {"OFF", "此優惠碼目前無法使用。"},
                {"GONE", "此優惠碼已被使用完畢。"},
        };
        for (String[] c : cases) {
            guestPreview(c[0], line(id(A), 5)).andExpect(jsonPath("$.couponError").value(c[1]))
                    .andExpect(jsonPath("$.finalTotal").value(2000));
        }
        // 15% 折扣上限 100：800 × 15% = 120 → 100
        guestPreview("pct15", line(id(A), 2)).andExpect(jsonPath("$.couponDiscount").value(100))
                .andExpect(jsonPath("$.finalTotal").value(700));
        guestPreview(null, line(id(A), 1)).andExpect(jsonPath("$.couponError").doesNotExist());
    }

    // ---- preview ----

    @Test
    void previewForGuestsAndMembers() throws Exception {
        // 訪客：重複的規格合併、已不存在的不列出、已下架的列出但不計價
        guestPreview(null, line(id(A), 1), line(999_999L, 3), line(id(OFF), 2), line(id(A), 2))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.lines[*].sku", contains(A + "-LL600", OFF + "-LL600")))
                .andExpect(jsonPath("$.lines[0].quantity").value(3))
                .andExpect(jsonPath("$.lines[0].productName").value("測試烏龍"))
                .andExpect(jsonPath("$.lines[0].variantLabel").value("600g (一斤)"))
                .andExpect(jsonPath("$.lines[0].price").value(400))
                .andExpect(jsonPath("$.lines[0].stock").value(20))
                .andExpect(jsonPath("$.lines[1].active").value(false))
                .andExpect(jsonPath("$.totalQuantity").value(5))
                .andExpect(jsonPath("$.itemsSubtotal").value(1200));

        // 會員省略 items：計算伺服器購物車
        addToCart(token, id(B), 2);
        mockMvc.perform(authed(post("/api/cart/preview"), token).contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.lines[0].sku").value(B + "-LL600"))
                .andExpect(jsonPath("$.itemsSubtotal").value(1000));

        // 訪客必須提供 items；資料驗證
        mockMvc.perform(post("/api/cart/preview").contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("請提供購物車內容。"));
        guestPreview(null, line(id(A), 0)).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("數量至少為 1。"));
    }

    // ---- orders ----

    @Test
    void orderIsPricedOnTheServerAndKeepsTheDiscountBreakdown() throws Exception {
        bundle();
        coupon("TEA100", c -> { });
        addToCart(token, id(A), 2);
        addToCart(token, id(B), 1);

        String response = order(token, ",\"couponCode\":\"tea100\",\"totalAmount\":1")
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.subtotalAmount").value(1300))
                .andExpect(jsonPath("$.promotionName").value("品茗三件組優惠"))
                .andExpect(jsonPath("$.promotionDiscount").value(200))
                .andExpect(jsonPath("$.couponCode").value("TEA100"))
                .andExpect(jsonPath("$.couponDiscount").value(100))
                .andExpect(jsonPath("$.shippingFee").value(0))
                .andExpect(jsonPath("$.totalAmount").value(1000))
                .andExpect(jsonPath("$.items[*].unitPrice", containsInAnyOrder(400, 500))) // 明細維持原價
                .andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);
        String orderNumber = JsonPath.read(response, "$.orderNumber");
        assertThat(usedCount("TEA100")).isEqualTo(1);

        mockMvc.perform(authed(get("/api/orders/" + orderNumber), token))
                .andExpect(jsonPath("$.totalAmount").value(1000))
                .andExpect(jsonPath("$.couponDiscount").value(100));

        // 促銷之後被停用：歷史訂單的快照不變
        promotionRepository.deleteAll();
        mockMvc.perform(authed(get("/api/orders/" + orderNumber), token))
                .andExpect(jsonPath("$.promotionName").value("品茗三件組優惠"));

        // 取消訂單 → 歸還使用次數
        mockMvc.perform(authed(post("/api/orders/" + orderNumber + "/cancel"), token)).andExpect(status().isOk());
        assertThat(usedCount("TEA100")).isZero();
    }

    @Test
    void anIneligibleCouponBlocksTheOrderWithoutSideEffects() throws Exception {
        coupon("BIG", c -> c.setMinOrderAmount(5000));
        addToCart(token, id(A), 2);

        order(token, ",\"couponCode\":\"BIG\"")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("此優惠碼需訂單金額滿 NT$5,000（目前 NT$800）。"));
        order(token, ",\"couponCode\":\"NOPE\"")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("找不到此優惠碼，請確認後再試。"));
        assertThat(orderRepository.count()).isZero();
        assertThat(fixtures.stockOf(A)).isEqualTo(20);
        assertThat(usedCount("BIG")).isZero();
        // 購物車保持原樣：不帶優惠碼就能下單
        order(token, "").andExpect(status().isCreated()).andExpect(jsonPath("$.totalAmount").value(800))
                .andExpect(jsonPath("$.subtotalAmount").value(800))
                .andExpect(jsonPath("$.couponCode").doesNotExist());
    }

    @Test
    void cardPaymentChargesTheDiscountedTotal() throws Exception {
        coupon("TEA100", c -> c.setMinOrderAmount(0));
        addToCart(token, id(A), 1);
        String response = mockMvc.perform(authed(post("/api/orders"), token).contentType(MediaType.APPLICATION_JSON)
                        .content("{" + HOME_ATM.replace("ATM_TRANSFER", "CREDIT_CARD") + ",\"couponCode\":\"TEA100\"}"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.totalAmount").value(300))
                .andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);
        String orderNumber = JsonPath.read(response, "$.orderNumber");
        mockMvc.perform(authed(post("/api/payments/ecpay/checkout/" + orderNumber), token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.params.TotalAmount").value("300"));
    }

    /** 使用上限 2 次的優惠碼，6 位買家同時結帳：恰好 2 筆成功使用，次數不超過上限。 */
    @Test
    void couponUsageLimitHoldsUnderConcurrentCheckouts() throws Exception {
        coupon("LIMIT2", c -> { c.setMinOrderAmount(0); c.setUsageLimit(2); });
        int buyers = 6;
        List<String> tokens = new ArrayList<>();
        for (int i = 0; i < buyers; i++) {
            String t = fixtures.tokenFor(fixtures.saveUser("racer" + i + "@example.com", Role.USER));
            addToCart(t, id(A), 1);
            tokens.add(t);
        }
        ExecutorService pool = Executors.newFixedThreadPool(buyers);
        CountDownLatch start = new CountDownLatch(1);
        try {
            List<Future<MvcResult>> results = new ArrayList<>();
            for (String t : tokens) {
                results.add(pool.submit(() -> {
                    start.await();
                    return order(t, ",\"couponCode\":\"LIMIT2\"").andReturn();
                }));
            }
            start.countDown();
            int created = 0;
            for (Future<MvcResult> result : results) {
                int status = result.get().getResponse().getStatus();
                assertThat(status).isIn(201, 400, 409); // 檢查時已用完 (400) 或扣次數時搶輸 (409)
                created += status == 201 ? 1 : 0;
            }
            assertThat(created).isEqualTo(2);
        } finally {
            pool.shutdownNow();
        }
        assertThat(usedCount("LIMIT2")).isEqualTo(2);
        assertThat(orderRepository.findAll()).filteredOn(o -> "LIMIT2".equals(o.getCouponCode())).hasSize(2);
        assertThat(fixtures.stockOf(A)).as("failed checkouts roll back their stock").isEqualTo(18);
    }

    // ---- merge ----

    @Test
    void guestCartMergesIntoTheMemberCartWithinStock() throws Exception {
        addToCart(token, id(A), 1);
        mockMvc.perform(authed(post("/api/cart/merge"), token).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"items\":[" + String.join(",", line(id(A), 3), line(id(B), 5), line(id(OFF), 1),
                                line(id(SOLD), 1), line(999_999L, 1), line(id(BAG), 2)) + "]}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.mergedCount").value(3))
                .andExpect(jsonPath("$.cart.cartItems.length()").value(3))
                .andExpect(jsonPath("$.notices", containsInAnyOrder(
                        "「測試紅茶（600g (一斤)）」庫存只剩 2 件，數量已調整為 2 件。",
                        "「下架的茶（600g (一斤)）」已下架，未加入購物車。",
                        "「售完的茶（600g (一斤)）」已售完，未加入購物車。",
                        "有 1 項商品已不存在，未加入購物車。")));
        mockMvc.perform(authed(get("/api/cart"), token))
                .andExpect(jsonPath("$.cartItems[?(@.sku == '" + A + "-LL600')].quantity").value(4)) // 1 + 3
                .andExpect(jsonPath("$.cartItems[?(@.sku == '" + B + "-LL600')].quantity").value(2))
                .andExpect(jsonPath("$.cartItems[?(@.sku == '" + BAG + "-TB10')].quantity").value(2));

        // 再合併一次已達庫存的商品：不重複加入，說明原因
        mockMvc.perform(authed(post("/api/cart/merge"), token).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"items\":[" + line(id(B), 1) + "]}"))
                .andExpect(jsonPath("$.mergedCount").value(0))
                .andExpect(jsonPath("$.notices[0]").value("「測試紅茶（600g (一斤)）」庫存只剩 2 件，購物車內已有 2 件。"));

        // 需要登入；items 必填
        mockMvc.perform(post("/api/cart/merge").contentType(MediaType.APPLICATION_JSON).content("{\"items\":[]}"))
                .andExpect(status().isUnauthorized());
        mockMvc.perform(authed(post("/api/cart/merge"), token).contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("請提供要合併的購物車內容。"));
    }
}
