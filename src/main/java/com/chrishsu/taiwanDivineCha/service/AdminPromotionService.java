package com.chrishsu.taiwanDivineCha.service;

import com.chrishsu.taiwanDivineCha.dto.admin.AdminCouponDto;
import com.chrishsu.taiwanDivineCha.dto.admin.AdminCouponRequest;
import com.chrishsu.taiwanDivineCha.dto.admin.AdminPromotionDto;
import com.chrishsu.taiwanDivineCha.dto.admin.AdminPromotionRequest;

import java.util.List;

/**
 * 後台自動促銷與優惠碼管理 (僅 ADMIN；/api/admin/** 由 SecurityConfig 控管)。不提供刪除：用停用代替
 * (歷史訂單保存促銷名稱與優惠碼的快照)。促銷寫入後，PricingService 的促銷快取在交易提交後自動清除
 * (cache/CacheInvalidatingEntityListener)；優惠碼不快取。
 */
public interface AdminPromotionService {

    List<AdminPromotionDto> listPromotions();

    AdminPromotionDto getPromotion(Long id);

    AdminPromotionDto createPromotion(AdminPromotionRequest request);

    /** 整筆取代；request.active 為 null 時維持原狀。 */
    AdminPromotionDto updatePromotion(Long id, AdminPromotionRequest request);

    AdminPromotionDto setPromotionActive(Long id, boolean active);

    List<AdminCouponDto> listCoupons();

    AdminCouponDto getCoupon(Long id);

    /** 代碼轉大寫；重複 (不分大小寫) → 409。 */
    AdminCouponDto createCoupon(AdminCouponRequest request);

    /** 不可改代碼 (400)，不動已使用次數；使用上限不可小於已使用次數 (400)。 */
    AdminCouponDto updateCoupon(Long id, AdminCouponRequest request);

    AdminCouponDto setCouponActive(Long id, boolean active);
}
