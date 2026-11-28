package com.chrishsu.taiwanDivineCha.repository;

import com.chrishsu.taiwanDivineCha.constant.OrderStatus;
import com.chrishsu.taiwanDivineCha.constant.PaymentMethod;
import com.chrishsu.taiwanDivineCha.model.Order;
import com.chrishsu.taiwanDivineCha.model.User;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

@Repository
public interface OrderRepository extends JpaRepository<Order, Integer>, JpaSpecificationExecutor<Order> {

    /** 只查得到自己的訂單；別人的訂單編號一律視為不存在。 */
    Optional<Order> findByOrderNumberAndUser(String orderNumber, User user);

    Optional<Order> findByOrderNumber(String orderNumber);

    boolean existsByOrderNumber(String orderNumber);

    /** 我的訂單：新到舊，一併載入明細。 */
    @EntityGraph(attributePaths = "items")
    List<Order> findByUserOrderByCreatedDateDescOrderIdDesc(User user);

    /**
     * 狀態變更用：鎖住訂單列 (SELECT ... FOR UPDATE)。
     * 後台重複點擊、或後台與逾期排程同時處理同一筆時，後到的會看到新狀態而被擋下，避免重複回補庫存。
     */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select o from Order o where o.orderNumber = :orderNumber")
    Optional<Order> findByOrderNumberForUpdate(@Param("orderNumber") String orderNumber);

    /** 逾期未付款的候選訂單 (只取編號，逐筆在各自的交易中取消)。 */
    @Query("select o.orderNumber from Order o where o.status = :status and o.paymentMethod = :paymentMethod "
            + "and o.createdDate < :cutoff order by o.createdDate")
    List<String> findOrderNumbersCreatedBefore(@Param("status") OrderStatus status,
                                               @Param("paymentMethod") PaymentMethod paymentMethod,
                                               @Param("cutoff") LocalDateTime cutoff);
}
