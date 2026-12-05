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
        return Flyway.configure().dataSource(dataSource).locations("classpath:db/migration").target(target).load();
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
}
