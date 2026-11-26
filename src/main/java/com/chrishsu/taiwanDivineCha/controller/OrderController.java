package com.chrishsu.taiwanDivineCha.controller;

import com.chrishsu.taiwanDivineCha.dto.CreateOrderRequest;
import com.chrishsu.taiwanDivineCha.dto.OrderDto;
import com.chrishsu.taiwanDivineCha.model.User;
import com.chrishsu.taiwanDivineCha.service.OrderService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.validation.FieldError;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

import java.net.URI;
import java.util.HashMap;
import java.util.Map;

/**
 * 訂單 API (需登入)。錯誤回應一律為 {message} 中文訊息 (驗證錯誤另含 errors 各欄位訊息)，前端直接顯示 message。
 * 不可記錄整個請求 / 訂單：內含收件人個資。
 */
@Slf4j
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

    /** 查詢自己的訂單 (訂單完成頁使用)；別人的訂單回 404。 */
    @GetMapping("/{orderNumber}")
    public OrderDto getOrder(@AuthenticationPrincipal User user, @PathVariable String orderNumber) {
        return orderService.getOrder(user, orderNumber);
    }

    @ExceptionHandler(MethodArgumentNotValidException.class)
    public ResponseEntity<Map<String, Object>> handleValidation(MethodArgumentNotValidException ex) {
        Map<String, String> errors = new HashMap<>();
        for (FieldError error : ex.getBindingResult().getFieldErrors()) {
            errors.putIfAbsent(error.getField(), error.getDefaultMessage());
        }
        log.debug("Order validation errors on fields {}", errors.keySet()); // 只記欄位名
        String message = ex.getBindingResult().getAllErrors().isEmpty()
                ? "訂單資料格式不正確。"
                : ex.getBindingResult().getAllErrors().get(0).getDefaultMessage();
        return ResponseEntity.badRequest().body(Map.of("message", message, "errors", errors));
    }

    /** JSON 格式錯誤或列舉值不認得 (例如寄貨方式不是 HOME_DELIVERY / STORE_PICKUP)。 */
    @ExceptionHandler(HttpMessageNotReadableException.class)
    public ResponseEntity<Map<String, String>> handleUnreadable(HttpMessageNotReadableException ex) {
        return ResponseEntity.badRequest().body(Map.of("message", "訂單資料格式不正確，請重新整理頁面後再試。"));
    }

    @ExceptionHandler(ResponseStatusException.class)
    public ResponseEntity<Map<String, String>> handleStatus(ResponseStatusException ex) {
        String message = ex.getReason() != null ? ex.getReason() : "訂單處理失敗，請稍後再試。";
        return ResponseEntity.status(ex.getStatusCode()).body(Map.of("message", message));
    }
}
