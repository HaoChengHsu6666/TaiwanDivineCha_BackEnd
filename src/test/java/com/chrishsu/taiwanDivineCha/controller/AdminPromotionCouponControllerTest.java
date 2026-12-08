package com.chrishsu.taiwanDivineCha.controller;

import com.chrishsu.taiwanDivineCha.constant.Role;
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
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import java.nio.charset.StandardCharsets;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.List;

import static com.chrishsu.taiwanDivineCha.support.OrderFixtures.authed;
import static org.hamcrest.Matchers.contains;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * /api/admin/promotions 與 /api/admin/coupons：只有 ADMIN；驗證規則；清單排序與狀態；修改清掉不相關的欄位；
 * 促銷的新增 / 修改 / 停用立刻反映在前台計價 (促銷快取在交易提交後清除)；優惠碼代碼正規化、重複 409、
 * 不可改代碼、修改不重設已使用次數、停用後無法使用。
 */
@SpringBootTest
@AutoConfigureMockMvc
class AdminPromotionCouponControllerTest {

    private static final String TEA = "test-admin-promo-tea"; // 散茶 400 元
    private static final DateTimeFormatter ISO = DateTimeFormatter.ISO_LOCAL_DATE_TIME;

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
    @Autowired private JdbcTemplate jdbc;

    private OrderFixtures fixtures;
    private String adminToken;
    private String userToken;

    @BeforeEach
    void setUp() {
        fixtures = new OrderFixtures(mockMvc, userRepository, cartRepository, orderRepository, productRepository,
                passwordEncoder, jwtUtil, variantRepository, movementRepository);
        cleanUp();
        fixtures.saveProduct(TEA, "促銷測試茶", 400, 50);
        adminToken = fixtures.tokenFor(fixtures.saveUser("admin@example.com", Role.ADMIN));
        userToken = fixtures.tokenFor(fixtures.saveUser("member@example.com", Role.USER));
    }

    @AfterEach
    void cleanUp() {
        fixtures.cleanUp(List.of(TEA));
        promotionRepository.deleteAll();
        couponRepository.deleteAll();
    }

    private ResultActions admin(MockHttpServletRequestBuilder builder, String json) throws Exception {
        return mockMvc.perform(authed(builder, adminToken).contentType(MediaType.APPLICATION_JSON).content(json));
    }

    private ResultActions admin(MockHttpServletRequestBuilder builder) throws Exception {
        return mockMvc.perform(authed(builder, adminToken));
    }

