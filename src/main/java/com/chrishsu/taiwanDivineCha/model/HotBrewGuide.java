package com.chrishsu.taiwanDivineCha.model;

import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;
import lombok.Data;

/** 熱泡建議 (products 的欄位，V5)：水溫、茶葉 / 水量比例、第 1–3 泡浸泡秒數。整組為空 = 沒有建議。 */
@Data
@Embeddable
public class HotBrewGuide {

    @Column(name = "hot_water_temp_c")
    private Integer waterTempC;

    @Column(name = "hot_tea_grams")
    private Integer teaGrams;

    @Column(name = "hot_water_ml")
    private Integer waterMl;

    @Column(name = "hot_steep1_seconds")
    private Integer steep1Seconds;

    @Column(name = "hot_steep2_seconds")
    private Integer steep2Seconds;

    @Column(name = "hot_steep3_seconds")
    private Integer steep3Seconds;
}
