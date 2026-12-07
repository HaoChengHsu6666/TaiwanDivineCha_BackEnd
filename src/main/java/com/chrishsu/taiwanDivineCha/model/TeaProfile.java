package com.chrishsu.taiwanDivineCha.model;

import com.chrishsu.taiwanDivineCha.constant.CaffeineLevel;
import com.chrishsu.taiwanDivineCha.constant.FlavorTag;
import com.chrishsu.taiwanDivineCha.constant.OxidationLevel;
import com.chrishsu.taiwanDivineCha.constant.RoastLevel;
import com.chrishsu.taiwanDivineCha.converter.FlavorTagListConverter;
import jakarta.persistence.Column;
import jakarta.persistence.Convert;
import jakarta.persistence.Embeddable;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import lombok.Data;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import java.util.List;

/** 茶品屬性 (products 的欄位，V5)。整組為空 = 沒有茶品資料 (例如禮盒)，Hibernate 載入時為 null。 */
@Data
@Embeddable
public class TeaProfile {

    @Enumerated(EnumType.STRING)
    @JdbcTypeCode(SqlTypes.VARCHAR)
    @Column(name = "roast_level", length = 20)
    private RoastLevel roastLevel;

    @Enumerated(EnumType.STRING)
    @JdbcTypeCode(SqlTypes.VARCHAR)
    @Column(name = "oxidation_level", length = 20)
    private OxidationLevel oxidationLevel;

    @Enumerated(EnumType.STRING)
    @JdbcTypeCode(SqlTypes.VARCHAR)
    @Column(name = "caffeine_level", length = 20)
    private CaffeineLevel caffeineLevel;

    @Convert(converter = FlavorTagListConverter.class)
    @Column(name = "flavor_tags", length = 255)
    private List<FlavorTag> flavorTags;
}
