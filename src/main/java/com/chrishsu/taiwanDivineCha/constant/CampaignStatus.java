package com.chrishsu.taiwanDivineCha.constant;

import java.time.LocalDateTime;

/**
 * 促銷 / 優惠碼在後台顯示的狀態 (依啟用旗標、期間與使用次數即時計算，不存資料庫)。
 * 前端 core/models/promotion.model.ts 的 CAMPAIGN_STATUS_LABELS 需同步。
 */
public enum CampaignStatus {
    RUNNING("進行中"),
    SCHEDULED("尚未開始"),
    EXPIRED("已結束"),
    INACTIVE("已停用"),
    /** 優惠碼使用次數已達上限。 */
    EXHAUSTED("已用完");

    private final String label;

    CampaignStatus(String label) {
        this.label = label;
    }

    public String getLabel() {
        return label;
    }

    /** 期間：start_at 含、end_at 不含 (與 PricingService 相同)。 */
    public static CampaignStatus of(boolean active, LocalDateTime startAt, LocalDateTime endAt, LocalDateTime now) {
        if (!active) {
            return INACTIVE;
        }
        if (startAt != null && startAt.isAfter(now)) {
            return SCHEDULED;
        }
        if (endAt != null && !endAt.isAfter(now)) {
            return EXPIRED;
        }
        return RUNNING;
    }
}
