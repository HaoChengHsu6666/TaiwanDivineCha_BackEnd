package com.chrishsu.taiwanDivineCha.service.impl;

import com.chrishsu.taiwanDivineCha.constant.CampaignStatus;
import com.chrishsu.taiwanDivineCha.constant.DiscountType;
import com.chrishsu.taiwanDivineCha.constant.PromotionRuleType;
import com.chrishsu.taiwanDivineCha.dto.admin.AdminCouponDto;
import com.chrishsu.taiwanDivineCha.dto.admin.AdminCouponRequest;
import com.chrishsu.taiwanDivineCha.dto.admin.AdminPromotionDto;
import com.chrishsu.taiwanDivineCha.dto.admin.AdminPromotionRequest;
import com.chrishsu.taiwanDivineCha.model.Coupon;
import com.chrishsu.taiwanDivineCha.model.Promotion;
import com.chrishsu.taiwanDivineCha.pricing.CouponCodes;
import com.chrishsu.taiwanDivineCha.repository.CouponRepository;
import com.chrishsu.taiwanDivineCha.repository.PromotionRepository;
import com.chrishsu.taiwanDivineCha.service.AdminPromotionService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.time.LocalDateTime;
import java.util.List;

@Slf4j
@Service
@RequiredArgsConstructor
public class AdminPromotionServiceImpl implements AdminPromotionService {

    private final PromotionRepository promotionRepository;
    private final CouponRepository couponRepository;

    // ---- 自動促銷 ----

    @Override
    @Transactional(readOnly = true)
    public List<AdminPromotionDto> listPromotions() {
        LocalDateTime now = LocalDateTime.now();
        return promotionRepository.findAllByOrderByPriorityDescIdDesc().stream().map(p -> toDto(p, now)).toList();
    }

    @Override
    @Transactional(readOnly = true)
    public AdminPromotionDto getPromotion(Long id) {
        return toDto(findPromotion(id), LocalDateTime.now());
    }

    @Override
    @Transactional
    public AdminPromotionDto createPromotion(AdminPromotionRequest request) {
        Promotion promotion = new Promotion();
        apply(request, promotion);
        promotion.setActive(request.getActive() == null || request.getActive());
        Promotion saved = promotionRepository.save(promotion);
        log.info("Promotion {} created (active {})", saved.getId(), saved.getActive());
        return toDto(saved, LocalDateTime.now());
    }

    @Override
    @Transactional
    public AdminPromotionDto updatePromotion(Long id, AdminPromotionRequest request) {
        Promotion promotion = findPromotion(id);
        apply(request, promotion);
        if (request.getActive() != null) {
            promotion.setActive(request.getActive());
        }
        log.info("Promotion {} updated", id);
        return toDto(promotionRepository.saveAndFlush(promotion), LocalDateTime.now());
    }

    @Override
    @Transactional
    public AdminPromotionDto setPromotionActive(Long id, boolean active) {
        Promotion promotion = findPromotion(id);
        promotion.setActive(active);
        log.info("Promotion {} {}", id, active ? "activated" : "deactivated");
        return toDto(promotionRepository.saveAndFlush(promotion), LocalDateTime.now());
    }

    /** 表單 → 實體 (已通過 Bean Validation)。與條件 / 折扣方式無關的欄位清空，避免留下誤導的舊值。 */
    private static void apply(AdminPromotionRequest request, Promotion promotion) {
        promotion.setName(request.getName().trim());
        promotion.setDescription(trimToNull(request.getDescription()));
        promotion.setRuleType(request.getRuleType());
        promotion.setVariantType(request.getVariantType());
        boolean byQuantity = request.getRuleType() == PromotionRuleType.MIN_QUANTITY;
        promotion.setMinQuantity(byQuantity ? request.getMinQuantity() : null);
        promotion.setMinAmount(byQuantity ? null : request.getMinAmount());
        promotion.setDiscountType(request.getDiscountType());
        promotion.setDiscountValue(request.getDiscountValue());
        promotion.setMaxDiscountAmount(request.getDiscountType() == DiscountType.PERCENTAGE
                ? request.getMaxDiscountAmount() : null);
        promotion.setStartAt(request.getStartAt());
        promotion.setEndAt(request.getEndAt());
        promotion.setPriority(request.getPriority() == null ? 0 : request.getPriority());
    }

