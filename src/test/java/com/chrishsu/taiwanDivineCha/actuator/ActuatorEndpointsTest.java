package com.chrishsu.taiwanDivineCha.actuator;

import com.chrishsu.taiwanDivineCha.constant.Role;
import com.chrishsu.taiwanDivineCha.repository.CartRepository;
import com.chrishsu.taiwanDivineCha.repository.InventoryMovementRepository;
import com.chrishsu.taiwanDivineCha.repository.OrderRepository;
import com.chrishsu.taiwanDivineCha.repository.ProductRepository;
import com.chrishsu.taiwanDivineCha.repository.ProductVariantRepository;
import com.chrishsu.taiwanDivineCha.repository.UserRepository;
import com.chrishsu.taiwanDivineCha.security.JwtUtil;
import com.chrishsu.taiwanDivineCha.support.OrderFixtures;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.web.servlet.MockMvc;

import java.util.List;

import static com.chrishsu.taiwanDivineCha.support.OrderFixtures.authed;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Actuator：health / info 公開且不洩漏細節 (未登入、一般會員只看到 {"status":"UP"})，ADMIN 才看得到各元件；
 * 其他端點 (env、metrics、heapdump…) 未登入 401、一般會員 403，連 ADMIN 也是 404 (根本沒有建立)。
 */
@SpringBootTest
@AutoConfigureMockMvc
class ActuatorEndpointsTest {

    private static final String[] SENSITIVE = {
            "/actuator/env", "/actuator/metrics", "/actuator/beans", "/actuator/configprops", "/actuator/heapdump",
            "/actuator/threaddump", "/actuator/loggers", "/actuator/mappings", "/actuator/caches",
            "/actuator/scheduledtasks", "/actuator/conditions", "/actuator/prometheus"};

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
    private String userToken;

    @BeforeEach
    void setUp() {
        fixtures = new OrderFixtures(mockMvc, userRepository, cartRepository, orderRepository, productRepository,
                passwordEncoder, jwtUtil, variantRepository, movementRepository);
        cleanUp();
        adminToken = fixtures.tokenFor(fixtures.saveUser("admin@example.com", Role.ADMIN));
        userToken = fixtures.tokenFor(fixtures.saveUser("member@example.com", Role.USER));
    }

    @AfterEach
    void cleanUp() {
        fixtures.cleanUp(List.of());
    }

    @Test
    void healthIsPublicAndRevealsNothingButTheStatus() throws Exception {
        mockMvc.perform(get("/actuator/health"))
                .andExpect(status().isOk())
                .andExpect(content().json("{\"status\":\"UP\"}", true)); // 完全相同：沒有 components / details
        mockMvc.perform(authed(get("/actuator/health"), userToken))
                .andExpect(status().isOk())
                .andExpect(content().json("{\"status\":\"UP\"}", true));
        // 個別元件也不公開
        mockMvc.perform(get("/actuator/health/db")).andExpect(status().isNotFound());
    }

    @Test
    void adminsSeeComponentDetails() throws Exception {
        mockMvc.perform(authed(get("/actuator/health"), adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("UP"))
                .andExpect(jsonPath("$.components.db.status").value("UP"))
                .andExpect(jsonPath("$.components.db.details.database").value("H2"))
                .andExpect(jsonPath("$.components.diskSpace.status").value("UP"))
                .andExpect(jsonPath("$.components.mail").doesNotExist()); // Render 擋 SMTP：不檢查郵件
        mockMvc.perform(authed(get("/actuator/health/db"), adminToken))
                .andExpect(status().isOk()).andExpect(jsonPath("$.status").value("UP"));
    }

    @Test
    void infoIsPublicAndShowsTheBuild() throws Exception {
        mockMvc.perform(get("/actuator/info"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.build.artifact").value("TaiwanDivineCha"))
                .andExpect(jsonPath("$.build.version").exists());
    }

    @Test
    void everyOtherEndpointIsClosed() throws Exception {
        for (String path : SENSITIVE) {
            mockMvc.perform(get(path)).andExpect(status().isUnauthorized());
            mockMvc.perform(authed(get(path), userToken)).andExpect(status().isForbidden());
            mockMvc.perform(authed(get(path), adminToken)).andExpect(status().isNotFound()); // 沒有建立
        }
        mockMvc.perform(post("/actuator/shutdown")).andExpect(status().isUnauthorized());
        mockMvc.perform(get("/actuator")).andExpect(status().isUnauthorized());
        // ADMIN 的端點清單只有 health 與 info
        mockMvc.perform(authed(get("/actuator"), adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$._links.health").exists())
                .andExpect(jsonPath("$._links.info").exists())
                .andExpect(jsonPath("$._links.env").doesNotExist())
                .andExpect(jsonPath("$._links.metrics").doesNotExist());
    }
}
