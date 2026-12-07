package com.chrishsu.taiwanDivineCha.converter;

import com.chrishsu.taiwanDivineCha.constant.FlavorTag;
import jakarta.persistence.AttributeConverter;
import jakarta.persistence.Converter;

import java.util.Arrays;
import java.util.List;
import java.util.stream.Collectors;

/**
 * 風味標籤 ↔ 逗號分隔的列舉名稱 (例如 "FLORAL,FRUITY")，與 V5 migration 寫入的格式相同。
 * 空清單存成 NULL (茶品資料整組為空時 Hibernate 才會把 embeddable 視為 null)；不認得的名稱略過。
 */
@Converter
public class FlavorTagListConverter implements AttributeConverter<List<FlavorTag>, String> {

    @Override
    public String convertToDatabaseColumn(List<FlavorTag> tags) {
        if (tags == null || tags.isEmpty()) {
            return null;
        }
        return tags.stream().map(Enum::name).collect(Collectors.joining(","));
    }

    @Override
    public List<FlavorTag> convertToEntityAttribute(String column) {
        if (column == null || column.isBlank()) {
            return null;
        }
        return Arrays.stream(column.split(","))
                .map(String::trim)
                .filter(name -> Arrays.stream(FlavorTag.values()).anyMatch(tag -> tag.name().equals(name)))
                .map(FlavorTag::valueOf)
                .distinct()
                .toList();
    }
}
