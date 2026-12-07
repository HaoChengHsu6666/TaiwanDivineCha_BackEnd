package com.chrishsu.taiwanDivineCha.pricing;

import com.chrishsu.taiwanDivineCha.constant.DiscountType;
import com.chrishsu.taiwanDivineCha.model.Coupon;
import org.junit.jupiter.api.Test;

import java.time.LocalDateTime;

import static org.assertj.core.api.Assertions.assertThat;

/** 折扣計算與優惠碼資格的純單元測試 (不需 Spring)。 */
class PricingServiceTest {

    private static final LocalDateTime NOW = LocalDateTime.of(2026, 12, 7, 12, 0);

    @Test
    void discountRules() {
        assertThat(PricingService.discount(DiscountType.FIXED_AMOUNT, 200, null, 1200)).isEqualTo(200);
        assertThat(PricingService.discount(DiscountType.FIXED_AMOUNT, 200, null, 150)).as("never more than the base").isEqualTo(150);
        assertThat(PricingService.discount(DiscountType.PERCENTAGE, 15, null, 999)).as("rounded down").isEqualTo(149);
        assertThat(PricingService.discount(DiscountType.PERCENTAGE, 15, 100, 999)).as("capped").isEqualTo(100);
        assertThat(PricingService.discount(DiscountType.PERCENTAGE, 100, null, 500)).isEqualTo(500);
        assertThat(PricingService.discount(DiscountType.PERCENTAGE, 10, null, 0)).isZero();
        assertThat(PricingService.discount(DiscountType.PERCENTAGE, 50, null, Integer.MAX_VALUE)).as("no int overflow")
                .isEqualTo(Integer.MAX_VALUE / 2);
    }

    @Test
    void couponEligibility() {
        assertThat(PricingService.ineligibility(coupon(c -> { }), 1000, NOW)).isNull();
        assertThat(PricingService.ineligibility(coupon(c -> c.setActive(false)), 1000, NOW)).isEqualTo("此優惠碼目前無法使用。");
        assertThat(PricingService.ineligibility(coupon(c -> c.setStartAt(NOW.plusSeconds(1))), 1000, NOW))
                .isEqualTo("此優惠碼尚未開始使用。");
        assertThat(PricingService.ineligibility(coupon(c -> c.setStartAt(NOW)), 1000, NOW)).as("start is inclusive").isNull();
        assertThat(PricingService.ineligibility(coupon(c -> c.setEndAt(NOW)), 1000, NOW)).as("end is exclusive")
                .isEqualTo("此優惠碼已過期。");
        assertThat(PricingService.ineligibility(coupon(c -> { c.setUsageLimit(3); c.setUsedCount(3); }), 1000, NOW))
                .isEqualTo("此優惠碼已被使用完畢。");
        assertThat(PricingService.ineligibility(coupon(c -> { c.setUsageLimit(3); c.setUsedCount(2); }), 1000, NOW)).isNull();
        assertThat(PricingService.ineligibility(coupon(c -> { }), 999, NOW))
                .isEqualTo("此優惠碼需訂單金額滿 NT$1,000（目前 NT$999）。");
        assertThat(PricingService.ineligibility(coupon(c -> c.setMinOrderAmount(0)), 0, NOW))
                .isEqualTo("購物車沒有可結帳的商品，無法使用優惠碼。");
        assertThat(CouponCodes.normalize("  tea100 ")).isEqualTo("TEA100");
        assertThat(CouponCodes.normalize("   ")).isNull();
    }

    private static Coupon coupon(java.util.function.Consumer<Coupon> customize) {
        Coupon coupon = new Coupon();
        coupon.setCode("TEA100");
        coupon.setDiscountType(DiscountType.FIXED_AMOUNT);
        coupon.setDiscountValue(100);
        coupon.setMinOrderAmount(1000);
        customize.accept(coupon);
        return coupon;
    }
}
