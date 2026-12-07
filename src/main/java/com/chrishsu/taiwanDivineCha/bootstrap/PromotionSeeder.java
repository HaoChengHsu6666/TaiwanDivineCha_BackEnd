package com.chrishsu.taiwanDivineCha.bootstrap;

import com.chrishsu.taiwanDivineCha.constant.DiscountType;
import com.chrishsu.taiwanDivineCha.constant.PromotionRuleType;
import com.chrishsu.taiwanDivineCha.constant.VariantType;
import com.chrishsu.taiwanDivineCha.model.Coupon;
import com.chrishsu.taiwanDivineCha.model.Promotion;
import com.chrishsu.taiwanDivineCha.repository.CouponRepository;
import com.chrishsu.taiwanDivineCha.repository.PromotionRepository;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.core.annotation.Order;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Component;

/**
 * 示範用的促銷與優惠碼 (讓商店一開始就有優惠可用)，啟動時 (Flyway 之後) 寫入，可重複執行：
 * <ul>
 *   <li>促銷表完全是空的時，新增「品茗三件組優惠」：散茶任選 3 件現折 NT$200。</li>
 *   <li>沒有優惠碼 TEA100 時新增：訂單滿 NT$1,000 現折 NT$100 (總共可用 1000 次)。</li>
 * </ul>
 * 已存在 (包含停用的) 就不動，所以停用或修改後重新啟動不會被改回來。關閉：{@code SEED_PROMOTIONS_ENABLED=false}
 * (測試環境關閉，避免影響其他測試的金額)。
 */
@Slf4j
@Component
@Order(3)
public class PromotionSeeder implements ApplicationRunner {

    public static final String DEMO_COUPON = "TEA100";

    private final PromotionRepository promotionRepository;
    private final CouponRepository couponRepository;
    private final boolean enabled;

    public PromotionSeeder(PromotionRepository promotionRepository, CouponRepository couponRepository,
                           @Value("${app.seed.promotions.enabled:true}") boolean enabled) {
        this.promotionRepository = promotionRepository;
        this.couponRepository = couponRepository;
        this.enabled = enabled;
    }

    @Override
    public void run(ApplicationArguments args) {
        if (enabled) {
            seed();
        }
    }

    /** @return 新增的筆數 (促銷 + 優惠碼) */
    public int seed() {
        int created = 0;
        if (promotionRepository.count() == 0) {
            Promotion promotion = new Promotion();
            promotion.setName("品茗三件組優惠");
            promotion.setDescription("散裝茶任選 3 件現折 NT$200");
            promotion.setRuleType(PromotionRuleType.MIN_QUANTITY);
            promotion.setVariantType(VariantType.LOOSE_LEAF);
            promotion.setMinQuantity(3);
            promotion.setDiscountType(DiscountType.FIXED_AMOUNT);
            promotion.setDiscountValue(200);
            promotion.setPriority(10);
            promotionRepository.save(promotion);
            created++;
        }
        if (!couponRepository.existsByCode(DEMO_COUPON)) {
            Coupon coupon = new Coupon();
            coupon.setCode(DEMO_COUPON);
            coupon.setDescription("滿 NT$1,000 現折 NT$100");
            coupon.setDiscountType(DiscountType.FIXED_AMOUNT);
            coupon.setDiscountValue(100);
            coupon.setMinOrderAmount(1000);
            coupon.setUsageLimit(1000);
            try {
                couponRepository.save(coupon);
                created++;
            } catch (DataIntegrityViolationException e) {
                log.warn("Demo coupon already inserted by another instance");
            }
        }
        if (created > 0) {
            log.info("Seeded {} demo promotion(s)/coupon(s)", created);
        }
        return created;
    }
}
