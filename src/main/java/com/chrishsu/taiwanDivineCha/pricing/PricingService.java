package com.chrishsu.taiwanDivineCha.pricing;

import com.chrishsu.taiwanDivineCha.constant.DiscountType;
import com.chrishsu.taiwanDivineCha.constant.PromotionRuleType;
import com.chrishsu.taiwanDivineCha.model.Coupon;
import com.chrishsu.taiwanDivineCha.repository.CouponRepository;
import com.chrishsu.taiwanDivineCha.repository.PromotionRepository;
import com.chrishsu.taiwanDivineCha.cache.CacheNames;
import com.chrishsu.taiwanDivineCha.cache.TransactionalCaches;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

/**
 * 購物車計價 (購物車預覽與建立訂單共用同一套規則，所以結帳金額一定等於預覽金額)：
 * <ol>
 *   <li>商品小計：上架規格的目前售價 × 數量 (已下架的不計，結帳時會被擋下)。</li>
 *   <li>自動促銷：只套用一個。依 priority 由高到低，同優先序取折扣較大者。條件與百分比折扣都只看促銷範圍內
 *       (variant_type) 的商品；折扣不超過範圍內的金額。</li>
 *   <li>優惠碼：門檻 (min_order_amount) 與百分比折扣以「扣掉自動促銷後」的金額計算，折扣不超過該金額。
 *       不能使用時回傳原因 (couponError)，由呼叫端決定是顯示 (預覽) 還是擋下 (下單)。</li>
 *   <li>運費：目前全館免運 ({@link #SHIPPING_FEE})；訂單另存運費快照，日後收運費只需改這裡。</li>
 * </ol>
 * 使用次數在這裡只做檢查；真正的扣次數是下單時 CouponRepository.claim 的條件式 UPDATE。
 */
@Service
@RequiredArgsConstructor
public class PricingService {

    /** 運費 (目前全館免運)。 */
    public static final int SHIPPING_FEE = 0;

    static final String COUPON_NOT_FOUND = "找不到此優惠碼，請確認後再試。";

    private final PromotionRepository promotionRepository;
    private final CouponRepository couponRepository;
    private final TransactionalCaches caches;

    @Transactional(readOnly = true)
    public PricingResult price(List<PricingLine> lines, String couponCode) {
        LocalDateTime now = LocalDateTime.now();
        List<PricingLine> purchasable = lines.stream()
                .filter(line -> line.quantity() > 0 && line.variant().isPurchasable())
                .toList();
        int subtotal = purchasable.stream().mapToInt(PricingLine::subtotal).sum();

        PromotionRule promotion = null;
        int promotionDiscount = 0;
        String hint = null;
        for (PromotionRule candidate : enabledPromotions()) {
            if (!candidate.runningAt(now)) {
                continue;
            }
            Scope scope = Scope.of(candidate, purchasable);
            if (qualifies(candidate, scope)) {
                int discount = discount(candidate.discountType(), candidate.discountValue(),
                        candidate.maxDiscountAmount(), scope.amount());
                // 依優先序排序：第一個符合的優先序最高；同優先序取折扣較大者
                if (promotion == null || (candidate.priority() == promotion.priority()
                        && discount > promotionDiscount)) {
                    promotion = candidate;
                    promotionDiscount = discount;
                }
            } else if (hint == null && subtotal > 0) {
                hint = shortfallHint(candidate, scope);
            }
        }
        promotionDiscount = Math.min(promotionDiscount, subtotal);
        int afterPromotion = subtotal - promotionDiscount;

        Coupon coupon = null;
        int couponDiscount = 0;
        String couponError = null;
        String code = CouponCodes.normalize(couponCode);
        if (code != null) {
            Optional<Coupon> found = couponRepository.findByCode(code);
            // 不可用 Optional.map：可以使用時 ineligibility 回傳 null，map 會把它變成「找不到」
            couponError = found.isPresent() ? ineligibility(found.get(), afterPromotion, now) : COUPON_NOT_FOUND;
            if (couponError == null) {
                coupon = found.get();
                couponDiscount = Math.min(discount(coupon.getDiscountType(), coupon.getDiscountValue(),
                        coupon.getMaxDiscountAmount(), afterPromotion), afterPromotion);
            }
        }

        return new PricingResult(subtotal, promotion, promotionDiscount, coupon, couponDiscount, couponError,
                promotion == null ? hint : null, SHIPPING_FEE, afterPromotion - couponDiscount + SHIPPING_FEE);
    }

