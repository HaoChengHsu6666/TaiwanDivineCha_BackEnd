package com.chrishsu.taiwanDivineCha.db;

import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;

import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * V2__product_variants.sql 對「舊版資料」的轉換 (不經 Spring，用獨立的 H2 資料庫)：
 * 先只跑到 V1 (= 舊 schema)，寫入舊格式的商品 / 購物車 / 訂單，再跑 V2 並檢查結果。
 * 正式 MySQL 上的同一轉換另外以真正的舊 schema (Docker MySQL 8) 驗證過。
 */
class FlywayMigrationTest {

    private static final String NOW = "CURRENT_TIMESTAMP";

    private DriverManagerDataSource dataSource;
    private JdbcTemplate jdbc;

    @BeforeEach
    void setUp() {
        dataSource = new DriverManagerDataSource(
                "jdbc:h2:mem:flyway-migration-" + System.nanoTime() + ";MODE=MySQL;DB_CLOSE_DELAY=-1", "sa", "");
        jdbc = new JdbcTemplate(dataSource);
    }

    @AfterEach
    void tearDown() {
        jdbc.execute("SHUTDOWN");
    }

    private Flyway flyway(String target) {
        return Flyway.configure().dataSource(dataSource).locations("classpath:db/migration").target(target)
                .callbacks(new db.migration.LegacyIndexesBeforeV2Callback()).load(); // 與 Spring 的設定相同 (FlywayConfig)
    }

