package com.chrishsu.taiwanDivineCha.pricing;

import com.chrishsu.taiwanDivineCha.constant.DiscountType;
import com.chrishsu.taiwanDivineCha.constant.PromotionRuleType;
import com.chrishsu.taiwanDivineCha.constant.VariantType;
import com.chrishsu.taiwanDivineCha.model.Promotion;

import java.time.LocalDateTime;

/**
 * 自動促銷的不可變快照 (快取中共用，不放 JPA 實體)。期間是否有效由 {@link #runningAt} 依呼叫當下判斷：
 * start_at 含、end_at 不含，與原本的 SQL 條件相同。
 */
public record PromotionRule(
        Long id,
        String name,
        String description,
        PromotionRuleType ruleType,
        VariantType variantType,
        Integer minQuantity,
        Integer minAmount,
        DiscountType discountType,
        int discountValue,
        Integer maxDiscountAmount,
        LocalDateTime startAt,
        LocalDateTime endAt,
        int priority) {

    static PromotionRule of(Promotion p) {
        return new PromotionRule(p.getId(), p.getName(), p.getDescription(), p.getRuleType(), p.getVariantType(),
                p.getMinQuantity(), p.getMinAmount(), p.getDiscountType(), p.getDiscountValue(),
                p.getMaxDiscountAmount(), p.getStartAt(), p.getEndAt(), p.getPriority());
    }

    boolean runningAt(LocalDateTime now) {
        return (startAt == null || !startAt.isAfter(now)) && (endAt == null || endAt.isAfter(now));
    }
}
