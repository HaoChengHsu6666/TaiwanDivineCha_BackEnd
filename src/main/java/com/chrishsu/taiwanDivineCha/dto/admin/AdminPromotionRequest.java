package com.chrishsu.taiwanDivineCha.dto.admin;

import com.chrishsu.taiwanDivineCha.constant.DiscountType;
import com.chrishsu.taiwanDivineCha.constant.PromotionRuleType;
import com.chrishsu.taiwanDivineCha.constant.VariantType;
import com.fasterxml.jackson.annotation.JsonIgnore;
import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * 後台新增 / 修改自動促銷 (POST、PUT /api/admin/promotions)。修改為整筆取代；active 省略時新增預設啟用、修改時維持原狀。
 * 前端 core/validators/promotion-rules.ts 需同步。
 */
@Data
public class AdminPromotionRequest {

    @NotBlank(message = "請填寫促銷名稱。")
    @Size(max = 100, message = "促銷名稱最多 100 個字。")
    private String name;

    @Size(max = 255, message = "說明最多 255 個字。")
    private String description;

    @NotNull(message = "請選擇促銷條件。")
    private PromotionRuleType ruleType;

    /** 只計算這種規格 (例如散茶)；null = 全部商品。 */
    private VariantType variantType;

    @Min(value = 1, message = "件數門檻需至少 1 件。")
    @Max(value = 999, message = "件數門檻最多 999 件。")
    private Integer minQuantity;

    @Min(value = 1, message = "金額門檻需至少 NT$1。")
    @Max(value = 10_000_000, message = "金額門檻最多 NT$10,000,000。")
    private Integer minAmount;

    @NotNull(message = "請選擇折扣方式。")
    private DiscountType discountType;

    @NotNull(message = "請填寫折扣數值。")
    @Min(value = 1, message = "折扣數值需大於 0。")
    @Max(value = 1_000_000, message = "折扣金額最多 NT$1,000,000。")
    private Integer discountValue;

    /** 百分比折扣的上限 (元)；固定金額折扣不使用。 */
    @Min(value = 1, message = "折扣上限需大於 0。")
    @Max(value = 1_000_000, message = "折扣上限最多 NT$1,000,000。")
    private Integer maxDiscountAmount;

    private LocalDateTime startAt;

    private LocalDateTime endAt;

    /** 同時符合多個促銷時數字大的優先；省略為 0。 */
    @Min(value = -999, message = "優先序需介於 -999–999。")
    @Max(value = 999, message = "優先序需介於 -999–999。")
    private Integer priority;

    private Boolean active;

    @JsonIgnore
    @AssertTrue(message = "件數門檻需至少 1 件。")
    public boolean isQuantityThresholdPresent() {
        return ruleType != PromotionRuleType.MIN_QUANTITY || minQuantity != null;
    }

    @JsonIgnore
    @AssertTrue(message = "金額門檻需至少 NT$1。")
    public boolean isAmountThresholdPresent() {
        return ruleType != PromotionRuleType.MIN_AMOUNT || minAmount != null;
    }

    @JsonIgnore
    @AssertTrue(message = "百分比折扣需介於 1–100。")
    public boolean isPercentageInRange() {
        return discountType != DiscountType.PERCENTAGE || discountValue == null || discountValue <= 100;
    }

    @JsonIgnore
    @AssertTrue(message = "結束時間需晚於開始時間。")
    public boolean isPeriodValid() {
        return startAt == null || endAt == null || endAt.isAfter(startAt);
    }
}
