package db.migration;

import org.flywaydb.core.api.migration.BaseJavaMigration;
import org.flywaydb.core.api.migration.Context;

import java.sql.Connection;
import java.sql.SQLException;

/**
 * V4：清掉 V2 之後仍存在的舊欄位 (見 {@link LegacySchemaCleanup})。
 * <p>
 * 正式環境 (TiDB) 的 cart_item 在 V2 之後仍有 weight INT NOT NULL (無預設值)：新版實體不寫這個欄位，加入購物車的
 * INSERT 失敗 (1364 "Field 'weight' doesn't have a default value" → 500)。V2 的 DROP COLUMN 若失敗，Flyway 會把 V2
 * 標記為失敗、應用程式無法啟動，所以這些欄位最可能是 V2 之後被舊版程式 (ddl-auto=update、實體還有 weight / price / stock)
 * 連上同一個資料庫時重新加回的。
 * <p>
 * 只處理實際存在的項目：可重複執行，全新資料庫 (V1→V4) 上什麼都不做。
 * 用 Java migration 而不是 .sql：MySQL 8 不支援 DROP COLUMN IF EXISTS，測試用的 H2 不支援 PREPARE / EXECUTE，
 * 沒有一份 SQL 能在 MySQL、TiDB、H2 上都「先檢查再刪除」；JDBC metadata 三者通用。
 */
public class V4__cleanup_legacy_columns extends BaseJavaMigration {

    @Override
    public void migrate(Context context) throws Exception {
        cleanUp(context.getConnection());
    }

    /** 可重複執行 (測試直接呼叫)。 */
    public static void cleanUp(Connection connection) throws SQLException {
        LegacySchemaCleanup.cleanUp(connection);
    }
}
