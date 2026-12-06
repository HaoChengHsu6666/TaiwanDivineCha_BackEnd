package com.chrishsu.taiwanDivineCha.db;

import com.chrishsu.taiwanDivineCha.model.User;
import com.chrishsu.taiwanDivineCha.repository.ProductVariantRepository;
import com.chrishsu.taiwanDivineCha.repository.UserRepository;
import com.chrishsu.taiwanDivineCha.security.JwtUtil;
import com.chrishsu.taiwanDivineCha.constant.Role;
import db.migration.LegacyIndexesBeforeV2Callback;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * 正式環境的回歸測試：加入購物車 500 (cart_item.weight NOT NULL 殘留，1364 "Field 'weight' doesn't have a default value")。
 * <p>
 * 整個應用程式在「舊結構」的資料庫上啟動 (應用程式自己的 Flyway 跑 V2→V4，含 V2 前的 callback)，
 * 再以 API 把轉換出來的 600g 規格加入購物車並完成結帳。兩種起點各用一個獨立的 H2 資料庫：
 * <ul>
 *   <li>{@link BeforeV2}：V1 舊結構 + 舊的 (cart_id, product_id, weight) 唯一鍵 + weight NOT NULL，尚未跑 V2。</li>
 *   <li>{@link ReappearedAfterV2}：已到 V3，但 weight / price / stock 又被加回 (正式環境 TiDB 的實際狀況)。</li>
 * </ul>
 */
class LegacySchemaCartCheckoutTest {

    private static final String NOW = "CURRENT_TIMESTAMP";
    private static final String TEA = "Mucha_Tieguanyin";
    private static final String ORDER = """
            {"deliveryMethod":"HOME_DELIVERY","paymentMethod":"ATM_TRANSFER",
             "recipientName":"王小明","recipientEmail":"buyer@example.com","recipientPhone":"0912345678",
             "deliveryAddress":"台北市信義區市府路1號","atmAccountLast5":"12345"}
            """;

    private static DriverManagerDataSource dataSource(String url) {
        return new DriverManagerDataSource(url, "sa", "sa");
    }

    private static Flyway flyway(DriverManagerDataSource dataSource, String target) {
        return Flyway.configure().dataSource(dataSource).locations("classpath:db/migration").target(target)
                .callbacks(new LegacyIndexesBeforeV2Callback()).load();
    }

    /** V1 格式的舊資料：木柵鐵觀音 1000 元 / 庫存 42 (V2 轉成 LL600 規格)，舊購物車有 300g × 1。 */
    private static void legacyRows(JdbcTemplate jdbc) {
        jdbc.update("INSERT INTO users (user_id, email, is_email_verified, is_profile_completed, role, create_date, last_modified_date) "
                + "VALUES (1, 'legacy@example.com', 1, 0, 'USER', " + NOW + ", " + NOW + ")");
        jdbc.update("INSERT INTO products (id, name, category, image_url, price, stock, weight, active, created_date, last_modified_date) "
                + "VALUES ('" + TEA + "', '木柵鐵觀音', 'OOLONG_TEA', '/m.jpg', 1000, 42, '600g', 1, " + NOW + ", " + NOW + ")");
        jdbc.update("INSERT INTO cart (cart_id, user_id, created_date, last_modified_date) VALUES (1, 1, " + NOW + ", " + NOW + ")");
        jdbc.update("INSERT INTO cart_item (cart_id, product_id, quantity, weight, created_date, last_modified_date) "
                + "VALUES (1, '" + TEA + "', 1, 300, " + NOW + ", " + NOW + ")");
    }

    @SpringBootTest
    @AutoConfigureMockMvc
    abstract static class Scenario {

        @Autowired private MockMvc mockMvc;
        @Autowired private UserRepository userRepository;
        @Autowired private ProductVariantRepository variantRepository;
        @Autowired private PasswordEncoder passwordEncoder;
        @Autowired private JwtUtil jwtUtil;
        @Autowired private JdbcTemplate jdbc;

        private Long variantId(String sku) {
            return variantRepository.findByProductIdOrderBySortOrderAscIdAsc(TEA).stream()
                    .filter(v -> v.getSku().equals(sku)).findFirst().orElseThrow().getId();
        }

        private String buyerToken() {
            User user = new User();
            user.setEmail("buyer-" + System.nanoTime() + "@example.com");
            user.setName("買家");
            user.setPassword(passwordEncoder.encode("Passw0rd!"));
            user.setIsEmailVerified(true);
            user.setRole(Role.USER);
            return jwtUtil.generateToken(userRepository.save(user));
        }