    private Long idOf(ResultActions result) throws Exception {
        String body = result.andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);
        return ((Number) JsonPath.read(body, "$.id")).longValue();
    }

    /** 散茶任選 N 件折 X 元。 */
    private static String bundle(String name, int minQuantity, int discount, int priority, String extra) {
        return "{\"name\":\"" + name + "\",\"description\":\"任選 " + minQuantity + " 件\",\"ruleType\":\"MIN_QUANTITY\","
                + "\"variantType\":\"LOOSE_LEAF\",\"minQuantity\":" + minQuantity + ",\"minAmount\":999,"
                + "\"discountType\":\"FIXED_AMOUNT\",\"discountValue\":" + discount + ",\"maxDiscountAmount\":50,"
                + "\"priority\":" + priority + extra + "}";
    }

    private ResultActions preview(int quantity, String couponCode) throws Exception {
        String coupon = couponCode == null ? "" : ",\"couponCode\":\"" + couponCode + "\"";
        return mockMvc.perform(post("/api/cart/preview").contentType(MediaType.APPLICATION_JSON)
                .content("{\"items\":[{\"variantId\":" + fixtures.variantIdOf(TEA) + ",\"quantity\":" + quantity + "}]"
                        + coupon + "}"));
    }

    private static String time(LocalDateTime t) {
        return "\"" + t.withNano(0).format(ISO) + "\"";
    }

    // ---- 權限 ----

    @Test
    void onlyAdminsCanManagePromotionsAndCoupons() throws Exception {
        for (String path : List.of("/api/admin/promotions", "/api/admin/coupons")) {
            mockMvc.perform(get(path)).andExpect(status().isUnauthorized());
            mockMvc.perform(authed(get(path), userToken)).andExpect(status().isForbidden());
            mockMvc.perform(authed(post(path), userToken).contentType(MediaType.APPLICATION_JSON).content("{}"))
                    .andExpect(status().isForbidden());
        }
        mockMvc.perform(authed(patch("/api/admin/promotions/1/active"), userToken)
                .contentType(MediaType.APPLICATION_JSON).content("{\"active\":false}")).andExpect(status().isForbidden());
    }

    // ---- 自動促銷 ----

    @Test
    void promotionsAreCreatedListedAndNormalized() throws Exception {
        ResultActions created = admin(post("/api/admin/promotions"), bundle("  三件組 ", 3, 200, 10, ""))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.name").value("三件組"))
                .andExpect(jsonPath("$.minQuantity").value(3))
                .andExpect(jsonPath("$.minAmount").doesNotExist())        // 件數條件：金額門檻清空
                .andExpect(jsonPath("$.maxDiscountAmount").doesNotExist()) // 固定金額：上限不適用
                .andExpect(jsonPath("$.active").value(true))
                .andExpect(jsonPath("$.status").value("RUNNING"));
        Long id = idOf(created);
        created.andExpect(header().string("Location", "/api/admin/promotions/" + id));

        admin(post("/api/admin/promotions"), bundle("未開始", 5, 300, 10,
                ",\"startAt\":" + time(LocalDateTime.now().plusDays(3)))).andExpect(jsonPath("$.status").value("SCHEDULED"));
        admin(post("/api/admin/promotions"), bundle("已結束", 5, 300, 20,
                ",\"endAt\":" + time(LocalDateTime.now().minusDays(1)))).andExpect(jsonPath("$.status").value("EXPIRED"));
        admin(post("/api/admin/promotions"), bundle("停用中", 5, 300, 0, ",\"active\":false"))
                .andExpect(jsonPath("$.status").value("INACTIVE"));

        // 優先序高的在前，同優先序新的在前
        admin(get("/api/admin/promotions")).andExpect(status().isOk())
                .andExpect(jsonPath("$[*].name", contains("已結束", "未開始", "三件組", "停用中")));

        // 改成金額條件 + 百分比：件數門檻清空、保留上限
        admin(put("/api/admin/promotions/" + id), """
                {"name":"滿千九折","ruleType":"MIN_AMOUNT","minQuantity":3,"minAmount":1000,
                 "discountType":"PERCENTAGE","discountValue":10,"maxDiscountAmount":150,"priority":10}""")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.minQuantity").doesNotExist())
                .andExpect(jsonPath("$.minAmount").value(1000))
                .andExpect(jsonPath("$.maxDiscountAmount").value(150))
                .andExpect(jsonPath("$.description").doesNotExist())
                .andExpect(jsonPath("$.active").value(true)); // 省略 active：維持原狀
        admin(get("/api/admin/promotions/" + id)).andExpect(jsonPath("$.name").value("滿千九折"));
        admin(get("/api/admin/promotions/999999")).andExpect(status().isNotFound());
    }

    @Test
    void promotionValidationMessages() throws Exception {
        String[][] cases = {
                {"{\"ruleType\":\"MIN_QUANTITY\",\"minQuantity\":3,\"discountType\":\"FIXED_AMOUNT\",\"discountValue\":100}", "請填寫促銷名稱。"},
                {"{\"name\":\"x\",\"ruleType\":\"MIN_QUANTITY\",\"discountType\":\"FIXED_AMOUNT\",\"discountValue\":100}", "件數門檻需至少 1 件。"},
                {"{\"name\":\"x\",\"ruleType\":\"MIN_QUANTITY\",\"minQuantity\":0,\"discountType\":\"FIXED_AMOUNT\",\"discountValue\":100}", "件數門檻需至少 1 件。"},
                {"{\"name\":\"x\",\"ruleType\":\"MIN_AMOUNT\",\"discountType\":\"FIXED_AMOUNT\",\"discountValue\":100}", "金額門檻需至少 NT$1。"},
                {"{\"name\":\"x\",\"ruleType\":\"MIN_AMOUNT\",\"minAmount\":0,\"discountType\":\"FIXED_AMOUNT\",\"discountValue\":100}", "金額門檻需至少 NT$1。"},
                {"{\"name\":\"x\",\"ruleType\":\"MIN_AMOUNT\",\"minAmount\":500,\"discountType\":\"PERCENTAGE\",\"discountValue\":101}", "百分比折扣需介於 1–100。"},
                {"{\"name\":\"x\",\"ruleType\":\"MIN_AMOUNT\",\"minAmount\":500,\"discountType\":\"PERCENTAGE\",\"discountValue\":0}", "折扣數值需大於 0。"},
                {"{\"name\":\"x\",\"ruleType\":\"MIN_AMOUNT\",\"minAmount\":500,\"discountType\":\"FIXED_AMOUNT\",\"discountValue\":100,"
                        + "\"startAt\":\"2026-12-10T10:00:00\",\"endAt\":\"2026-12-10T10:00:00\"}", "結束時間需晚於開始時間。"},
                {"{\"name\":\"x\",\"minAmount\":500,\"discountType\":\"FIXED_AMOUNT\",\"discountValue\":100}", "請選擇促銷條件。"},
        };
        for (String[] c : cases) {
            admin(post("/api/admin/promotions"), c[0]).andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.message").value(c[1]));
        }
        admin(post("/api/admin/promotions"), "{\"name\":\"x\",\"ruleType\":\"SOMETHING\"}").andExpect(status().isBadRequest());
        admin(put("/api/admin/promotions/999999"), bundle("x", 3, 100, 0, "")).andExpect(status().isNotFound());
    }

    /** 後台的新增 / 修改 / 停用：前台計價 (促銷快取) 下一次就看到，不必等快取過期。 */
    @Test
    void promotionChangesReachTheStorefrontPricingImmediately() throws Exception {
        preview(3, null).andExpect(jsonPath("$.promotionDiscount").value(0)); // 快取：沒有促銷

        Long id = idOf(admin(post("/api/admin/promotions"), bundle("三件組", 3, 200, 10, "")).andExpect(status().isCreated()));
        preview(3, null).andExpect(jsonPath("$.promotion.name").value("三件組"))
                .andExpect(jsonPath("$.promotionDiscount").value(200));

        admin(put("/api/admin/promotions/" + id), bundle("三件組", 3, 250, 10, "")).andExpect(status().isOk());
        preview(3, null).andExpect(jsonPath("$.promotionDiscount").value(250));

        admin(patch("/api/admin/promotions/" + id + "/active"), "{\"active\":false}")
                .andExpect(status().isOk()).andExpect(jsonPath("$.status").value("INACTIVE"));
        preview(3, null).andExpect(jsonPath("$.promotion").doesNotExist());

        admin(patch("/api/admin/promotions/" + id + "/active"), "{\"active\":true}").andExpect(status().isOk());
        preview(3, null).andExpect(jsonPath("$.promotionDiscount").value(250));
        admin(patch("/api/admin/promotions/" + id + "/active"), "{}").andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("請指定啟用或停用。"));
    }

    // ---- 優惠碼 ----

    @Test
    void couponsAreNormalizedUniqueAndKeepTheirUsage() throws Exception {
        Long id = idOf(admin(post("/api/admin/coupons"), """
                {"code":" tea200 ","description":"滿 NT$1,000 折 NT$200","discountType":"FIXED_AMOUNT","discountValue":200,
                 "maxDiscountAmount":99,"minOrderAmount":1000,"usageLimit":5}""")
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.code").value("TEA200"))
                .andExpect(jsonPath("$.maxDiscountAmount").doesNotExist())
                .andExpect(jsonPath("$.usedCount").value(0))
                .andExpect(jsonPath("$.remainingUses").value(5))
                .andExpect(jsonPath("$.status").value("RUNNING")));

        // 重複 (不分大小寫) → 409
        admin(post("/api/admin/coupons"), "{\"code\":\"Tea200\",\"discountType\":\"FIXED_AMOUNT\",\"discountValue\":50}")
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.message").value("優惠碼「TEA200」已存在，請換一個。"));

        // 已使用 3 次 (直接改資料庫模擬)，修改不會重設次數
        jdbc.update("update coupons set used_count = 3 where id = ?", id);
        String update = """
                {"code":"TEA200","description":"改過的說明","discountType":"PERCENTAGE","discountValue":20,
                 "maxDiscountAmount":300,"minOrderAmount":0,"usageLimit":%d,"active":true}""";
        admin(put("/api/admin/coupons/" + id), update.formatted(10))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.usedCount").value(3))
                .andExpect(jsonPath("$.remainingUses").value(7))
                .andExpect(jsonPath("$.discountType").value("PERCENTAGE"))
                .andExpect(jsonPath("$.maxDiscountAmount").value(300));
        admin(put("/api/admin/coupons/" + id), update.formatted(2))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("使用次數上限 (2) 不可小於已使用次數 (3)。"));
        admin(put("/api/admin/coupons/" + id), update.formatted(3))
                .andExpect(status().isOk()).andExpect(jsonPath("$.status").value("EXHAUSTED"));
        admin(put("/api/admin/coupons/" + id), update.formatted(10).replace("\"TEA200\"", "\"NEWCODE\""))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("優惠碼建立後不可修改 (取消訂單時以代碼歸還使用次數)；請停用後另建新的優惠碼。"));
        admin(get("/api/admin/coupons/" + id)).andExpect(jsonPath("$.usedCount").value(3))
                .andExpect(jsonPath("$.usageLimit").value(3));
        admin(get("/api/admin/coupons")).andExpect(jsonPath("$[0].code").value("TEA200"));
        admin(get("/api/admin/coupons/999999")).andExpect(status().isNotFound());
    }

    @Test
    void couponValidationMessages() throws Exception {
        String[][] cases = {
                {"{\"discountType\":\"FIXED_AMOUNT\",\"discountValue\":100}", "請填寫優惠碼。"},
                {"{\"code\":\"a!\",\"discountType\":\"FIXED_AMOUNT\",\"discountValue\":100}", "優惠碼需為 3–32 個英文字母、數字、- 或 _。"},
                {"{\"code\":\"OK1\",\"discountType\":\"PERCENTAGE\",\"discountValue\":150}", "百分比折扣需介於 1–100。"},
                {"{\"code\":\"OK1\",\"discountValue\":100}", "請選擇折扣方式。"},
                {"{\"code\":\"OK1\",\"discountType\":\"FIXED_AMOUNT\",\"discountValue\":100,\"usageLimit\":0}", "使用次數上限需至少 1 次。"},
                {"{\"code\":\"OK1\",\"discountType\":\"FIXED_AMOUNT\",\"discountValue\":100,\"minOrderAmount\":-1}", "最低消費需為 0 以上。"},
                {"{\"code\":\"OK1\",\"discountType\":\"FIXED_AMOUNT\",\"discountValue\":100,"
                        + "\"startAt\":\"2026-12-10T10:00:00\",\"endAt\":\"2026-12-01T10:00:00\"}", "結束時間需晚於開始時間。"},
        };
        for (String[] c : cases) {
            admin(post("/api/admin/coupons"), c[0]).andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.message").value(c[1]));
        }
    }

    /** 停用 / 啟用與期間：前台套用優惠碼時立即生效 (優惠碼不快取)。 */
    @Test
    void couponToggleAndPeriodApplyAtCheckoutPricing() throws Exception {
        Long id = idOf(admin(post("/api/admin/coupons"),
                "{\"code\":\"SAVE50\",\"discountType\":\"FIXED_AMOUNT\",\"discountValue\":50}").andExpect(status().isCreated()));
        preview(1, "save50").andExpect(jsonPath("$.couponDiscount").value(50));

        admin(patch("/api/admin/coupons/" + id + "/active"), "{\"active\":false}")
                .andExpect(status().isOk()).andExpect(jsonPath("$.status").value("INACTIVE"));
        preview(1, "SAVE50").andExpect(jsonPath("$.couponError").value("此優惠碼目前無法使用。"));

        admin(patch("/api/admin/coupons/" + id + "/active"), "{\"active\":true}").andExpect(status().isOk());
        admin(put("/api/admin/coupons/" + id), "{\"discountType\":\"FIXED_AMOUNT\",\"discountValue\":50,\"startAt\":"
                + time(LocalDateTime.now().plusDays(1)) + "}")
                .andExpect(jsonPath("$.status").value("SCHEDULED"));
        preview(1, "SAVE50").andExpect(jsonPath("$.couponError").value("此優惠碼尚未開始使用。"));
    }
}
