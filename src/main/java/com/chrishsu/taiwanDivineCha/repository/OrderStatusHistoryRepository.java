package com.chrishsu.taiwanDivineCha.repository;

import com.chrishsu.taiwanDivineCha.model.Order;
import com.chrishsu.taiwanDivineCha.model.OrderStatusHistory;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;

@Repository
public interface OrderStatusHistoryRepository extends JpaRepository<OrderStatusHistory, Integer> {

    /** 依時間先後列出 (一併載入執行者，避免 N+1)。 */
    @EntityGraph(attributePaths = "actor")
    List<OrderStatusHistory> findByOrderOrderByHistoryIdAsc(Order order);
}
