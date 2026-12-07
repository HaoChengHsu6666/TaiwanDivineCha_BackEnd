package com.chrishsu.taiwanDivineCha.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;

/**
 * 沖泡建議 (回應、後台請求與 seed/products.json 共用)：熱泡與冷泡各自可省略 (null = 沒有建議)。
 * 驗證規則與前端 core/validators/product-rules.ts 的 BREW_LIMITS 一致。
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class BrewGuideDto {

    @Valid
    private Hot hot;

    @Valid
    private Cold cold;

    /** 熱泡：水溫、茶葉 / 水量比例、第 1–3 泡浸泡秒數。 */
    @Data
    @NoArgsConstructor
    @AllArgsConstructor
    public static class Hot {
        @NotNull(message = "熱泡水溫需介於 60–100°C。")
        @Min(value = 60, message = "熱泡水溫需介於 60–100°C。")
        @Max(value = 100, message = "熱泡水溫需介於 60–100°C。")
        private Integer waterTempC;

        @NotNull(message = "熱泡茶葉量需介於 1–30 公克。")
        @Min(value = 1, message = "熱泡茶葉量需介於 1–30 公克。")
        @Max(value = 30, message = "熱泡茶葉量需介於 1–30 公克。")
        private Integer teaGrams;

        @NotNull(message = "熱泡水量需介於 50–1000 毫升。")
        @Min(value = 50, message = "熱泡水量需介於 50–1000 毫升。")
        @Max(value = 1000, message = "熱泡水量需介於 50–1000 毫升。")
        private Integer waterMl;

        /** 第 1、2、3 泡的浸泡秒數 (固定 3 個)。 */
        @NotNull(message = "請填寫第 1–3 泡的浸泡秒數。")
        @Size(min = 3, max = 3, message = "請填寫第 1–3 泡的浸泡秒數。")
        private List<@NotNull(message = "每泡浸泡時間需介於 5–600 秒。")
                @Min(value = 5, message = "每泡浸泡時間需介於 5–600 秒。")
                @Max(value = 600, message = "每泡浸泡時間需介於 5–600 秒。") Integer> infusionSeconds;
    }

    /** 冷泡：茶葉 / 水量比例與冷藏浸泡時數。 */
    @Data
    @NoArgsConstructor
    @AllArgsConstructor
    public static class Cold {
        @NotNull(message = "冷泡茶葉量需介於 1–50 公克。")
        @Min(value = 1, message = "冷泡茶葉量需介於 1–50 公克。")
        @Max(value = 50, message = "冷泡茶葉量需介於 1–50 公克。")
        private Integer teaGrams;

        @NotNull(message = "冷泡水量需介於 100–3000 毫升。")
        @Min(value = 100, message = "冷泡水量需介於 100–3000 毫升。")
        @Max(value = 3000, message = "冷泡水量需介於 100–3000 毫升。")
        private Integer waterMl;

        @NotNull(message = "冷泡時間需介於 1–24 小時。")
        @Min(value = 1, message = "冷泡時間需介於 1–24 小時。")
        @Max(value = 24, message = "冷泡時間需介於 1–24 小時。")
        private Integer steepHours;
    }
}
