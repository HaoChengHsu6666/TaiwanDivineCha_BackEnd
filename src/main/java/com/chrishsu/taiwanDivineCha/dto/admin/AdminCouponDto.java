package com.chrishsu.taiwanDivineCha.dto.admin;

import com.chrishsu.taiwanDivineCha.constant.CampaignStatus;
import com.chrishsu.taiwanDivineCha.constant.DiscountType;
import lombok.Data;

import java.time.LocalDateTime;

/** 後台優惠碼清單 / 明細。remainingUses：不限次數時為 null；status 依啟用、期間與使用次數即時計算。 */
@Data
public class AdminCouponDto {
    private Long id;
    private String code;
    private String description;
    private DiscountType discountType;
    private Integer discountValue;
    private Integer maxDiscountAmount;
    private Integer minOrderAmount;
    private Integer usageLimit;
    private Integer usedCount;
    private Integer remainingUses;
    private LocalDateTime startAt;
    private LocalDateTime endAt;
    private Boolean active;
    private CampaignStatus status;
    private LocalDateTime createdDate;
    private LocalDateTime lastModifiedDate;
}
