package com.chrishsu.taiwanDivineCha.controller;

import com.chrishsu.taiwanDivineCha.constant.Role;
import com.chrishsu.taiwanDivineCha.repository.CartRepository;
import com.chrishsu.taiwanDivineCha.repository.OrderRepository;
import com.chrishsu.taiwanDivineCha.repository.ProductRepository;
import com.chrishsu.taiwanDivineCha.repository.UserRepository;
import com.chrishsu.taiwanDivineCha.security.JwtUtil;
import com.chrishsu.taiwanDivineCha.support.OrderFixtures;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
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
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * /api/admin/products：只有 ADMIN 能用；新增時驗證欄位與代碼重複；修改不會動到代碼與庫存；
 * 庫存只能以增減量調整且不可小於 0；下架後前台、購物車、結帳都擋下。
 */
@SpringBootTest
@AutoConfigureMockMvc
class AdminProductControllerTest {

    private static final String EXISTING = "test-admin-product";
    private static final String CREATED = "new-tea_01";

    private static final String NEW_PRODUCT = """
            {"id":"new-tea_01","name":"  新品高山茶 ","category":"CHIN_TEA","imageUrl":"assets/products/new.jpg",
             "description":"高山清香","price":1600,"stock":20,"weight":"150g",
             "features":["高山"," ","清香  "],"detailImages":[],"origin":"台灣阿里山"}
            """;

    @Autowired private MockMvc mockMvc;
    @Autowired private UserRepository userRepository;
    @Autowired private CartRepository cartRepository;
    @Autowired private OrderRepository orderRepository;
    @Autowired private ProductRepository productRepository;
    @Autowired private PasswordEncoder passwordEncoder;
    @Autowired private JwtUtil jwtUtil;

    private OrderFixtures fixtures;
    private String adminToken;
    private String buyerToken;

    @BeforeEach
    void setUp() {
        fixtures = new OrderFixtures(mockMvc, userRepository, cartRepository, orderRepository, productRepository,
                passwordEncoder, jwtUtil);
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

    private ResultActions addToCart(String productId, int quantity) throws Exception {
        return mockMvc.perform(authed(post("/api/cart/items"), buyerToken)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"productId\":\"" + productId + "\",\"quantity\":" + quantity + ",\"weight\":600}"));
    }

    @Test
    void requiresAdminRole() throws Exception {
        mockMvc.perform(get("/api/admin/products")).andExpect(status().isUnauthorized());
        mockMvc.perform(authed(get("/api/admin/products"), buyerToken)).andExpect(status().isForbidden());
        mockMvc.perform(authed(post("/api/admin/products"), buyerToken)
                        .contentType(MediaType.APPLICATION_JSON).content(NEW_PRODUCT))
                .andExpect(status().isForbidden());
        assertThat(productRepository.existsById(CREATED)).isFalse();
    }

    @Test
    void createValidatesTrimsAndRejectsDuplicateId() throws Exception {
        admin(post("/api/admin/products"), NEW_PRODUCT)
                .andExpect(status().isCreated())
                .andExpect(header().string("Location", "/api/admin/products/" + CREATED))
                .andExpect(jsonPath("$.name").value("新品高山茶"))
                .andExpect(jsonPath("$.features", contains("高山", "清香"))) // 去除空白與空項目
                .andExpect(jsonPath("$.stock").value(20))
                .andExpect(jsonPath("$.active").value(true));

        // 前台立即看得到
        mockMvc.perform(get("/api/products/" + CREATED)).andExpect(status().isOk());

        admin(post("/api/admin/products"), NEW_PRODUCT)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.message", containsString("已被使用")));

        admin(post("/api/admin/products"), NEW_PRODUCT.replace("new-tea_01", "中文代碼"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors.id", containsString("商品代碼")));
        admin(post("/api/admin/products"), NEW_PRODUCT.replace("\"price\":1600", "\"price\":0"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("價格需大於 0。"));
        admin(post("/api/admin/products"), NEW_PRODUCT.replace("CHIN_TEA", "COFFEE"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message", containsString("資料格式不正確")));
    }

    @Test
    void updateKeepsIdAndStock() throws Exception {
        admin(put("/api/admin/products/" + EXISTING),
                NEW_PRODUCT.replace("new-tea_01", "renamed-id").replace("\"stock\":20", "\"stock\":999"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(EXISTING))
                .andExpect(jsonPath("$.name").value("新品高山茶"))
                .andExpect(jsonPath("$.category").value("CHIN_TEA"))
                .andExpect(jsonPath("$.price").value(1600))
                .andExpect(jsonPath("$.stock").value(10)); // 庫存只能用調整庫存

        assertThat(productRepository.existsById("renamed-id")).isFalse();
        admin(put("/api/admin/products/no-such-tea"), NEW_PRODUCT).andExpect(status().isNotFound());
    }

    @Test
    void stockIsAdjustedByDeltaAndNeverBelowZero() throws Exception {
        admin(post("/api/admin/products/" + EXISTING + "/stock"), "{\"delta\":15}")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.stock").value(25));
        admin(post("/api/admin/products/" + EXISTING + "/stock"), "{\"delta\":-5}")
                .andExpect(jsonPath("$.stock").value(20));
        admin(post("/api/admin/products/" + EXISTING + "/stock"), "{\"delta\":-21}")
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.message", containsString("目前 20 件")));
        admin(post("/api/admin/products/" + EXISTING + "/stock"), "{\"delta\":0}")
                .andExpect(status().isBadRequest());

        assertThat(fixtures.stockOf(EXISTING)).isEqualTo(20);
    }

    @Test
    void delistedProductIsHiddenAndBlockedInCartAndCheckout() throws Exception {
        addToCart(EXISTING, 2).andExpect(status().isCreated()); // 下架前已放進購物車

        admin(put("/api/admin/products/" + EXISTING + "/active"), "{\"active\":false}")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.active").value(false));

        mockMvc.perform(get("/api/products/" + EXISTING)).andExpect(status().isNotFound());
        addToCart(EXISTING, 1)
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
    void cartRejectsUnsupportedWeightAndExplainsStock() throws Exception {
        mockMvc.perform(authed(post("/api/cart/items"), buyerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"productId\":\"" + EXISTING + "\",\"quantity\":1,\"weight\":9999}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message", containsString("重量規格")));
        addToCart(EXISTING, 11)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.message").value("「既有烏龍」庫存不足，目前剩 10 件。"));
    }
}