    private Promotion findPromotion(Long id) {
        return promotionRepository.findById(id)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "找不到這個促銷活動。"));
    }

    private static AdminPromotionDto toDto(Promotion p, LocalDateTime now) {
        AdminPromotionDto dto = new AdminPromotionDto();
        dto.setId(p.getId());
        dto.setName(p.getName());
        dto.setDescription(p.getDescription());
        dto.setRuleType(p.getRuleType());
        dto.setVariantType(p.getVariantType());
        dto.setMinQuantity(p.getMinQuantity());
        dto.setMinAmount(p.getMinAmount());
        dto.setDiscountType(p.getDiscountType());
        dto.setDiscountValue(p.getDiscountValue());
        dto.setMaxDiscountAmount(p.getMaxDiscountAmount());
        dto.setStartAt(p.getStartAt());
        dto.setEndAt(p.getEndAt());
        dto.setPriority(p.getPriority());
        dto.setActive(Boolean.TRUE.equals(p.getActive()));
        dto.setStatus(CampaignStatus.of(Boolean.TRUE.equals(p.getActive()), p.getStartAt(), p.getEndAt(), now));
        dto.setCreatedDate(p.getCreatedDate());
        dto.setLastModifiedDate(p.getLastModifiedDate());
        return dto;
    }

    // ---- 優惠碼 ----

    @Override
    @Transactional(readOnly = true)
    public List<AdminCouponDto> listCoupons() {
        LocalDateTime now = LocalDateTime.now();
        return couponRepository.findAllByOrderByIdDesc().stream().map(c -> toDto(c, now)).toList();
    }

    @Override
    @Transactional(readOnly = true)
    public AdminCouponDto getCoupon(Long id) {
        return toDto(findCoupon(id), LocalDateTime.now());
    }

    @Override
    @Transactional
    public AdminCouponDto createCoupon(AdminCouponRequest request) {
        String code = CouponCodes.normalize(request.getCode());
        if (code == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "請填寫優惠碼。");
        }
        if (couponRepository.existsByCode(code)) {
            throw duplicate(code);
        }
        Coupon coupon = new Coupon();
        coupon.setCode(code);
        apply(request, coupon);
        coupon.setActive(request.getActive() == null || request.getActive());
        Coupon saved;
        try {
            saved = couponRepository.saveAndFlush(coupon);
        } catch (DataIntegrityViolationException e) {
            throw duplicate(code); // 兩個請求同時建立同一個代碼：唯一鍵擋下
        }
        log.info("Coupon {} ({}) created", saved.getId(), saved.getCode());
        return toDto(saved, LocalDateTime.now());
    }

    @Override
    @Transactional
    public AdminCouponDto updateCoupon(Long id, AdminCouponRequest request) {
        Coupon coupon = findCoupon(id);
        String code = CouponCodes.normalize(request.getCode());
        if (code != null && !code.equals(coupon.getCode())) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "優惠碼建立後不可修改 (取消訂單時以代碼歸還使用次數)；請停用後另建新的優惠碼。");
        }
        int used = couponRepository.usedCount(coupon.getCode()).orElse(0);
        if (request.getUsageLimit() != null && request.getUsageLimit() < used) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "使用次數上限 (" + request.getUsageLimit() + ") 不可小於已使用次數 (" + used + ")。");
        }
        apply(request, coupon);
        if (request.getActive() != null) {
            coupon.setActive(request.getActive());
        }
        log.info("Coupon {} updated", id);
        Coupon saved = couponRepository.saveAndFlush(coupon); // used_count 不可更新：不會蓋掉同時發生的使用
        return toDto(saved, LocalDateTime.now(), used);
    }

    @Override
    @Transactional
    public AdminCouponDto setCouponActive(Long id, boolean active) {
        Coupon coupon = findCoupon(id);
        coupon.setActive(active);
        log.info("Coupon {} {}", id, active ? "activated" : "deactivated");
        return toDto(couponRepository.saveAndFlush(coupon), LocalDateTime.now());
    }

    private static void apply(AdminCouponRequest request, Coupon coupon) {
        coupon.setDescription(trimToNull(request.getDescription()));
        coupon.setDiscountType(request.getDiscountType());
        coupon.setDiscountValue(request.getDiscountValue());
        coupon.setMaxDiscountAmount(request.getDiscountType() == DiscountType.PERCENTAGE
                ? request.getMaxDiscountAmount() : null);
        coupon.setMinOrderAmount(request.getMinOrderAmount() == null ? 0 : request.getMinOrderAmount());
        coupon.setUsageLimit(request.getUsageLimit());
        coupon.setStartAt(request.getStartAt());
        coupon.setEndAt(request.getEndAt());
    }

    private Coupon findCoupon(Long id) {
        return couponRepository.findById(id)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "找不到這個優惠碼。"));
    }

    private static ResponseStatusException duplicate(String code) {
        return new ResponseStatusException(HttpStatus.CONFLICT, "優惠碼「" + code + "」已存在，請換一個。");
    }

    private static AdminCouponDto toDto(Coupon c, LocalDateTime now) {
        return toDto(c, now, c.getUsedCount() == null ? 0 : c.getUsedCount());
    }

    private static AdminCouponDto toDto(Coupon c, LocalDateTime now, int used) {
        AdminCouponDto dto = new AdminCouponDto();
        dto.setId(c.getId());
        dto.setCode(c.getCode());
        dto.setDescription(c.getDescription());
        dto.setDiscountType(c.getDiscountType());
        dto.setDiscountValue(c.getDiscountValue());
        dto.setMaxDiscountAmount(c.getMaxDiscountAmount());
        dto.setMinOrderAmount(c.getMinOrderAmount());
        dto.setUsageLimit(c.getUsageLimit());
        dto.setUsedCount(used);
        dto.setRemainingUses(c.getUsageLimit() == null ? null : Math.max(0, c.getUsageLimit() - used));
        dto.setStartAt(c.getStartAt());
        dto.setEndAt(c.getEndAt());
        dto.setActive(Boolean.TRUE.equals(c.getActive()));
        CampaignStatus status = CampaignStatus.of(Boolean.TRUE.equals(c.getActive()), c.getStartAt(), c.getEndAt(), now);
        dto.setStatus(status == CampaignStatus.RUNNING && c.getUsageLimit() != null && used >= c.getUsageLimit()
                ? CampaignStatus.EXHAUSTED : status);
        dto.setCreatedDate(c.getCreatedDate());
        dto.setLastModifiedDate(c.getLastModifiedDate());
        return dto;
    }

    private static String trimToNull(String value) {
        return value == null || value.isBlank() ? null : value.trim();
    }
}
