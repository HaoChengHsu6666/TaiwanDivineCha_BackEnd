package db.migration;

import org.flywaydb.core.api.MigrationVersion;
import org.flywaydb.core.api.callback.Callback;
import org.flywaydb.core.api.callback.Context;
import org.flywaydb.core.api.callback.Event;

import java.sql.SQLException;

/**
 * 在 V2 執行前移除含舊欄位 (cart_item.weight、products.price / stock / weight) 的索引。
 * <p>
 * 舊資料庫若有像 (cart_id, product_id, weight) 這樣的複合索引，V2 的 {@code DROP COLUMN weight} 在 H2 與舊版 TiDB 上
 * 會失敗 (MySQL 則會留下縮小後的唯一鍵 (cart_id, product_id))。已套用的 V2 不能修改 (checksum)，所以用 callback 處理；
 * callback 不影響 checksum，已經是 V2 以後的資料庫不會再觸發。Spring Boot 會自動套用 Callback bean
 * (見 config/FlywayConfig)。
 */
public class LegacyIndexesBeforeV2Callback implements Callback {

    private static final MigrationVersion V2 = MigrationVersion.fromVersion("2");

    @Override
    public boolean supports(Event event, Context context) {
        return event == Event.BEFORE_EACH_MIGRATE && context.getMigrationInfo() != null
                && V2.equals(context.getMigrationInfo().getVersion());
    }

    @Override
    public boolean canHandleInTransaction(Event event, Context context) {
        return true;
    }

    @Override
    public void handle(Event event, Context context) {
        try {
            LegacySchemaCleanup.dropLegacyIndexes(context.getConnection());
        } catch (SQLException e) {
            throw new IllegalStateException("Could not drop legacy indexes before V2", e);
        }
    }

    @Override
    public String getCallbackName() {
        return "legacy-indexes-before-v2";
    }
}
