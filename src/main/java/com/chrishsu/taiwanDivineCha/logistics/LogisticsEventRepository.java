package com.chrishsu.taiwanDivineCha.logistics;

import com.chrishsu.taiwanDivineCha.model.Order;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface LogisticsEventRepository extends JpaRepository<LogisticsEvent, Long> {

    boolean existsByProviderAndLogisticsIdAndRtnCode(String provider, String logisticsId, String rtnCode);

    List<LogisticsEvent> findByOrderOrderByIdAsc(Order order);
}