    @Test
    void v2MovesLegacyPriceStockAndCartWeightsOntoVariants() {
        flyway("1").migrate();
        jdbc.update("INSERT INTO users (user_id, email, is_email_verified, is_profile_completed, role, create_date, last_modified_date) "
                + "VALUES (1, 'm@example.com', 1, 0, 'USER', " + NOW + ", " + NOW + ")");
        jdbc.update("INSERT INTO products (id, name, category, image_url, price, stock, weight, active, created_date, last_modified_date) "
                + "VALUES ('dongding', '凍頂烏龍', 'OOLONG_TEA', '/d.jpg', 950, 42, '150g', 1, " + NOW + ", " + NOW + ")");
        jdbc.update("INSERT INTO products (id, name, category, image_url, price, stock, weight, active, created_date, last_modified_date) "
                + "VALUES ('empty', '缺貨茶', 'GREEN_TEA', '/e.jpg', 801, 0, '150g', 0, " + NOW + ", " + NOW + ")");
        jdbc.update("INSERT INTO cart (cart_id, user_id, created_date, last_modified_date) VALUES (1, 1, " + NOW + ", " + NOW + ")");
        jdbc.update("INSERT INTO cart_item (cart_item_id, cart_id, product_id, quantity, weight, created_date, last_modified_date) VALUES (1, 1, 'dongding', 2, 300, " + NOW + ", " + NOW + ")");
        jdbc.update("INSERT INTO cart_item (cart_item_id, cart_id, product_id, quantity, weight, created_date, last_modified_date) VALUES (2, 1, 'dongding', 1, 999, " + NOW + ", " + NOW + ")"); // 不支援的重量
        jdbc.update("INSERT INTO orders (order_id, order_number, user_id, total_amount, status, delivery_method, payment_method, "
                + "recipient_name, recipient_email, recipient_phone, created_date, last_modified_date) VALUES (1, '20260101000001', 1, 713, "
                + "'COMPLETED', 'HOME_DELIVERY', 'ATM_TRANSFER', '王', 'r@example.com', '0912345678', " + NOW + ", " + NOW + ")");
        jdbc.update("INSERT INTO order_items (order_item_id, order_id, product_id, product_name, unit_price, quantity, subtotal, weight) "
                + "VALUES (1, 1, 'dongding', '凍頂烏龍', 238, 3, 714, 150)");
        jdbc.update("INSERT INTO order_items (order_item_id, order_id, product_id, product_name, unit_price, quantity, subtotal, weight) "
                + "VALUES (2, 1, 'deleted-tea', '已刪除的茶', 100, 1, 100, 600)");

        flyway("latest").migrate();

        List<Map<String, Object>> variants = jdbc.queryForList(
                "SELECT sku, label, net_weight_grams, price, stock, sort_order FROM product_variants "
                        + "WHERE product_id = 'dongding' ORDER BY sort_order");
        assertThat(variants).extracting(v -> v.get("SKU") + "|" + v.get("PRICE") + "|" + v.get("STOCK"))
                .containsExactly("dongding-LL150|238|0", "dongding-LL300|475|0", "dongding-LL600|950|42");
        assertThat(variants).extracting(v -> v.get("LABEL"))
                .containsExactly("150g (四兩)", "300g (半斤)", "600g (一斤)");
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM product_variants WHERE product_id = 'empty'", Integer.class))
                .isEqualTo(3);

        // 期初庫存帳只寫有庫存的規格，帳 = 庫存
        assertThat(jdbc.queryForList("SELECT v.sku, m.delta, m.reason FROM inventory_movements m "
                        + "JOIN product_variants v ON v.id = m.variant_id"))
                .singleElement()
                .satisfies(m -> assertThat(m.get("SKU") + "|" + m.get("DELTA") + "|" + m.get("REASON"))
                        .isEqualTo("dongding-LL600|42|INITIAL"));

        // 購物車：300g 對應到 LL300；不支援的重量刪除
        assertThat(jdbc.queryForList("SELECT ci.quantity, v.sku FROM cart_item ci JOIN product_variants v ON v.id = ci.variant_id"))
                .singleElement()
                .satisfies(row -> assertThat(row.get("SKU") + "|" + row.get("QUANTITY")).isEqualTo("dongding-LL300|2"));

        // 歷史訂單：保留原單價與數量，補上料號與規格名稱；商品已不存在的保持 null
        List<Map<String, Object>> items = jdbc.queryForList(
                "SELECT unit_price, quantity, sku, variant_label, variant_id FROM order_items ORDER BY order_item_id");
        assertThat(items.get(0)).containsEntry("UNIT_PRICE", 238).containsEntry("QUANTITY", 3)
                .containsEntry("SKU", "dongding-LL150").containsEntry("VARIANT_LABEL", "150g (四兩)");
        assertThat(items.get(0).get("VARIANT_ID")).isNotNull();
        assertThat(items.get(1)).containsEntry("SKU", null).containsEntry("VARIANT_ID", null)
                .containsEntry("VARIANT_LABEL", "600g (一斤)");

        // 舊欄位已移除
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM INFORMATION_SCHEMA.COLUMNS WHERE TABLE_NAME = 'PRODUCTS' "
                + "AND COLUMN_NAME IN ('PRICE', 'STOCK', 'WEIGHT')", Integer.class)).isZero();

        // 資料庫層的保護：庫存不可小於 0、料號唯一、同一購物車同一規格只有一列
        assertThatThrownBy(() -> jdbc.update("UPDATE product_variants SET stock = -1 WHERE sku = 'dongding-LL600'"))
                .isInstanceOf(DataIntegrityViolationException.class);
        assertThatThrownBy(() -> jdbc.update("INSERT INTO product_variants (product_id, sku, type, label, price, sort_order, "
                + "created_date, last_modified_date) VALUES ('empty', 'dongding-LL600', 'LOOSE_LEAF', 'x', 1, 9, "
                + "CURRENT_TIMESTAMP, CURRENT_TIMESTAMP)")).isInstanceOf(DataIntegrityViolationException.class);
        assertThatThrownBy(() -> jdbc.update("INSERT INTO cart_item (cart_id, product_id, variant_id, quantity, created_date, last_modified_date) "
                + "SELECT 1, 'dongding', id, 1, " + NOW + ", " + NOW + " FROM product_variants WHERE sku = 'dongding-LL300'"))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    /** 寫入一個 V1 格式的會員、商品 (600g 庫存 42) 與購物車 (300g × 2)。 */
    private void insertLegacyRows() {
        jdbc.update("INSERT INTO users (user_id, email, is_email_verified, is_profile_completed, role, create_date, last_modified_date) "
                + "VALUES (1, 'm@example.com', 1, 0, 'USER', " + NOW + ", " + NOW + ")");
        jdbc.update("INSERT INTO products (id, name, category, image_url, price, stock, weight, active, created_date, last_modified_date) "
                + "VALUES ('Mucha_Tieguanyin', '木柵鐵觀音', 'OOLONG_TEA', '/m.jpg', 1000, 42, '600g', 1, " + NOW + ", " + NOW + ")");
        jdbc.update("INSERT INTO cart (cart_id, user_id, created_date, last_modified_date) VALUES (1, 1, " + NOW + ", " + NOW + ")");
        jdbc.update("INSERT INTO cart_item (cart_item_id, cart_id, product_id, quantity, weight, created_date, last_modified_date) "
                + "VALUES (1, 1, 'Mucha_Tieguanyin', 2, 300, " + NOW + ", " + NOW + ")");
    }

    /**
     * 正式環境 (TiDB) 的狀況：V2 之後 cart_item 又有 weight INT NOT NULL (無預設值，還在舊的
     * (cart_id, product_id, weight) 唯一鍵裡)，products 也多了 price / stock NOT NULL。新版的 INSERT 不寫這些欄位 →
     * 1364 "Field 'weight' doesn't have a default value" → 加入購物車 500。V4 要把它們清掉。
     */
    static void reintroduceLegacyColumns(JdbcTemplate jdbc) {
        jdbc.execute("ALTER TABLE cart_item ADD COLUMN weight INT DEFAULT 0 NOT NULL");
        jdbc.execute("ALTER TABLE cart_item ALTER COLUMN weight DROP DEFAULT");
        jdbc.execute("CREATE UNIQUE INDEX uk_legacy_cart_item_weight ON cart_item (cart_id, product_id, weight)");
        jdbc.execute("ALTER TABLE products ADD COLUMN price INT DEFAULT 0 NOT NULL");
        jdbc.execute("ALTER TABLE products ALTER COLUMN price DROP DEFAULT");
        jdbc.execute("ALTER TABLE products ADD COLUMN stock INT DEFAULT 0 NOT NULL");
        jdbc.execute("ALTER TABLE products ALTER COLUMN stock DROP DEFAULT");
        jdbc.execute("ALTER TABLE order_items MODIFY COLUMN weight INT NOT NULL");
    }

    private int legacyColumnCount() {
        return jdbc.queryForObject("SELECT COUNT(*) FROM INFORMATION_SCHEMA.COLUMNS WHERE "
                + "(TABLE_NAME = 'CART_ITEM' AND COLUMN_NAME = 'WEIGHT') "
                + "OR (TABLE_NAME = 'PRODUCTS' AND COLUMN_NAME IN ('PRICE', 'STOCK', 'WEIGHT'))", Integer.class);
    }

    /** 新版程式加入購物車時的 INSERT (與正式環境錯誤訊息中的語句相同，不含 weight)。 */
    private void insertCartItemLikeTheApp(String sku) {
        jdbc.update("INSERT INTO cart_item (cart_id, created_date, last_modified_date, product_id, quantity, variant_id) "
                + "SELECT 1, " + NOW + ", " + NOW + ", product_id, 1, id FROM product_variants WHERE sku = ?", sku);
    }

    @Test
    void v4RemovesLegacyColumnsThatReappearedAfterV2() {
        flyway("1").migrate();
        insertLegacyRows();
        flyway("3").migrate();
        reintroduceLegacyColumns(jdbc);
        assertThatThrownBy(() -> insertCartItemLikeTheApp("Mucha_Tieguanyin-LL600"))
                .as("reproduces the production error before V4").isInstanceOf(DataIntegrityViolationException.class);

        flyway("latest").migrate();

        assertThat(legacyColumnCount()).isZero();
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM INFORMATION_SCHEMA.INDEXES "
                + "WHERE INDEX_NAME = 'UK_LEGACY_CART_ITEM_WEIGHT'", Integer.class)).isZero();
        assertThat(jdbc.queryForObject("SELECT IS_NULLABLE FROM INFORMATION_SCHEMA.COLUMNS "
                + "WHERE TABLE_NAME = 'ORDER_ITEMS' AND COLUMN_NAME = 'WEIGHT'", String.class)).isEqualTo("YES");
        insertCartItemLikeTheApp("Mucha_Tieguanyin-LL600"); // 不再失敗
        assertThat(jdbc.queryForList("SELECT v.sku, ci.quantity FROM cart_item ci JOIN product_variants v ON v.id = ci.variant_id "
                        + "ORDER BY v.sku"))
                .extracting(r -> r.get("SKU") + "|" + r.get("QUANTITY"))
                .containsExactly("Mucha_Tieguanyin-LL300|2", "Mucha_Tieguanyin-LL600|1");
        // 新的唯一鍵 (cart_id, variant_id) 仍在
        assertThatThrownBy(() -> insertCartItemLikeTheApp("Mucha_Tieguanyin-LL600"))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    /** 舊資料庫在 V2 之前就有 (cart_id, product_id, weight) 唯一鍵：V2 → V4 照樣完成，購物車可寫入。 */
    @Test
    void legacyUniqueKeyOnWeightBeforeV2DoesNotBlockTheUpgrade() {
        flyway("1").migrate();
        insertLegacyRows();
        jdbc.execute("CREATE UNIQUE INDEX uk_legacy_cart_item_weight ON cart_item (cart_id, product_id, weight)");

        flyway("latest").migrate();

        assertThat(legacyColumnCount()).isZero();
        insertCartItemLikeTheApp("Mucha_Tieguanyin-LL600");
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM cart_item", Integer.class)).isEqualTo(2);
    }

    /** 全新資料庫 (V1→V4) 上 V4 什麼都不做；重複執行也不會出錯。 */
    @Test
    void v4IsANoOpOnACleanSchemaAndSafeToRepeat() throws Exception {
        flyway("4").migrate();
        assertThat(flyway("4").info().current().getVersion().getVersion()).isEqualTo("4");
        try (java.sql.Connection connection = dataSource.getConnection()) {
            db.migration.V4__cleanup_legacy_columns.cleanUp(connection);
            db.migration.V4__cleanup_legacy_columns.cleanUp(connection);
        }
        assertThat(legacyColumnCount()).isZero();
        assertThat(jdbc.queryForObject("SELECT IS_NULLABLE FROM INFORMATION_SCHEMA.COLUMNS "
                + "WHERE TABLE_NAME = 'ORDER_ITEMS' AND COLUMN_NAME = 'WEIGHT'", String.class)).isEqualTo("YES");
    }

    /**
     * V5 為既有的 8 款預設茶品補上茶品屬性與沖泡建議 (V7 再修正梨山)，跑完所有遷移後必須與 seed/products.json
     * (全新資料庫由 ProductSeeder 寫入) 完全一致；不在清單中的商品維持空白。
     */
    @Test
    void migrationsFillTheDefaultTeasExactlyLikeTheSeedFile() throws Exception {
        flyway("4").migrate();
        com.fasterxml.jackson.databind.JsonNode seeds = new com.fasterxml.jackson.databind.ObjectMapper().readTree(
                new org.springframework.core.io.ClassPathResource("seed/products.json").getInputStream());
        for (com.fasterxml.jackson.databind.JsonNode seed : seeds) {
            jdbc.update("INSERT INTO products (id, name, category, image_url, active, created_date, last_modified_date) "
                    + "VALUES (?, ?, ?, '/x.jpg', 1, " + NOW + ", " + NOW + ")",
                    seed.get("id").asText(), seed.get("name").asText(), seed.get("category").asText());
        }
        jdbc.update("INSERT INTO products (id, name, category, image_url, active, created_date, last_modified_date) "
                + "VALUES ('gift-box', '禮盒', 'GREEN_TEA', '/g.jpg', 1, " + NOW + ", " + NOW + ")");

        flyway("latest").migrate();

        assertThat(seeds.size()).isEqualTo(8);
        for (com.fasterxml.jackson.databind.JsonNode seed : seeds) {
            String id = seed.get("id").asText();
            Map<String, Object> row = jdbc.queryForMap("SELECT * FROM products WHERE id = ?", id);
            com.fasterxml.jackson.databind.JsonNode profile = seed.get("teaProfile");
            com.fasterxml.jackson.databind.JsonNode hot = seed.get("brewGuide").get("hot");
            com.fasterxml.jackson.databind.JsonNode cold = seed.get("brewGuide").get("cold");
            List<String> tags = new java.util.ArrayList<>();
            profile.get("flavorTags").forEach(t -> tags.add(t.asText()));
            assertThat(row).as(id)
                    .containsEntry("ROAST_LEVEL", profile.get("roastLevel").asText())
                    .containsEntry("OXIDATION_LEVEL", profile.get("oxidationLevel").asText())
                    .containsEntry("CAFFEINE_LEVEL", profile.get("caffeineLevel").asText())
                    .containsEntry("FLAVOR_TAGS", String.join(",", tags))
                    .containsEntry("HOT_WATER_TEMP_C", hot.get("waterTempC").asInt())
                    .containsEntry("HOT_TEA_GRAMS", hot.get("teaGrams").asInt())
                    .containsEntry("HOT_WATER_ML", hot.get("waterMl").asInt())
                    .containsEntry("HOT_STEEP1_SECONDS", hot.get("infusionSeconds").get(0).asInt())
                    .containsEntry("HOT_STEEP2_SECONDS", hot.get("infusionSeconds").get(1).asInt())
                    .containsEntry("HOT_STEEP3_SECONDS", hot.get("infusionSeconds").get(2).asInt())
                    .containsEntry("COLD_TEA_GRAMS", cold.get("teaGrams").asInt())
                    .containsEntry("COLD_WATER_ML", cold.get("waterMl").asInt())
                    .containsEntry("COLD_STEEP_HOURS", cold.get("steepHours").asInt());
        }
        assertThat(jdbc.queryForMap("SELECT roast_level, flavor_tags, hot_water_temp_c, cold_steep_hours FROM products "
                + "WHERE id = 'gift-box'")).allSatisfy((column, value) -> assertThat(value).as(column).isNull());
    }

    private static final String OLD_LISHAN_DESCRIPTION = "梨山烏龍綠，結合了綠茶的鮮爽和烏龍茶的醇厚，口感清雅回甘，帶有高山獨有的冷礦味。";

    /** V7：一直沒被改過的梨山 (舊名稱、綠茶、V5 的不發酵屬性) 變成與種子檔相同的高山青茶。 */
    @Test
    void v7TurnsTheUntouchedLishanSeedRowIntoTheHighMountainOolongOfTheSeedFile() throws Exception {
        flyway("4").migrate();
        jdbc.update("INSERT INTO products (id, name, category, image_url, description, active, created_date, last_modified_date) "
                + "VALUES ('Lishan_Green_Tea', '梨山烏龍綠', 'GREEN_TEA', '/l.jpg', ?, 1, " + NOW + ", " + NOW + ")",
                OLD_LISHAN_DESCRIPTION);

        flyway("latest").migrate();

        com.fasterxml.jackson.databind.JsonNode seed = null;
        for (com.fasterxml.jackson.databind.JsonNode node : new com.fasterxml.jackson.databind.ObjectMapper().readTree(
                new org.springframework.core.io.ClassPathResource("seed/products.json").getInputStream())) {
            if (node.get("id").asText().equals("Lishan_Green_Tea")) {
                seed = node;
            }
        }
        assertThat(seed).isNotNull();
        Map<String, Object> row = jdbc.queryForMap("SELECT * FROM products WHERE id = 'Lishan_Green_Tea'");
        assertThat(row)
                .containsEntry("NAME", "梨山高山青").containsEntry("NAME", seed.get("name").asText())
                .containsEntry("CATEGORY", "CHIN_TEA").containsEntry("CATEGORY", seed.get("category").asText())
                .containsEntry("DESCRIPTION", seed.get("description").asText())
                .containsEntry("ROAST_LEVEL", "NONE").containsEntry("OXIDATION_LEVEL", "LIGHT")
                .containsEntry("FLAVOR_TAGS", "FLORAL,FRUITY").containsEntry("HOT_WATER_TEMP_C", 95)
                .containsEntry("COLD_STEEP_HOURS", 8);
    }

    /** V7 只改「仍是種子資料」的欄位：管理員改過的名稱與茶品屬性保留，沒改過的分類與描述照樣修正。 */
    @Test
    void v7KeepsWhatAnAdminAlreadyChanged() {
        flyway("6").migrate();
        jdbc.update("INSERT INTO products (id, name, category, image_url, description, active, created_date, last_modified_date, "
                + "roast_level, oxidation_level, caffeine_level, flavor_tags, hot_water_temp_c, hot_tea_grams, hot_water_ml, "
                + "hot_steep1_seconds, hot_steep2_seconds, hot_steep3_seconds, cold_tea_grams, cold_water_ml, cold_steep_hours) "
                + "VALUES ('Lishan_Green_Tea', '梨山茶王', 'GREEN_TEA', '/l.jpg', ?, 1, " + NOW + ", " + NOW + ", "
                + "'NONE', 'UNFERMENTED', 'MEDIUM', 'FLORAL,HONEY', 85, 3, 150, 60, 45, 75, 10, 1000, 6)",
                OLD_LISHAN_DESCRIPTION);

        flyway("latest").migrate();

        assertThat(jdbc.queryForMap("SELECT name, category, description, oxidation_level, flavor_tags, hot_water_temp_c "
                + "FROM products WHERE id = 'Lishan_Green_Tea'"))
                .containsEntry("NAME", "梨山茶王")
                .containsEntry("OXIDATION_LEVEL", "UNFERMENTED").containsEntry("FLAVOR_TAGS", "FLORAL,HONEY")
                .containsEntry("HOT_WATER_TEMP_C", 85)
                .containsEntry("CATEGORY", "CHIN_TEA")
                .hasEntrySatisfying("DESCRIPTION", d -> assertThat(String.valueOf(d)).startsWith("梨山高山青，"));
    }

    /** V6：既有訂單沒有折扣，subtotal_amount 回填為 total_amount；折扣欄位為 0；優惠碼大小寫唯一由程式正規化。 */
    @Test
    void v6BackfillsTheSubtotalOfExistingOrders() {
        flyway("5").migrate();
        jdbc.update("INSERT INTO users (user_id, email, is_email_verified, is_profile_completed, role, create_date, last_modified_date) "
                + "VALUES (1, 'm@example.com', 1, 0, 'USER', " + NOW + ", " + NOW + ")");
        jdbc.update("INSERT INTO orders (order_id, order_number, user_id, total_amount, status, delivery_method, payment_method, "
                + "recipient_name, recipient_email, recipient_phone, created_date, last_modified_date) VALUES (1, '20261201000001', 1, 1250, "
                + "'COMPLETED', 'HOME_DELIVERY', 'ATM_TRANSFER', '王', 'r@example.com', '0912345678', " + NOW + ", " + NOW + ")");

        flyway("latest").migrate();

        assertThat(jdbc.queryForMap("SELECT subtotal_amount, promotion_discount, coupon_discount, shipping_fee, coupon_code, "
                + "promotion_name FROM orders WHERE order_id = 1"))
                .containsEntry("SUBTOTAL_AMOUNT", 1250).containsEntry("PROMOTION_DISCOUNT", 0)
                .containsEntry("COUPON_DISCOUNT", 0).containsEntry("SHIPPING_FEE", 0)
                .containsEntry("COUPON_CODE", null).containsEntry("PROMOTION_NAME", null);
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM promotions", Integer.class)).as("seeded by PromotionSeeder, not SQL").isZero();
        jdbc.update("INSERT INTO coupons (code, discount_type, discount_value, created_date, last_modified_date) "
                + "VALUES ('TEA100', 'FIXED_AMOUNT', 100, " + NOW + ", " + NOW + ")");
        assertThatThrownBy(() -> jdbc.update("INSERT INTO coupons (code, discount_type, discount_value, created_date, last_modified_date) "
                + "VALUES ('TEA100', 'FIXED_AMOUNT', 50, " + NOW + ", " + NOW + ")")).isInstanceOf(DataIntegrityViolationException.class);
        assertThatThrownBy(() -> jdbc.update("UPDATE coupons SET used_count = -1 WHERE code = 'TEA100'"))
                .isInstanceOf(DataIntegrityViolationException.class);
        assertThatThrownBy(() -> jdbc.update("INSERT INTO coupons (code, discount_type, discount_value, created_date, last_modified_date) "
                + "VALUES ('HALF', 'PERCENTAGE', 150, " + NOW + ", " + NOW + ")")).isInstanceOf(DataIntegrityViolationException.class);
    }
}
