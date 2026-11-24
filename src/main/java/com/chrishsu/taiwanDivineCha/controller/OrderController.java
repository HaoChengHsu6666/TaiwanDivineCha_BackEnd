package com.chrishsu.taiwanDivineCha.controller;

import com.chrishsu.taiwanDivineCha.dto.CreateOrderRequest;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@Slf4j
@RestController
@RequestMapping("/api/orders")
public class OrderController {

    @PostMapping
    public ResponseEntity<String> createOrder(@RequestBody CreateOrderRequest createOrderRequest) {
        // 不可記錄整個請求：內含收件人個資與信用卡號/CVC
        log.info("Received order request: deliveryMethod={}, paymentMethod={}",
                createOrderRequest.getDeliveryMethod(), createOrderRequest.getPaymentMethod());
        // 在這裡處理訂單創建邏輯，例如保存到資料庫
        return ResponseEntity.status(HttpStatus.CREATED).body("Order created successfully!");
    }
}
