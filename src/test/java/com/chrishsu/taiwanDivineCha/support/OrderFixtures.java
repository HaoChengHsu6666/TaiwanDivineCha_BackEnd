package com.chrishsu.taiwanDivineCha.support;

import com.chrishsu.taiwanDivineCha.constant.ProductCategory;
import com.chrishsu.taiwanDivineCha.constant.Role;
import com.chrishsu.taiwanDivineCha.model.Product;
import com.chrishsu.taiwanDivineCha.model.User;
import com.chrishsu.taiwanDivineCha.repository.CartRepository;
import com.chrishsu.taiwanDivineCha.repository.OrderRepository;
import com.chrishsu.taiwanDivineCha.repository.ProductRepository;
import com.chrishsu.taiwanDivineCha.repository.UserRepository;
import com.chrishsu.taiwanDivineCha.security.JwtUtil;
import com.jayway.jsonpath.JsonPath;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import java.util.Collection;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * 訂單相關整合測試共用的資料建立工具 (使用者、商品、購物車、下單)。
 * 下單一律走真正的 API (加入購物車 → POST /api/orders)，與前端流程一致。
 */
public class OrderFixtures {

    public static final String HOME_DELIVERY_ORDER = """
            {"deliveryMethod":"HOME_DELIVERY","paymentMethod":"ATM_TRANSFER",
             "recipientName":"王小明","recipientEmail":"buyer@example.com","recipientPhone":"0912345678",
             "deliveryAddress":"台北市信義區市府路1號","atmAccountLast5":"12345"}
            """;

    public static final String STORE_PICKUP_ORDER = """
            {"deliveryMethod":"STORE_PICKUP","paymentMethod":"PAY_AT_PICKUP",
             "recipientName":"陳小華","recipientEmail":"buyer@example.com","recipientPhone":"0987654321",
             "pickupStoreId":"711-001","pickupStoreName":"7-ELEVEN 台北門市","pickupStoreAddress":"台北市信義區市府路1號"}
            """;

    private final MockMvc mockMvc;
    private final UserRepository userRepository;
    private final CartRepository cartRepository;
    private final OrderRepository orderRepository;
    private final ProductRepository productRepository;
    private final PasswordEncoder passwordEncoder;
    private final JwtUtil jwtUtil;

    public OrderFixtures(MockMvc mockMvc, UserRepository userRepository, CartRepository cartRepository,
                         OrderRepository orderRepository, ProductRepository productRepository,
                         PasswordEncoder passwordEncoder, JwtUtil jwtUtil) {
        this.mockMvc = mockMvc;
        this.userRepository = userRepository;
        this.cartRepository = cartRepository;
        this.orderRepository = orderRepository;
        this.productRepository = productRepository;
        this.passwordEncoder = passwordEncoder;
        this.jwtUtil = jwtUtil;
    }

    /** 外鍵順序：訂單 (異動紀錄由資料庫 ON DELETE CASCADE 一併刪除) → 購物車 → 使用者。 */
    public void cleanUp(Collection<String> productIds) {
        orderRepository.deleteAll();
        cartRepository.deleteAll();
        userRepository.deleteAll();
        productRepository.deleteAllById(productIds);
    }

    public User saveUser(String email, Role role) {
        User user = new User();
        user.setEmail(email);
        user.setName(email.substring(0, email.indexOf('@')));
        user.setPassword(passwordEncoder.encode("Passw0rd!"));
        user.setIsEmailVerified(true);
        user.setRole(role);
        return userRepository.save(user);
    }

    public String tokenFor(User user) {
        return jwtUtil.generateToken(user);
    }

    public void saveProduct(String id, String name, int price, int stock) {
        Product product = new Product();
        product.setId(id);
        product.setName(name);
        product.setCategory(ProductCategory.OOLONG_TEA);
        product.setImageUrl("/assets/" + id + ".jpg");
        product.setPrice(price);
        product.setStock(stock);
        productRepository.save(product);
    }

    public int stockOf(String productId) {
        return productRepository.findById(productId).orElseThrow().getStock();
    }

    /** 加入購物車並下單，回傳訂單編號。 */
    public String placeOrder(String token, String body, String productId, int quantity) throws Exception {
        mockMvc.perform(authed(post("/api/cart/items"), token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"productId\":\"" + productId + "\",\"quantity\":" + quantity + ",\"weight\":600}"))
                .andExpect(status().isCreated());
        String response = mockMvc.perform(authed(post("/api/orders"), token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        return JsonPath.read(response, "$.orderNumber");
    }

    public static MockHttpServletRequestBuilder authed(MockHttpServletRequestBuilder builder, String token) {
        return builder.header(HttpHeaders.AUTHORIZATION, "Bearer " + token);
    }
}
