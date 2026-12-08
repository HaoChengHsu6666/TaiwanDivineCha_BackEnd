package com.chrishsu.taiwanDivineCha.dto.admin;

import com.chrishsu.taiwanDivineCha.constant.DiscountType;
import com.fasterxml.jackson.annotation.JsonIgnore;
import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * 後台新增 / 修改優惠碼 (POST、PUT /api/admin/coupons)。
 * - code 只在新增時使用 (不分大小寫，存成大寫)；建立後不可修改：取消訂單時以代碼歸還使用次數。
 * - 修改不會動到已使用次數 (used_count 只由下單 / 取消的條件式 UPDATE 改變)。
 * 前端 core/validators/promotion-rules.ts 需同步。
 */
@Data
public class AdminCouponRequest {

    public static final String CODE_REGEX = "^\\s*[A-Za-z0-9_-]{3,32}\\s*$";

    @Pattern(regexp = CODE_REGEX, message = "優惠碼需為 3–32 個英文字母、數字、- 或 _。")
    private String code;

    @Size(max = 255, message = "說明最多 255 個字。")
    private String description;

    @NotNull(message = "請選擇折扣方式。")
    private DiscountType discountType;

    @NotNull(message = "請填寫折扣數值。")
    @Min(value = 1, message = "折扣數值需大於 0。")
    @Max(value = 1_000_000, message = "折扣金額最多 NT$1,000,000。")
    private Integer discountValue;

    @Min(value = 1, message = "折扣上限需大於 0。")
    @Max(value = 1_000_000, message = "折扣上限最多 NT$1,000,000。")
    private Integer maxDiscountAmount;

    /** 最低消費 (扣掉自動促銷後的金額)；省略為 0。 */
    @Min(value = 0, message = "最低消費需為 0 以上。")
    @Max(value = 10_000_000, message = "最低消費最多 NT$10,000,000。")
    private Integer minOrderAmount;

    /** 總使用次數上限；null = 不限。 */
    @Min(value = 1, message = "使用次數上限需至少 1 次。")
    @Max(value = 1_000_000, message = "使用次數上限最多 1,000,000 次。")
    private Integer usageLimit;

    private LocalDateTime startAt;

    private LocalDateTime endAt;

    private Boolean active;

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
