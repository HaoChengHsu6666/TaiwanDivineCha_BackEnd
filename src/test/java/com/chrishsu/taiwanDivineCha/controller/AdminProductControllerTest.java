package com.chrishsu.taiwanDivineCha.controller;

import com.chrishsu.taiwanDivineCha.constant.InventoryReason;
import com.chrishsu.taiwanDivineCha.constant.Role;
import com.chrishsu.taiwanDivineCha.repository.CartRepository;
import com.chrishsu.taiwanDivineCha.repository.InventoryMovementRepository;
import com.chrishsu.taiwanDivineCha.repository.OrderRepository;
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
import org.springframework.data.domain.Pageable;
import org.springframework.http.MediaType;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import java.util.List;

import static com.chrishsu.taiwanDivineCha.support.OrderFixtures.HOME_DELIVERY_ORDER;
import static com.chrishsu.taiwanDivineCha.support.OrderFixtures.authed;
import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.not;
import static org.hamcrest.Matchers.hasItem;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * /api/admin/products 與 /api/admin/variants：只有 ADMIN 能用；新增商品必須帶規格，代碼與料號不可重複；
 * 修改商品不動代碼與規格；規格修改有樂觀鎖；庫存只能以增減量調整、不可小於 0 且全部記入庫存帳；
 * 低庫存清單；下架後前台、購物車、結帳都擋下。
 */
@SpringBootTest
@AutoConfigureMockMvc
class AdminProductControllerTest {

    private static final String EXISTING = "test-admin-product";
    private static final String CREATED = "new-tea_01";

