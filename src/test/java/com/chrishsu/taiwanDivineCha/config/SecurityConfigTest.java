package com.chrishsu.taiwanDivineCha.config;

import com.chrishsu.taiwanDivineCha.service.AdminOrderService;
import com.chrishsu.taiwanDivineCha.service.AdminProductService;
import com.chrishsu.taiwanDivineCha.service.AdminUserService;
import com.chrishsu.taiwanDivineCha.service.AuthService;
import com.chrishsu.taiwanDivineCha.service.CartService;
import com.chrishsu.taiwanDivineCha.service.ContactUsService;
import com.chrishsu.taiwanDivineCha.service.OrderService;
import com.chrishsu.taiwanDivineCha.service.ProductService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultMatcher;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * 驗證 SecurityConfig 的路由權限與 CORS 設定。
 * Service 層全部 mock，因此只測「是否通過 Spring Security」，不測業務邏輯。
 * 未登入 → 401 (HttpStatusEntryPoint)；已登入但權限不足 → 403。
 */
@SpringBootTest
@AutoConfigureMockMvc
class SecurityConfigTest {

    private static final String PRODUCT_JSON = """
            {"id":"test-tea","name":"測試茶","price":1000,"category":"OOLONG"}
            """;

    @Autowired
    private MockMvc mockMvc;

    @MockBean
    private AuthService authService;
    @MockBean
    private ProductService productService;
    @MockBean
    private ContactUsService contactUsService;
    @MockBean
    private CartService cartService;
    @MockBean
    private OrderService orderService;
    @MockBean
    private AdminOrderService adminOrderService;
    @MockBean
    private AdminProductService adminProductService;
    @MockBean
    private AdminUserService adminUserService;

    /** 通過 Security：狀態碼不是 401/403 (可能是 200/201/400/404，取決於業務邏輯)。 */
    private static ResultMatcher passesSecurity() {
        return result -> assertThat(result.getResponse().getStatus())
                .as("request should not be blocked by Spring Security")
                .isNotIn(401, 403);
    }

    private static MockHttpServletRequestBuilder json(MockHttpServletRequestBuilder builder, String body) {
        return builder.contentType(MediaType.APPLICATION_JSON).content(body);
    }

    // --- Products: GET public ---

