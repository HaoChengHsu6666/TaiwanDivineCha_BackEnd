package com.chrishsu.taiwanDivineCha.logistics;

import java.util.Map;
import java.util.Optional;

/**
 * 超商物流狀態通知 → 本站事件。綠界以 RtnCode 表示物流狀態 (依超商 / B2C、C2C 不同)。
 * 下表為模擬用的常見代碼，<b>正式串接前需依綠界物流文件的狀態代碼表核對</b>。
 */
public enum LogisticsEventType {
    ARRIVED("商品已到店"),
    PICKED_UP("已取貨"),
    RETURNED("逾期未取貨退回"),
    OTHER("其他物流狀態");

    /** 模擬通知送出的代碼 (mock)。 */
    public static final Map<LogisticsEventType, String> MOCK_CODES = Map.of(
            ARRIVED, "2073", PICKED_UP, "2067", RETURNED, "2074");

    private static final Map<String, LogisticsEventType> BY_CODE = Map.ofEntries(
            Map.entry("2073", ARRIVED),   // 7-ELEVEN：商品配達門市
            Map.entry("3018", ARRIVED),   // 全家 / 萊爾富：到店
            Map.entry("2067", PICKED_UP), // 7-ELEVEN：消費者成功取件
            Map.entry("3022", PICKED_UP), // 全家 / 萊爾富：取件
            Map.entry("2074", RETURNED),  // 7-ELEVEN：逾期未取，退回
            Map.entry("3020", RETURNED)); // 全家 / 萊爾富：未取退回

    private final String label;

    LogisticsEventType(String label) {
        this.label = label;
    }

    public String getLabel() {
        return label;
    }

    public static LogisticsEventType fromCode(String rtnCode) {
        return Optional.ofNullable(rtnCode).map(BY_CODE::get).orElse(OTHER);
    }
}
