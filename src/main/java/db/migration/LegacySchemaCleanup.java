package db.migration;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.sql.Connection;
import java.sql.DatabaseMetaData;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * 清除導入 Flyway 前 (Hibernate ddl-auto 時代) 留下的舊欄位與索引。由 {@link V4__cleanup_legacy_columns} 與
 * {@link LegacyIndexesBeforeV2Callback} 共用。
 * <p>
 * 每一步都先檢查實際結構、只處理存在的項目，所以可以重複執行；名稱大小寫依資料庫而異 (H2 為大寫)，比對不分大小寫。
 * 只用 JDBC metadata 與 MySQL / TiDB / H2 (MODE=MySQL) 都支援的 DDL。
 */
public final class LegacySchemaCleanup {

    private static final Logger log = LoggerFactory.getLogger(LegacySchemaCleanup.class);

    /** 實體已不對應的舊欄位 (表, 欄)，資料已在 V2 轉入 product_variants。 */
    static final List<String[]> LEGACY_COLUMNS = List.of(
            new String[]{"cart_item", "weight"},
            new String[]{"products", "price"},
            new String[]{"products", "stock"},
            new String[]{"products", "weight"});

    private LegacySchemaCleanup() {
    }

    /**
     * V4：移除仍存在的舊欄位 (先移除含該欄位的索引)，並把 order_items.weight 改回可為 NULL
     * (實體仍對應這個欄位：淨重快照，禮盒為 null)。
     */
    public static void cleanUp(Connection connection) throws SQLException {
        Schema schema = new Schema(connection);
        for (String[] legacy : LEGACY_COLUMNS) {
            Optional<String> table = schema.table(legacy[0]);
            if (table.isEmpty()) {
                continue;
            }
            Optional<String> column = schema.column(table.get(), legacy[1]);
            if (column.isEmpty()) {
                continue;
            }
            dropIndexesContaining(connection, schema, table.get(), column.get());
            execute(connection, "ALTER TABLE " + table.get() + " DROP COLUMN " + column.get());
        }
        Optional<String> orderItems = schema.table("order_items");
        if (orderItems.isPresent() && schema.isNotNull(orderItems.get(), "weight")) {
            execute(connection, "ALTER TABLE " + orderItems.get() + " MODIFY COLUMN weight INT NULL");
        }
    }

    /** V2 之前：移除含舊欄位的索引，讓 V2 的 DROP COLUMN 在 H2 / TiDB 上不會因複合索引而失敗。 */
    public static void dropLegacyIndexes(Connection connection) throws SQLException {
        Schema schema = new Schema(connection);
        for (String[] legacy : LEGACY_COLUMNS) {
            Optional<String> table = schema.table(legacy[0]);
            if (table.isPresent()) {
                Optional<String> column = schema.column(table.get(), legacy[1]);
                if (column.isPresent()) {
                    dropIndexesContaining(connection, schema, table.get(), column.get());
                }
            }
        }
    }

    /**
     * 移除含此欄位的索引 / 唯一鍵 (不含主鍵)。不能只靠 DROP COLUMN：H2 與舊版 TiDB 會拒絕刪除複合索引中的欄位，
     * MySQL 則會把索引縮成剩下的欄位 (例如唯一鍵 (cart_id, product_id))，讓同一商品的不同規格無法同時放進購物車。
     * 索引若是外鍵唯一可用的索引 (MySQL / TiDB 不允許刪除)，先在其餘欄位建立一般索引替代再刪除。
     */
    private static void dropIndexesContaining(Connection connection, Schema schema, String table, String column)
            throws SQLException {
        for (Map.Entry<String, List<String>> index : schema.indexesContaining(table, column).entrySet()) {
            try {
                dropIndex(connection, schema, table, index.getKey());
            } catch (SQLException needed) {
                List<String> remaining = new ArrayList<>(index.getValue());
                remaining.removeIf(c -> c.equalsIgnoreCase(column));
                if (remaining.isEmpty()) {
                    throw needed;
                }
                log.warn("Index {} could not be dropped directly ({}); adding a replacement index first",
                        index.getKey(), needed.getMessage());
                execute(connection, "CREATE INDEX idx_v4_" + table.toLowerCase() + "_" + String.join("_", remaining).toLowerCase()
                        + " ON " + table + " (" + String.join(", ", remaining) + ")");
                dropIndex(connection, schema, table, index.getKey());
            }
        }
    }

