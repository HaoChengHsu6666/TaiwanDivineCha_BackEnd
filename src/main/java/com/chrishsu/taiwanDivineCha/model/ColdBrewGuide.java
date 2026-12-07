package com.chrishsu.taiwanDivineCha.model;

import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;
import lombok.Data;

/** 冷泡建議 (products 的欄位，V5)：茶葉 / 水量比例與冷藏浸泡時數。整組為空 = 沒有建議。 */
@Data
@Embeddable
public class ColdBrewGuide {

    @Column(name = "cold_tea_grams")
    private Integer teaGrams;

    @Column(name = "cold_water_ml")
    private Integer waterMl;

    @Column(name = "cold_steep_hours")
    private Integer steepHours;
}
