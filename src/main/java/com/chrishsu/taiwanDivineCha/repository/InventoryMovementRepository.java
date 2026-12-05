package com.chrishsu.taiwanDivineCha.repository;

import com.chrishsu.taiwanDivineCha.model.InventoryMovement;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.List;

@Repository
public interface InventoryMovementRepository extends JpaRepository<InventoryMovement, Long> {

    /** 某規格的異動紀錄 (新的在前，分頁)。 */
    Page<InventoryMovement> findByVariantIdOrderByIdDesc(Long variantId, Pageable pageable);

    List<InventoryMovement> findByOrderNumberOrderByIdAsc(String orderNumber);

    /** 帳的總和；應永遠等於規格目前的 stock (測試與對帳用)。 */
    @Query("select coalesce(sum(m.delta), 0) from InventoryMovement m where m.variant.id = :variantId")
    long sumDelta(@Param("variantId") Long variantId);
}