    private static void dropIndex(Connection connection, Schema schema, String table, String index)
            throws SQLException {
        if (schema.isH2()) {
            // H2：唯一約束要以約束名稱刪除 (背後的索引不能直接刪)；一般索引直接刪
            Optional<String> constraint = schema.constraintOwning(index);
            execute(connection, constraint.isPresent()
                    ? "ALTER TABLE " + table + " DROP CONSTRAINT " + constraint.get()
                    : "DROP INDEX " + index);
        } else {
            execute(connection, "ALTER TABLE " + table + " DROP INDEX `" + index + "`"); // MySQL / TiDB：唯一鍵也是索引
        }
    }

    private static void execute(Connection connection, String sql) throws SQLException {
        log.warn("Cleaning up legacy schema: {}", sql);
        try (Statement statement = connection.createStatement()) {
            statement.execute(sql);
        }
    }

    /** 以 JDBC metadata 查結構，回傳資料庫中的實際名稱。 */
    private static final class Schema {
        private final Connection connection;
        private final DatabaseMetaData meta;
        private final String catalog;
        private final String schema;

        Schema(Connection connection) throws SQLException {
            this.connection = connection;
            this.meta = connection.getMetaData();
            this.catalog = connection.getCatalog();
            this.schema = connection.getSchema();
        }

        boolean isH2() throws SQLException {
            return meta.getDatabaseProductName().toLowerCase().contains("h2");
        }

        Optional<String> table(String name) throws SQLException {
            try (ResultSet rs = meta.getTables(catalog, schema, null, new String[]{"TABLE", "BASE TABLE"})) {
                while (rs.next()) {
                    if (rs.getString("TABLE_NAME").equalsIgnoreCase(name)) {
                        return Optional.of(rs.getString("TABLE_NAME"));
                    }
                }
            }
            return Optional.empty();
        }

        Optional<String> column(String table, String name) throws SQLException {
            try (ResultSet rs = meta.getColumns(catalog, schema, table, null)) {
                while (rs.next()) {
                    if (rs.getString("COLUMN_NAME").equalsIgnoreCase(name)) {
                        return Optional.of(rs.getString("COLUMN_NAME"));
                    }
                }
            }
            return Optional.empty();
        }

        boolean isNotNull(String table, String name) throws SQLException {
            try (ResultSet rs = meta.getColumns(catalog, schema, table, null)) {
                while (rs.next()) {
                    if (rs.getString("COLUMN_NAME").equalsIgnoreCase(name)) {
                        return rs.getInt("NULLABLE") == DatabaseMetaData.columnNoNulls;
                    }
                }
            }
            return false;
        }

        /** 包含此欄位的索引 (不含主鍵) → 索引的欄位 (依順序)。 */
        Map<String, List<String>> indexesContaining(String table, String column) throws SQLException {
            String primaryKey = null;
            try (ResultSet rs = meta.getPrimaryKeys(catalog, schema, table)) {
                if (rs.next()) {
                    primaryKey = rs.getString("PK_NAME");
                }
            }
            Map<String, List<String>> all = new LinkedHashMap<>();
            try (ResultSet rs = meta.getIndexInfo(catalog, schema, table, false, false)) {
                while (rs.next()) {
                    String index = rs.getString("INDEX_NAME");
                    String indexColumn = rs.getString("COLUMN_NAME");
                    if (index == null || indexColumn == null || "PRIMARY".equalsIgnoreCase(index)
                            || index.equalsIgnoreCase(primaryKey) || index.toUpperCase().startsWith("PRIMARY_KEY")) {
                        continue;
                    }
                    all.computeIfAbsent(index, k -> new ArrayList<>()).add(indexColumn); // 依 ORDINAL_POSITION 排序回傳
                }
            }
            all.values().removeIf(columns -> columns.stream().noneMatch(c -> c.equalsIgnoreCase(column)));
            return all;
        }

        /** H2：擁有此索引的約束 (唯一鍵) 名稱。 */
        Optional<String> constraintOwning(String index) throws SQLException {
            String sql = "SELECT CONSTRAINT_NAME FROM INFORMATION_SCHEMA.TABLE_CONSTRAINTS WHERE INDEX_NAME = ?";
            try (PreparedStatement statement = connection.prepareStatement(sql)) {
                statement.setString(1, index);
                try (ResultSet rs = statement.executeQuery()) {
                    return rs.next() ? Optional.of(rs.getString(1)) : Optional.empty();
                }
            }
        }
    }
}
