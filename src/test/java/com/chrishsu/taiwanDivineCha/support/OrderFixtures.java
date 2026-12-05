package com.chrishsu.taiwanDivineCha.support;

import com.chrishsu.taiwanDivineCha.constant.ProductCategory;
import com.chrishsu.taiwanDivineCha.constant.Role;
import com.chrishsu.taiwanDivineCha.constant.VariantType;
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
import com.jayway.jsonpath.JsonPath;
import org.springframework.data.domain.Pageable;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import java.util.Collection;
import java.util.List;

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
             "pickupStoreChain":"SEVEN_ELEVEN","pickupStoreId":"109220"}
            """;

    private final MockMvc mockMvc;
    private final UserRepository userRepository;
    private final CartRepository cartRepository;
    private final OrderRepository orderRepository;
    private final ProductRepository productRepository;
    private final PasswordEncoder passwordEncoder;
    private final JwtUtil jwtUtil;
    private final ProductVariantRepository variantRepository;
    private final InventoryMovementRepository movementRepository;

    public OrderFixtures(MockMvc mockMvc, UserRepository userRepository, CartRepository cartRepository,
                         OrderRepository orderRepository, ProductRepository productRepository,
                         PasswordEncoder passwordEncoder, JwtUtil jwtUtil,
                         ProductVariantRepository variantRepository, InventoryMovementRepository movementRepository) {
        this.mockMvc = mockMvc;
        this.userRepository = userRepository;
        this.cartRepository = cartRepository;
        this.orderRepository = orderRepository;
        this.productRepository = productRepository;
        this.passwordEncoder = passwordEncoder;
        this.jwtUtil = jwtUtil;
        this.variantRepository = variantRepository;
        this.movementRepository = movementRepository;
    }

    /**
     * 外鍵順序：訂單 (異動紀錄由資料庫 ON DELETE CASCADE 一併刪除) → 購物車 → 使用者
     * → 庫存帳 → 規格 → 商品。
     */
    public void cleanUp(Collection<String> productIds) {
        orderRepository.deleteAll();
        cartRepository.deleteAll();
        userRepository.deleteAll();
        deleteProducts(productRepository, variantRepository, movementRepository, productIds);
    }

    /** 刪除測試商品與它們的規格、庫存帳 (其他測試類別也會用)。 */
    public static void deleteProducts(ProductRepository productRepository, ProductVariantRepository variantRepository,
                                      InventoryMovementRepository movementRepository, Collection<String> productIds) {
        for (String productId : productIds) {
            List<ProductVariant> variants = variantRepository.findByProductIdOrderBySortOrderAscIdAsc(productId);
            variants.forEach(variant -> movementRepository.deleteAll(
                    movementRepository.findByVariantIdOrderByIdDesc(variant.getId(), Pageable.unpaged()).getContent()));
            variantRepository.deleteAll(variants);
        }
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

    /** 建立上架商品與一個 600g 散茶規格 (料號 {id}-LL600，售價 price、庫存 stock)。 */
    public void saveProduct(String id, String name, int price, int stock) {
        saveProduct(productRepository, id, name, price, stock);
    }

    public static void saveProduct(ProductRepository productRepository, String id, String name, int price, int stock) {
        Product product = new Product();
        product.setId(id);
        product.setName(name);
        product.setCategory(ProductCategory.OOLONG_TEA);
        product.setImageUrl("/assets/" + id + ".jpg");
        product.addVariant(variant(id + "-LL600", "600g (一斤)", 600, price, stock, 1));
        productRepository.save(product);
    }

    public static ProductVariant variant(String sku, String label, Integer grams, int price, int stock, int sortOrder) {
        ProductVariant variant = new ProductVariant();
        variant.setSku(sku);
        variant.setType(VariantType.LOOSE_LEAF);
        variant.setLabel(label);
        variant.setNetWeightGrams(grams);
        variant.setPrice(price);
        variant.setStock(stock);
        variant.setSortOrder(sortOrder);
        return variant;
    }

    /** 商品的第一個規格 (saveProduct 建立的 600g)。 */
    public Long variantIdOf(String productId) {
        return variantRepository.findByProductIdOrderBySortOrderAscIdAsc(productId).get(0).getId();
    }

    /** 商品第一個規格目前的庫存 (直接查資料庫)。 */
    public int stockOf(String productId) {
        return variantRepository.currentStock(variantIdOf(productId)).orElseThrow();
    }

    /** 庫存帳總和，應永遠等於 stockOf。 */
    public long ledgerSumOf(String productId) {
        return movementRepository.sumDelta(variantIdOf(productId));
    }

    /** 加入購物車並下單，回傳訂單編號。 */
    public String placeOrder(String token, String body, String productId, int quantity) throws Exception {
        mockMvc.perform(authed(post("/api/cart/items"), token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"variantId\":" + variantIdOf(productId) + ",\"quantity\":" + quantity + "}"))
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
