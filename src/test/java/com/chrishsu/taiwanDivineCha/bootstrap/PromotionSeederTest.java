package com.chrishsu.taiwanDivineCha.bootstrap;

import com.chrishsu.taiwanDivineCha.constant.DiscountType;
import com.chrishsu.taiwanDivineCha.constant.PromotionRuleType;
import com.chrishsu.taiwanDivineCha.constant.VariantType;
import com.chrishsu.taiwanDivineCha.model.Coupon;
import com.chrishsu.taiwanDivineCha.model.Promotion;
import com.chrishsu.taiwanDivineCha.repository.CouponRepository;
import com.chrishsu.taiwanDivineCha.repository.PromotionRepository;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

import static org.assertj.core.api.Assertions.assertThat;

/** 示範促銷與優惠碼：只在缺少時新增，可重複執行，已停用的不會被改回來。 */
@SpringBootTest
class PromotionSeederTest {

    @Autowired private PromotionSeeder seeder;
    @Autowired private PromotionRepository promotionRepository;
    @Autowired private CouponRepository couponRepository;

    @BeforeEach
    @AfterEach
    void cleanUp() {
        promotionRepository.deleteAll();
        couponRepository.deleteAll();
    }

    @Test
    void seedsTheBundleAndTea100OnceAndKeepsAdminChanges() {
        assertThat(seeder.seed()).isEqualTo(2);

        Promotion promotion = promotionRepository.findAll().get(0);
        assertThat(promotion.getName()).isEqualTo("品茗三件組優惠");
        assertThat(promotion.getRuleType()).isEqualTo(PromotionRuleType.MIN_QUANTITY);
        assertThat(promotion.getVariantType()).isEqualTo(VariantType.LOOSE_LEAF);
        assertThat(promotion.getMinQuantity()).isEqualTo(3);
        assertThat(promotion.getDiscountValue()).isEqualTo(200);
        assertThat(promotion.getActive()).isTrue();

        Coupon coupon = couponRepository.findByCode("TEA100").orElseThrow();
        assertThat(coupon.getDiscountType()).isEqualTo(DiscountType.FIXED_AMOUNT);
        assertThat(coupon.getDiscountValue()).isEqualTo(100);
        assertThat(coupon.getMinOrderAmount()).isEqualTo(1000);
        assertThat(coupon.getUsedCount()).isZero();

        // 停用後重新啟動：不新增、不改回
        promotion.setActive(false);
        promotionRepository.save(promotion);
        coupon.setActive(false);
        couponRepository.save(coupon);
        assertThat(seeder.seed()).isZero();
        assertThat(promotionRepository.count()).isEqualTo(1);
        assertThat(promotionRepository.findAll().get(0).getActive()).isFalse();
        assertThat(couponRepository.findByCode("TEA100").orElseThrow().getActive()).isFalse();
    }
}