    private static final String NEW_PRODUCT = """
            {"id":"new-tea_01","name":"  新品高山茶 ","category":"CHIN_TEA","imageUrl":"assets/products/new.jpg",
             "description":"高山清香","features":["高山"," ","清香  "],"detailImages":[],"origin":"台灣阿里山",
             "variants":[
               {"sku":"new-tea_01-LL150","type":"LOOSE_LEAF","label":" 150g (四兩) ","netWeightGrams":150,"price":400,"stock":0},
               {"sku":"new-tea_01-TB10","type":"TEA_BAG","label":"茶包 10 入","price":350,"stock":30,"lowStockThreshold":10},
               {"sku":"new-tea_01-GB","type":"GIFT_BOX","label":"禮盒","netWeightGrams":300,"price":2000,"stock":5,"active":false}
             ]}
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

    private OrderFixtures fixtures;
    private String adminToken;
    private String buyerToken;

    @BeforeEach
    void setUp() {
        fixtures = new OrderFixtures(mockMvc, userRepository, cartRepository, orderRepository, productRepository,
                passwordEncoder, jwtUtil, variantRepository, movementRepository);
        cleanUp();
        adminToken = fixtures.tokenFor(fixtures.saveUser("admin@example.com", Role.ADMIN));
        buyerToken = fixtures.tokenFor(fixtures.saveUser("buyer@example.com", Role.USER));
        fixtures.saveProduct(EXISTING, "既有烏龍", 1000, 10);
    }

    @AfterEach
    void cleanUp() {
        fixtures.cleanUp(List.of(EXISTING, CREATED));
    }

    private ResultActions admin(MockHttpServletRequestBuilder builder, String json) throws Exception {
        return mockMvc.perform(authed(builder, adminToken).contentType(MediaType.APPLICATION_JSON).content(json));
    }

    private ResultActions addToCart(Long variantId, int quantity) throws Exception {
        return mockMvc.perform(authed(post("/api/cart/items"), buyerToken)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"variantId\":" + variantId + ",\"quantity\":" + quantity + "}"));
    }

    private Long existingVariant() {
        return fixtures.variantIdOf(EXISTING);
    }

    private static String variantJson(String extra) {
        return "{\"type\":\"LOOSE_LEAF\",\"label\":\"600g (一斤)\",\"netWeightGrams\":600,\"price\":1200" + extra + "}";
    }

    @Test
    void requiresAdminRole() throws Exception {
        mockMvc.perform(get("/api/admin/products")).andExpect(status().isUnauthorized());
        mockMvc.perform(authed(get("/api/admin/products"), buyerToken)).andExpect(status().isForbidden());
        mockMvc.perform(authed(post("/api/admin/products"), buyerToken)
                        .contentType(MediaType.APPLICATION_JSON).content(NEW_PRODUCT))
                .andExpect(status().isForbidden());
        mockMvc.perform(authed(post("/api/admin/variants/" + existingVariant() + "/stock"), buyerToken)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"delta\":5}"))
                .andExpect(status().isForbidden());
        mockMvc.perform(get("/api/admin/variants/low-stock")).andExpect(status().isUnauthorized());
        assertThat(productRepository.existsById(CREATED)).isFalse();
        assertThat(fixtures.stockOf(EXISTING)).isEqualTo(10);
    }

    @Test
    void createWithAllVariantTypesValidatesTrimsAndRejectsDuplicates() throws Exception {
        admin(post("/api/admin/products"), NEW_PRODUCT)
                .andExpect(status().isCreated())
                .andExpect(header().string("Location", "/api/admin/products/" + CREATED))
                .andExpect(jsonPath("$.name").value("新品高山茶"))
                .andExpect(jsonPath("$.features", contains("高山", "清香"))) // 去除空白與空項目
                .andExpect(jsonPath("$.active").value(true))
                .andExpect(jsonPath("$.variants[*].type", contains("LOOSE_LEAF", "TEA_BAG", "GIFT_BOX")))
                .andExpect(jsonPath("$.variants[0].label").value("150g (四兩)"))
                .andExpect(jsonPath("$.variants[0].lowStock").value(true)) // 0 <= 預設門檻 5
                .andExpect(jsonPath("$.variants[1].netWeightGrams").doesNotExist()) // 茶包可不填淨重
                .andExpect(jsonPath("$.variants[1].version").value(0))
                .andExpect(jsonPath("$.variants[2].active").value(false))
                .andExpect(jsonPath("$.minPrice").value(350))  // 只算上架的規格
                .andExpect(jsonPath("$.totalStock").value(30));

        // 前台立即看得到，但只有上架的規格，也沒有後台欄位
        mockMvc.perform(get("/api/products/" + CREATED))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.variants", hasSize(2)))
                .andExpect(jsonPath("$.variants[0].lowStockThreshold").doesNotExist())
                .andExpect(jsonPath("$.variants[0].version").doesNotExist());

        // 期初庫存記入庫存帳
        Long teaBag = variantRepository.findByProductIdOrderBySortOrderAscIdAsc(CREATED).get(1).getId();
        assertThat(movementRepository.findByVariantIdOrderByIdDesc(teaBag, Pageable.unpaged()).getContent())
                .singleElement()
                .satisfies(m -> {
                    assertThat(m.getReason()).isEqualTo(InventoryReason.INITIAL);
                    assertThat(m.getDelta()).isEqualTo(30);
                    assertThat(m.getActorUserId()).isNotNull();
                });

        admin(post("/api/admin/products"), NEW_PRODUCT)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.message", containsString("已被使用")));
        // 料號已被其他商品使用 → 409；同一次請求內重複 → 400
        admin(post("/api/admin/products"), NEW_PRODUCT.replace("\"new-tea_01\"", "\"other-tea\""))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.message", containsString("料號「new-tea_01-LL150」已被使用")));
        admin(post("/api/admin/products"), NEW_PRODUCT.replace("new-tea_01", "other-tea")
                        .replace("other-tea-TB10", "other-tea-LL150"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message", containsString("重複")));
        assertThat(productRepository.existsById("other-tea")).isFalse();

        admin(post("/api/admin/products"), NEW_PRODUCT.replace("\"id\":\"new-tea_01\"", "\"id\":\"中文代碼\""))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors.id", containsString("商品代碼")));
        admin(post("/api/admin/products"), NEW_PRODUCT.replace("\"price\":400", "\"price\":0"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("售價需大於 0。"));
        admin(post("/api/admin/products"), NEW_PRODUCT.replace("CHIN_TEA", "COFFEE"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message", containsString("資料格式不正確")));
        admin(post("/api/admin/products"), NEW_PRODUCT.replace("TEA_BAG", "CAPSULE"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message", containsString("資料格式不正確")));
        String noVariants = NEW_PRODUCT.substring(0, NEW_PRODUCT.indexOf(",\n \"variants\"")) + "}";
        admin(post("/api/admin/products"), noVariants.replace("new-tea_01", "other-tea"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("請至少新增一個規格。"));
    }

    @Test
    void updateKeepsIdAndVariants() throws Exception {
        admin(put("/api/admin/products/" + EXISTING), NEW_PRODUCT.replace("\"id\":\"new-tea_01\"", "\"id\":\"renamed-id\""))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(EXISTING))
                .andExpect(jsonPath("$.name").value("新品高山茶"))
                .andExpect(jsonPath("$.category").value("CHIN_TEA"))
                .andExpect(jsonPath("$.variants", hasSize(1))) // 規格不隨商品修改
                .andExpect(jsonPath("$.variants[0].price").value(1000))
                .andExpect(jsonPath("$.variants[0].stock").value(10));

        assertThat(productRepository.existsById("renamed-id")).isFalse();
        admin(put("/api/admin/products/no-such-tea"), NEW_PRODUCT).andExpect(status().isNotFound());
    }

    @Test
    void variantsAreAddedAndEditedWithOptimisticLocking() throws Exception {
        String added = admin(post("/api/admin/products/" + EXISTING + "/variants"),
                        "{\"sku\":\"test-admin-product-LL150\",\"type\":\"LOOSE_LEAF\",\"label\":\"150g (四兩)\","
                                + "\"netWeightGrams\":150,\"price\":260,\"stock\":4}")
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.sortOrder").value(2)) // 接在既有規格後面
                .andExpect(jsonPath("$.lowStock").value(true))
                .andReturn().getResponse().getContentAsString();
        Integer addedId = JsonPath.read(added, "$.id");
        assertThat(movementRepository.sumDelta(addedId.longValue())).isEqualTo(4);
        admin(post("/api/admin/products/" + EXISTING + "/variants"),
                "{\"sku\":\"test-admin-product-LL150\",\"type\":\"LOOSE_LEAF\",\"label\":\"x\",\"price\":1}")
                .andExpect(status().isConflict());
        admin(post("/api/admin/products/no-such-tea/variants"),
                "{\"sku\":\"zz-1\",\"type\":\"LOOSE_LEAF\",\"label\":\"x\",\"price\":1}")
                .andExpect(status().isNotFound());

        Long id = existingVariant();
        // 兩個管理員都讀到 version 0；先送出的成功，後送出的 409，不會悄悄覆蓋
        admin(put("/api/admin/variants/" + id), variantJson(",\"version\":0,\"lowStockThreshold\":20,\"stock\":999"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.price").value(1200))
                .andExpect(jsonPath("$.stock").value(10)) // 庫存不由修改變動
                .andExpect(jsonPath("$.lowStock").value(true))
                .andExpect(jsonPath("$.version").value(1));
        admin(put("/api/admin/variants/" + id), variantJson(",\"version\":0"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.message").value("此規格已被其他人修改，請重新整理後再試。"));
        admin(put("/api/admin/variants/" + id), variantJson(""))
                .andExpect(status().isBadRequest());
        admin(put("/api/admin/variants/999999"), variantJson(",\"version\":0"))
                .andExpect(status().isNotFound());

        // 下架單一規格：前台看不到、購物車加不進去
        admin(put("/api/admin/variants/" + id + "/active"), "{\"active\":false}")
                .andExpect(status().isOk()).andExpect(jsonPath("$.active").value(false));
        mockMvc.perform(get("/api/products/" + EXISTING))
                .andExpect(jsonPath("$.variants[*].id", not(hasItem(id.intValue()))));
        addToCart(id, 1).andExpect(status().isNotFound());
    }

    @Test
    void stockIsAdjustedByDeltaNeverBelowZeroAndLedgered() throws Exception {
        Long id = existingVariant();
        admin(post("/api/admin/variants/" + id + "/stock"), "{\"delta\":15,\"note\":\" 進貨 \"}")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.stock").value(25));
        admin(post("/api/admin/variants/" + id + "/stock"), "{\"delta\":-5}")
                .andExpect(jsonPath("$.stock").value(20));
        admin(post("/api/admin/variants/" + id + "/stock"), "{\"delta\":-21}")
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.message", containsString("目前 20 件")));
        admin(post("/api/admin/variants/" + id + "/stock"), "{\"delta\":0}")
                .andExpect(status().isBadRequest());
        admin(post("/api/admin/variants/" + id + "/stock"), "{\"delta\":1,\"note\":\"" + "長".repeat(201) + "\"}")
                .andExpect(status().isBadRequest());

        assertThat(fixtures.stockOf(EXISTING)).isEqualTo(20);
        // fixtures 建立的期初庫存沒有記帳 (直接寫資料庫)，所以帳 = 兩次調整
        admin(get("/api/admin/variants/" + id + "/movements").param("size", "10"), "")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[*].delta", contains(-5, 15)))
                .andExpect(jsonPath("$.content[*].stockAfter", contains(20, 25)))
                .andExpect(jsonPath("$.content[0].reason").value("ADMIN_ADJUST"))
                .andExpect(jsonPath("$.content[0].reasonLabel").value("後台調整"))
                .andExpect(jsonPath("$.content[1].note").value("進貨"))
                .andExpect(jsonPath("$.totalElements").value(2));
    }

    @Test
    void lowStockListsOnlyListedVariantsAtOrBelowThreshold() throws Exception {
        admin(post("/api/admin/products"), NEW_PRODUCT).andExpect(status().isCreated());

        // 150g 庫存 0 (門檻 5)、茶包 30 (門檻 10) 不算、禮盒下架不算、既有烏龍 10 (門檻 5) 不算
        admin(get("/api/admin/variants/low-stock"), "")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[*].sku", contains("new-tea_01-LL150")))
                .andExpect(jsonPath("$[0].productId").value(CREATED))
                .andExpect(jsonPath("$[0].productName").value("新品高山茶"));

        admin(post("/api/admin/variants/" + existingVariant() + "/stock"), "{\"delta\":-6}");
        admin(get("/api/admin/variants/low-stock"), "")
                .andExpect(jsonPath("$[*].sku", contains("new-tea_01-LL150", EXISTING + "-LL600"))); // 庫存少的在前

        admin(put("/api/admin/products/" + CREATED + "/active"), "{\"active\":false}"); // 商品下架也不提醒
        admin(get("/api/admin/variants/low-stock"), "")
                .andExpect(jsonPath("$[*].sku", contains(EXISTING + "-LL600")));
    }

    @Test
    void delistedProductIsHiddenAndBlockedInCartAndCheckout() throws Exception {
        addToCart(existingVariant(), 2).andExpect(status().isCreated()); // 下架前已放進購物車

        admin(put("/api/admin/products/" + EXISTING + "/active"), "{\"active\":false}")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.active").value(false));

        mockMvc.perform(get("/api/products/" + EXISTING)).andExpect(status().isNotFound());
        addToCart(existingVariant(), 1)
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.message").value("找不到此商品，可能已下架。"));
        mockMvc.perform(authed(get("/api/cart"), buyerToken))
                .andExpect(jsonPath("$.cartItems[0].active").value(false));
        mockMvc.perform(authed(post("/api/orders"), buyerToken)
                        .contentType(MediaType.APPLICATION_JSON).content(HOME_DELIVERY_ORDER))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.message", containsString("已下架")));
        assertThat(fixtures.stockOf(EXISTING)).isEqualTo(10);

        // 後台仍看得到，可用篩選找出已下架商品；重新上架後恢復
        admin(get("/api/admin/products").param("active", "false"), "")
                .andExpect(jsonPath("$[*].id", contains(EXISTING)));
        admin(put("/api/admin/products/" + EXISTING + "/active"), "{\"active\":true}").andExpect(status().isOk());
        mockMvc.perform(get("/api/products/" + EXISTING)).andExpect(status().isOk());
    }

    @Test
    void searchFiltersByKeywordAndCategory() throws Exception {
        admin(post("/api/admin/products"), NEW_PRODUCT).andExpect(status().isCreated());

        admin(get("/api/admin/products").param("q", "高山"), "")
                .andExpect(jsonPath("$[*].id", contains(CREATED)));
        admin(get("/api/admin/products").param("q", "TEST-ADMIN"), "") // 不分大小寫比對代碼
                .andExpect(jsonPath("$[*].id", contains(EXISTING)));
        admin(get("/api/admin/products").param("category", "CHIN_TEA"), "")
                .andExpect(jsonPath("$[*].id", contains(CREATED)));
        admin(get("/api/admin/products").param("category", "COFFEE"), "")
                .andExpect(status().isBadRequest());
    }

    @Test
    void cartRequiresAKnownVariantAndExplainsStock() throws Exception {
        mockMvc.perform(authed(post("/api/cart/items"), buyerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"quantity\":1,\"weight\":600}")) // 舊版前端的格式
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("請選擇商品規格。"));
        addToCart(999999L, 1).andExpect(status().isNotFound());
        addToCart(existingVariant(), 11)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.message").value("「既有烏龍（600g (一斤)）」庫存不足，目前剩 10 件。"));
    }

    // ---- 茶品屬性與沖泡建議 (V5) ----

    private static final String TEA_PROFILE = """
            "teaProfile":{"roastLevel":"LIGHT","oxidationLevel":"LIGHT","caffeineLevel":"MEDIUM",
                          "flavorTags":["FLORAL","CREAMY","FLORAL"]},
            "brewGuide":{"hot":{"waterTempC":90,"teaGrams":5,"waterMl":150,"infusionSeconds":[50,30,45]},
                         "cold":{"teaGrams":12,"waterMl":1000,"steepHours":8}}""";

    @Test
    void createWithTeaProfileAndBrewGuideIsExposedOnTheStorefront() throws Exception {
        String body = NEW_PRODUCT.trim();
        body = body.substring(0, body.length() - 1) + "," + TEA_PROFILE + "}";
        admin(post("/api/admin/products"), body)
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.teaProfile.roastLevel").value("LIGHT"))
                .andExpect(jsonPath("$.teaProfile.flavorTags.length()").value(2)) // 重複的合併
                .andExpect(jsonPath("$.brewGuide.hot.infusionSeconds[2]").value(45));

        mockMvc.perform(get("/api/products/" + CREATED))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.teaProfile.oxidationLevel").value("LIGHT"))
                .andExpect(jsonPath("$.teaProfile.caffeineLevel").value("MEDIUM"))
                .andExpect(jsonPath("$.teaProfile.flavorTags[0]").value("FLORAL"))
                .andExpect(jsonPath("$.teaProfile.flavorTags[1]").value("CREAMY"))
                .andExpect(jsonPath("$.brewGuide.hot.waterTempC").value(90))
                .andExpect(jsonPath("$.brewGuide.hot.teaGrams").value(5))
                .andExpect(jsonPath("$.brewGuide.hot.waterMl").value(150))
                .andExpect(jsonPath("$.brewGuide.cold.steepHours").value(8));
        // 沒有茶品資料的商品：兩者皆為 null
        mockMvc.perform(get("/api/products/" + EXISTING))
                .andExpect(jsonPath("$.teaProfile").doesNotExist())
                .andExpect(jsonPath("$.brewGuide").doesNotExist());
    }

    @Test
    void teaProfileIsReplacedOnlyThroughItsOwnEndpoint() throws Exception {
        admin(put("/api/admin/products/" + EXISTING + "/tea-profile"), "{" + TEA_PROFILE + "}")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.teaProfile.roastLevel").value("LIGHT"))
                .andExpect(jsonPath("$.brewGuide.cold.teaGrams").value(12));

        // 商品本身的 PUT (舊版後台不會帶茶品資料) 不會清掉它
        admin(put("/api/admin/products/" + EXISTING), """
                {"name":"既有烏龍 (改名)","category":"OOLONG_TEA","imageUrl":"/x.jpg","description":"改過的描述"}""")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.name").value("既有烏龍 (改名)"))
                .andExpect(jsonPath("$.teaProfile.roastLevel").value("LIGHT"));

        // 只留熱泡、換掉風味
        admin(put("/api/admin/products/" + EXISTING + "/tea-profile"), """
                {"teaProfile":{"roastLevel":"HEAVY","oxidationLevel":"HEAVY","caffeineLevel":"MEDIUM","flavorTags":["ROASTED"]},
                 "brewGuide":{"hot":{"waterTempC":100,"teaGrams":5,"waterMl":150,"infusionSeconds":[60,45,60]}}}""")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.teaProfile.flavorTags.length()").value(1))
                .andExpect(jsonPath("$.brewGuide.hot.waterTempC").value(100))
                .andExpect(jsonPath("$.brewGuide.cold").doesNotExist());

        // 整組清除
        admin(put("/api/admin/products/" + EXISTING + "/tea-profile"), "{}")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.teaProfile").doesNotExist())
                .andExpect(jsonPath("$.brewGuide").doesNotExist());
        mockMvc.perform(get("/api/products/" + EXISTING)).andExpect(jsonPath("$.teaProfile").doesNotExist());
    }

    @Test
    void teaProfileValidationMessages() throws Exception {
        String[][] cases = {
                {"{\"teaProfile\":{\"oxidationLevel\":\"LIGHT\",\"caffeineLevel\":\"LOW\",\"flavorTags\":[\"FLORAL\"]}}", "請選擇焙火程度。"},
                {"{\"teaProfile\":{\"roastLevel\":\"NONE\",\"oxidationLevel\":\"LIGHT\",\"caffeineLevel\":\"LOW\",\"flavorTags\":[]}}", "風味標籤請選 1–5 個。"},
                {"{\"brewGuide\":{\"hot\":{\"waterTempC\":120,\"teaGrams\":5,\"waterMl\":150,\"infusionSeconds\":[50,30,45]}}}", "熱泡水溫需介於 60–100°C。"},
                {"{\"brewGuide\":{\"hot\":{\"waterTempC\":90,\"teaGrams\":5,\"waterMl\":150,\"infusionSeconds\":[50,30]}}}", "請填寫第 1–3 泡的浸泡秒數。"},
                {"{\"brewGuide\":{\"hot\":{\"waterTempC\":90,\"teaGrams\":5,\"waterMl\":150,\"infusionSeconds\":[50,1,45]}}}", "每泡浸泡時間需介於 5–600 秒。"},
                {"{\"brewGuide\":{\"cold\":{\"teaGrams\":12,\"waterMl\":1000,\"steepHours\":48}}}", "冷泡時間需介於 1–24 小時。"},
        };
        for (String[] c : cases) {
            admin(put("/api/admin/products/" + EXISTING + "/tea-profile"), c[0])
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.message").value(c[1]));
        }
        admin(put("/api/admin/products/" + EXISTING + "/tea-profile"),
                "{\"teaProfile\":{\"roastLevel\":\"BURNT\",\"oxidationLevel\":\"LIGHT\",\"caffeineLevel\":\"LOW\",\"flavorTags\":[\"FLORAL\"]}}")
                .andExpect(status().isBadRequest()); // 不認得的列舉
        admin(put("/api/admin/products/no-such-tea/tea-profile"), "{}").andExpect(status().isNotFound());
        mockMvc.perform(authed(put("/api/admin/products/" + EXISTING + "/tea-profile"), buyerToken)
                .contentType(MediaType.APPLICATION_JSON).content("{}")).andExpect(status().isForbidden());
    }
}
