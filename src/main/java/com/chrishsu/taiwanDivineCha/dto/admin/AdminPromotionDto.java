package com.chrishsu.taiwanDivineCha.dto.admin;

import com.chrishsu.taiwanDivineCha.constant.CampaignStatus;
import com.chrishsu.taiwanDivineCha.constant.DiscountType;
import com.chrishsu.taiwanDivineCha.constant.PromotionRuleType;
import com.chrishsu.taiwanDivineCha.constant.VariantType;
import lombok.Data;

import java.time.LocalDateTime;

/** 後台促銷清單 / 明細。status 依啟用旗標與期間即時計算。 */
@Data
public class AdminPromotionDto {
    private Long id;
    private String name;
    private String description;
    private PromotionRuleType ruleType;
    private VariantType variantType;
    private Integer minQuantity;
    private Integer minAmount;
    private DiscountType discountType;
    private Integer discountValue;
    private Integer maxDiscountAmount;
    private LocalDateTime startAt;
    private LocalDateTime endAt;
    private Integer priority;
    private Boolean active;
    private CampaignStatus status;
    private LocalDateTime createdDate;
    private LocalDateTime lastModifiedDate;
}