    @Test
    void productReadsArePublic() throws Exception {
        mockMvc.perform(get("/api/products")).andExpect(passesSecurity());
        mockMvc.perform(get("/api/products/test-tea")).andExpect(passesSecurity());
        mockMvc.perform(get("/api/stores")).andExpect(passesSecurity());
        mockMvc.perform(get("/api/stores/cities")).andExpect(passesSecurity());
        mockMvc.perform(get("/uploads/products/x.png")).andExpect(passesSecurity());
        mockMvc.perform(get("/api/health"))
                .andExpect(status().isOk())
                .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath("$.status").value("UP"));
    }

    // --- Products: mutations need ADMIN ---

    @Test
    void productMutationsRejectAnonymous() throws Exception {
        mockMvc.perform(json(post("/api/products"), PRODUCT_JSON)).andExpect(status().isUnauthorized());
        mockMvc.perform(json(put("/api/products/test-tea"), PRODUCT_JSON)).andExpect(status().isUnauthorized());
        mockMvc.perform(delete("/api/products/test-tea")).andExpect(status().isUnauthorized());
    }

    @Test
    @WithMockUser(roles = "USER")
    void productMutationsRejectRegularUser() throws Exception {
        mockMvc.perform(json(post("/api/products"), PRODUCT_JSON)).andExpect(status().isForbidden());
        mockMvc.perform(json(put("/api/products/test-tea"), PRODUCT_JSON)).andExpect(status().isForbidden());
        mockMvc.perform(delete("/api/products/test-tea")).andExpect(status().isForbidden());
    }

    @Test
    @WithMockUser(roles = "ADMIN")
    void productMutationsAllowAdmin() throws Exception {
        mockMvc.perform(json(post("/api/products"), PRODUCT_JSON)).andExpect(passesSecurity());
        mockMvc.perform(json(put("/api/products/test-tea"), PRODUCT_JSON)).andExpect(passesSecurity());
        mockMvc.perform(delete("/api/products/test-tea")).andExpect(passesSecurity());
    }

    // --- Public auth / contact endpoints ---

    @Test
    void passwordRecoveryAndContactEndpointsArePublic() throws Exception {
        mockMvc.perform(json(post("/api/auth/forgot-password"), "{\"email\":\"a@example.com\"}"))
                .andExpect(passesSecurity());
        mockMvc.perform(json(post("/api/auth/reset-password"), "{\"token\":\"t\",\"newPassword\":\"Passw0rd!\"}"))
                .andExpect(passesSecurity());
        mockMvc.perform(get("/api/auth/check-email").param("email", "a@example.com"))
                .andExpect(passesSecurity());
        mockMvc.perform(get("/api/auth/validate-reset-token").param("token", "t"))
                .andExpect(passesSecurity());
        mockMvc.perform(json(post("/api/contactUs"), "{\"email\":\"a@example.com\"}"))
                .andExpect(passesSecurity());
    }

    // --- Everything else still needs a JWT ---

    @Test
    void protectedEndpointsRejectAnonymous() throws Exception {
        mockMvc.perform(get("/api/auth/profile")).andExpect(status().isUnauthorized());
        mockMvc.perform(json(post("/api/cart/items"), "{}")).andExpect(status().isUnauthorized());
        mockMvc.perform(json(post("/api/orders"), "{}")).andExpect(status().isUnauthorized());
        mockMvc.perform(get("/api/orders/20261126000001")).andExpect(status().isUnauthorized());
        mockMvc.perform(post("/api/orders/20261126000001/cancel")).andExpect(status().isUnauthorized());
    }

    // --- Admin back office: ADMIN only ---

    @Test
    void adminEndpointsRejectAnonymous() throws Exception {
        mockMvc.perform(get("/api/admin/orders")).andExpect(status().isUnauthorized());
        mockMvc.perform(json(post("/api/admin/orders/20261126000001/actions"), "{\"action\":\"MARK_PAID\"}"))
                .andExpect(status().isUnauthorized());
        mockMvc.perform(get("/api/admin/products")).andExpect(status().isUnauthorized());
        mockMvc.perform(get("/api/admin/users")).andExpect(status().isUnauthorized());
        mockMvc.perform(multipart("/api/admin/products/images")).andExpect(status().isUnauthorized());
        mockMvc.perform(json(put("/api/admin/users/1/role"), "{\"role\":\"ADMIN\"}")).andExpect(status().isUnauthorized());
        mockMvc.perform(json(post("/api/admin/products"), PRODUCT_JSON)).andExpect(status().isUnauthorized());
    }

    @Test
    @WithMockUser(roles = "USER")
    void adminEndpointsRejectRegularUser() throws Exception {
        mockMvc.perform(get("/api/admin/orders")).andExpect(status().isForbidden());
        mockMvc.perform(get("/api/admin/orders/20261126000001")).andExpect(status().isForbidden());
        mockMvc.perform(json(post("/api/admin/orders/20261126000001/actions"), "{\"action\":\"MARK_PAID\"}"))
                .andExpect(status().isForbidden());
        mockMvc.perform(get("/api/admin/products")).andExpect(status().isForbidden());
        mockMvc.perform(get("/api/admin/users")).andExpect(status().isForbidden());
        mockMvc.perform(json(put("/api/admin/users/1/role"), "{\"role\":\"ADMIN\"}")).andExpect(status().isForbidden());
        mockMvc.perform(json(put("/api/admin/products/test-tea/active"), "{\"active\":false}"))
                .andExpect(status().isForbidden());
    }

    @Test
    @WithMockUser(roles = "ADMIN")
    void adminEndpointsAllowAdmin() throws Exception {
        mockMvc.perform(get("/api/admin/orders")).andExpect(passesSecurity());
        mockMvc.perform(get("/api/admin/orders/20261126000001")).andExpect(passesSecurity());
        mockMvc.perform(get("/api/admin/products")).andExpect(passesSecurity());
        mockMvc.perform(get("/api/admin/users")).andExpect(passesSecurity());
        mockMvc.perform(json(post("/api/admin/products/test-tea/stock"), "{\"delta\":5}")).andExpect(passesSecurity());
    }

    // --- CORS origin comes from app.frontend.url ---

    @Test
    void corsAllowsConfiguredFrontendOrigin() throws Exception {
        mockMvc.perform(options("/api/products")
                        .header(HttpHeaders.ORIGIN, "http://localhost:4200")
                        .header(HttpHeaders.ACCESS_CONTROL_REQUEST_METHOD, "GET"))
                .andExpect(status().isOk())
                .andExpect(header().string(HttpHeaders.ACCESS_CONTROL_ALLOW_ORIGIN, "http://localhost:4200"));
    }

    @Test
    void corsRejectsOtherOrigins() throws Exception {
        mockMvc.perform(options("/api/products")
                        .header(HttpHeaders.ORIGIN, "http://evil.example.com")
                        .header(HttpHeaders.ACCESS_CONTROL_REQUEST_METHOD, "GET"))
                .andExpect(status().isForbidden());
    }
}
