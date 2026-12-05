package com.chrishsu.taiwanDivineCha.payment;

import com.chrishsu.taiwanDivineCha.model.Order;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;

public interface PaymentTransactionRepository extends JpaRepository<PaymentTransaction, Long> {

    /** 付款通知處理時鎖住該筆交易：同一通知同時重送時，後到的看到已處理的狀態。 */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @EntityGraph(attributePaths = "order")
    @Query("select t from PaymentTransaction t where t.provider = :provider and t.merchantTradeNo = :merchantTradeNo")
    Optional<PaymentTransaction> findForUpdate(@Param("provider") String provider,
                                               @Param("merchantTradeNo") String merchantTradeNo);

    Optional<PaymentTransaction> findByProviderAndMerchantTradeNo(String provider, String merchantTradeNo);

    /** 只取訂單編號 (不載入實體，避免在鎖定前把訂單放進持久化內容)。 */
    @Query("select t.order.orderNumber from PaymentTransaction t "
            + "where t.provider = :provider and t.merchantTradeNo = :merchantTradeNo")
    Optional<String> findOrderNumber(@Param("provider") String provider,
                                     @Param("merchantTradeNo") String merchantTradeNo);

    List<PaymentTransaction> findByOrderOrderByIdAsc(Order order);

    long countByOrder(Order order);
}
