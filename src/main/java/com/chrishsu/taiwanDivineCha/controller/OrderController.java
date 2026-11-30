package com.chrishsu.taiwanDivineCha.controller;

import com.chrishsu.taiwanDivineCha.dto.CancelOrderRequest;
import com.chrishsu.taiwanDivineCha.dto.CreateOrderRequest;
import com.chrishsu.taiwanDivineCha.dto.OrderDto;
import com.chrishsu.taiwanDivineCha.model.User;
import com.chrishsu.taiwanDivineCha.service.OrderService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.net.URI;
import java.util.List;

/**
 * 顧客端訂單 API (需登入)。錯誤回應由 OrderApiExceptionHandler 統一轉成 {message} 中文訊息。
 * 不可記錄整個請求 / 訂單：內含收件人個資。
 */
@RestController
@RequestMapping("/api/orders")
@RequiredArgsConstructor
public class OrderController {

    private final OrderService orderService;

    /** 以目前購物車建立訂單 → 201 + 訂單內容。 */
    @PostMapping
    public ResponseEntity<OrderDto> createOrder(@AuthenticationPrincipal User user,
                                                @Valid @RequestBody CreateOrderRequest request) {
        OrderDto order = orderService.createOrder(user, request);
        return ResponseEntity.created(URI.create("/api/orders/" + order.getOrderNumber())).body(order);
    }

    /** 我的訂單 (新到舊，含明細)。 */
    @GetMapping
    public List<OrderDto> getMyOrders(@AuthenticationPrincipal User user) {
        return orderService.getMyOrders(user);
    }

    /**
     * 顧客自行取消待付款訂單 → 200 + 更新後的訂單。
     * 別人的 / 不存在 → 404；不是待付款 (已付款、已出貨、已完成、已取消) → 409。
     */
    @PostMapping("/{orderNumber}/cancel")
    public OrderDto cancelMyOrder(@AuthenticationPrincipal User user, @PathVariable String orderNumber,
                                  @Valid @RequestBody(required = false) CancelOrderRequest request) {
        return orderService.cancelMyOrder(user, orderNumber, request != null ? request.getReason() : null);
    }

    /** 查詢自己的訂單 (訂單完成頁使用)；別人的訂單回 404。 */
    @GetMapping("/{orderNumber}")
    public OrderDto getOrder(@AuthenticationPrincipal User user, @PathVariable String orderNumber) {
        return orderService.getOrder(user, orderNumber);
    }
}
