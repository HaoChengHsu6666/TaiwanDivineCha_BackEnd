package com.chrishsu.taiwanDivineCha.repository;

import com.chrishsu.taiwanDivineCha.model.Promotion;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface PromotionRepository extends JpaRepository<Promotion, Long> {

    /**
     * 啟用中的促銷，依優先序由高到低 (同優先序依 id)。期間 (start_at / end_at) 不在這裡判斷：
     * 結果會被快取，期間由 PricingService 每次依現在時間檢查。
     */
    List<Promotion> findByActiveTrueOrderByPriorityDescIdAsc();

    /** 後台清單：優先序高的在前，同優先序新的在前。 */
    List<Promotion> findAllByOrderByPriorityDescIdDesc();
}
