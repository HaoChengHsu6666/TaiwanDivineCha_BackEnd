package com.chrishsu.taiwanDivineCha.repository;

import com.chrishsu.taiwanDivineCha.model.Coupon;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDateTime;
import java.util.Optional;

public interface CouponRepository extends JpaRepository<Coupon, Long> {

    /** code 需先正規化為大寫 (pricing/CouponCodes.normalize)。 */
    Optional<Coupon> findByCode(String code);

    boolean existsByCode(String code);

    /** 後台清單：新的在前。 */
    java.util.List<Coupon> findAllByOrderByIdDesc();

    /**
     * 下單時使用一次：條件式 UPDATE，只有仍啟用、未達使用上限時才會成功 (同時搶最後一次只有一筆成功)。
     * 在建立訂單的交易中執行：訂單回滾時次數一併還原。
     * @return 1 = 成功；0 = 已停用或已達上限
     */
    @Modifying
    @Query("update Coupon c set c.usedCount = c.usedCount + 1, c.lastModifiedDate = :now "
            + "where c.id = :id and c.active = true and (c.usageLimit is null or c.usedCount < c.usageLimit)")
    int claim(@Param("id") Long id, @Param("now") LocalDateTime now);

    /** 訂單取消時歸還使用次數 (不會小於 0)。 */
    @Modifying
    @Query("update Coupon c set c.usedCount = c.usedCount - 1, c.lastModifiedDate = :now "
            + "where c.code = :code and c.usedCount > 0")
    int release(@Param("code") String code, @Param("now") LocalDateTime now);

    @Query("select c.usedCount from Coupon c where c.code = :code")
    Optional<Integer> usedCount(@Param("code") String code);
}
