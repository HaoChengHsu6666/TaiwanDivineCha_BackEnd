package com.chrishsu.taiwanDivineCha.repository;

import com.chrishsu.taiwanDivineCha.model.Promotion;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDateTime;
import java.util.List;

public interface PromotionRepository extends JpaRepository<Promotion, Long> {

    /** 目前有效的促銷：啟用中且在期間內 (start_at 含、end_at 不含)，依優先序由高到低。 */
    @Query("select p from Promotion p where p.active = true and (p.startAt is null or p.startAt <= :now) "
            + "and (p.endAt is null or p.endAt > :now) order by p.priority desc, p.id asc")
    List<Promotion> findActive(@Param("now") LocalDateTime now);
}
