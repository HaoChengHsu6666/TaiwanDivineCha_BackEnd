package com.chrishsu.taiwanDivineCha.service;

import com.chrishsu.taiwanDivineCha.dto.CreateOrderRequest;
import com.chrishsu.taiwanDivineCha.dto.OrderDto;
import com.chrishsu.taiwanDivineCha.model.User;

import java.util.List;

/** 顧客端訂單 (狀態變更在 OrderStatusService，後台查詢在 AdminOrderService)。 */
public interface OrderService {

    /** 以使用者目前的購物車建立訂單：扣庫存、清空購物車。錯誤以 ResponseStatusException (中文 reason) 拋出。 */
    OrderDto createOrder(User user, CreateOrderRequest request);

    /** 查詢自己的訂單；不存在或不屬於該使用者時拋 404。 */
    OrderDto getOrder(User user, String orderNumber);

    /** 我的訂單 (新到舊)。 */
    List<OrderDto> getMyOrders(User user);
}