    /**
     * 啟用中的自動促銷 (快取 CacheNames.ACTIVE_PROMOTIONS；促銷寫入後交易提交即清除，直接改資料庫則最多
     * app.cache.promotions.ttl 後生效)。期間在呼叫端依現在時間判斷，所以快取不會讓促銷「卡住」在某個時間點。
     */
    private List<PromotionRule> enabledPromotions() {
        return caches.get(CacheNames.ACTIVE_PROMOTIONS, "enabled", () -> List.copyOf(
                promotionRepository.findByActiveTrueOrderByPriorityDescIdAsc().stream().map(PromotionRule::of).toList()));
    }

    /** 優惠碼不能使用的原因；可以使用時為 null。 */
    static String ineligibility(Coupon coupon, int orderAmount, LocalDateTime now) {
        if (!Boolean.TRUE.equals(coupon.getActive())) {
            return "此優惠碼目前無法使用。";
        }
        if (coupon.getStartAt() != null && coupon.getStartAt().isAfter(now)) {
            return "此優惠碼尚未開始使用。";
        }
        if (coupon.getEndAt() != null && !coupon.getEndAt().isAfter(now)) {
            return "此優惠碼已過期。";
        }
        if (coupon.getUsageLimit() != null && coupon.getUsedCount() >= coupon.getUsageLimit()) {
            return "此優惠碼已被使用完畢。";
        }
        if (orderAmount <= 0) {
            return "購物車沒有可結帳的商品，無法使用優惠碼。";
        }
        if (orderAmount < coupon.getMinOrderAmount()) {
            return "此優惠碼需訂單金額滿 " + money(coupon.getMinOrderAmount()) + "（目前 " + money(orderAmount) + "）。";
        }
        return null;
    }

    /** 折扣金額：固定金額或百分比 (無條件捨去)，套用上限，且不超過計算基礎。 */
    static int discount(DiscountType type, int value, Integer max, int base) {
        long amount = type == DiscountType.FIXED_AMOUNT ? value : (long) base * value / 100;
        if (max != null) {
            amount = Math.min(amount, max);
        }
        return (int) Math.max(0, Math.min(amount, base));
    }

    private static boolean qualifies(PromotionRule promotion, Scope scope) {
        return promotion.ruleType() == PromotionRuleType.MIN_QUANTITY
                ? promotion.minQuantity() != null && scope.quantity() >= promotion.minQuantity()
                : promotion.minAmount() != null && scope.amount() >= promotion.minAmount();
    }

    private static String shortfallHint(PromotionRule promotion, Scope scope) {
        String what = promotion.variantType() == null ? "" : promotion.variantType().getLabel();
        if (promotion.ruleType() == PromotionRuleType.MIN_QUANTITY && promotion.minQuantity() != null) {
            return "再買 " + (promotion.minQuantity() - scope.quantity()) + " 件" + what + "即可享「" + promotion.name() + "」";
        }
        if (promotion.minAmount() != null) {
            return "再買 " + money(promotion.minAmount() - scope.amount()) + what + "即可享「" + promotion.name() + "」";
        }
        return null;
    }

    static String money(int amount) {
        return String.format("NT$%,d", amount);
    }

    /** 促銷範圍內 (variant_type) 的件數與金額。 */
    private record Scope(int quantity, int amount) {
        static Scope of(PromotionRule promotion, List<PricingLine> lines) {
            int quantity = 0;
            int amount = 0;
            for (PricingLine line : lines) {
                if (promotion.variantType() == null || promotion.variantType() == line.variant().getType()) {
                    quantity += line.quantity();
                    amount += line.subtotal();
                }
            }
            return new Scope(quantity, amount);
        }
    }
}
