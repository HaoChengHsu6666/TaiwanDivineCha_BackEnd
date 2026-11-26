package com.chrishsu.taiwanDivineCha.repository;

import com.chrishsu.taiwanDivineCha.model.Order;
import com.chrishsu.taiwanDivineCha.model.User;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.Optional;

@Repository
public interface OrderRepository extends JpaRepository<Order, Integer> {

    /** 只查得到自己的訂單；別人的訂單編號一律視為不存在。 */
    Optional<Order> findByOrderNumberAndUser(String orderNumber, User user);

    boolean existsByOrderNumber(String orderNumber);
}