        @Test
        void addTheMigrated600gSkuToTheCartAndCheckOut() throws Exception {
            assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM INFORMATION_SCHEMA.COLUMNS WHERE "
                    + "(TABLE_NAME = 'CART_ITEM' AND COLUMN_NAME = 'WEIGHT') "
                    + "OR (TABLE_NAME = 'PRODUCTS' AND COLUMN_NAME IN ('PRICE', 'STOCK', 'WEIGHT'))", Integer.class))
                    .as("legacy columns removed").isZero();

            String token = buyerToken();
            Long lb600 = variantId(TEA + "-LL600");

            // 正式環境失敗的請求：POST /api/cart/items {variantId: 600g, quantity}
            mockMvc.perform(post("/api/cart/items").header("Authorization", "Bearer " + token)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{\"variantId\":" + lb600 + ",\"quantity\":2}"))
                    .andExpect(status().isCreated());
            mockMvc.perform(post("/api/cart/items").header("Authorization", "Bearer " + token) // 同一規格再加 → 合併
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{\"variantId\":" + lb600 + ",\"quantity\":1}"))
                    .andExpect(status().isCreated());
            mockMvc.perform(get("/api/cart").header("Authorization", "Bearer " + token))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.cartItems.length()").value(1))
                    .andExpect(jsonPath("$.cartItems[0].sku").value(TEA + "-LL600"))
                    .andExpect(jsonPath("$.cartItems[0].quantity").value(3))
                    .andExpect(jsonPath("$.totalAmount").value(3000));

            // 結帳：伺服器端購物車 → 訂單，扣庫存、記帳、清空購物車
            mockMvc.perform(post("/api/orders").header("Authorization", "Bearer " + token)
                            .contentType(MediaType.APPLICATION_JSON).content(ORDER))
                    .andExpect(status().isCreated())
                    .andExpect(jsonPath("$.totalAmount").value(3000))
                    .andExpect(jsonPath("$.items[0].sku").value(TEA + "-LL600"))
                    .andExpect(jsonPath("$.items[0].weight").value(600));
            assertThat(variantRepository.currentStock(lb600)).contains(39);
            assertThat(jdbc.queryForObject("SELECT SUM(delta) FROM inventory_movements WHERE variant_id = ?",
                    Long.class, lb600)).isEqualTo(39L);
            mockMvc.perform(get("/api/cart").header("Authorization", "Bearer " + token))
                    .andExpect(jsonPath("$.cartItems.length()").value(0));

            // 舊會員從 V2 轉過來的購物車 (300g) 仍可讀取
            assertThat(jdbc.queryForObject("SELECT v.sku FROM cart_item ci JOIN product_variants v ON v.id = ci.variant_id "
                    + "WHERE ci.cart_id = 1", String.class)).isEqualTo(TEA + "-LL300");
        }
    }

    /** 尚未跑 V2 的舊資料庫，cart_item 有 (cart_id, product_id, weight) 唯一鍵、weight NOT NULL。 */
    @Nested
    class BeforeV2 extends Scenario {
        private static final String URL = "jdbc:h2:mem:legacy-before-v2;MODE=MySQL;DB_CLOSE_DELAY=-1";

        @DynamicPropertySource
        static void legacyDatabase(DynamicPropertyRegistry registry) {
            DriverManagerDataSource ds = dataSource(URL);
            flyway(ds, "1").migrate();
            JdbcTemplate jdbc = new JdbcTemplate(ds);
            legacyRows(jdbc);
            jdbc.execute("CREATE UNIQUE INDEX uk_legacy_cart_item_weight ON cart_item (cart_id, product_id, weight)");
            registry.add("spring.datasource.url", () -> URL); // 應用程式啟動時的 Flyway 跑 V2→V4
        }
    }

    /** 已到 V3，但舊欄位被重新加回 (正式環境 TiDB 的狀態)。 */
    @Nested
    class ReappearedAfterV2 extends Scenario {
        private static final String URL = "jdbc:h2:mem:legacy-after-v2;MODE=MySQL;DB_CLOSE_DELAY=-1";

        @DynamicPropertySource
        static void driftedDatabase(DynamicPropertyRegistry registry) {
            DriverManagerDataSource ds = dataSource(URL);
            flyway(ds, "1").migrate();
            JdbcTemplate jdbc = new JdbcTemplate(ds);
            legacyRows(jdbc);
            flyway(ds, "3").migrate();
            FlywayMigrationTest.reintroduceLegacyColumns(jdbc);
            registry.add("spring.datasource.url", () -> URL); // 應用程式啟動時的 Flyway 只跑 V4
        }
    }
}
