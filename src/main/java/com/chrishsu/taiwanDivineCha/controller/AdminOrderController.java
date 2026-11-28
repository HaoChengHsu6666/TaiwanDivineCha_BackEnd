package com.chrishsu.taiwanDivineCha.controller;

import com.chrishsu.taiwanDivineCha.constant.DeliveryMethod;
import com.chrishsu.taiwanDivineCha.constant.OrderStatus;
import com.chrishsu.taiwanDivineCha.dto.PageResponse;
import com.chrishsu.taiwanDivineCha.dto.admin.AdminOrderDetailDto;
import com.chrishsu.taiwanDivineCha.dto.admin.AdminOrderSummaryDto;
import com.chrishsu.taiwanDivineCha.dto.admin.OrderActionRequest;
import com.chrishsu.taiwanDivineCha.model.User;
import com.chrishsu.taiwanDivineCha.service.AdminOrderService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDate;

/**
 * 後台訂單管理 API。/api/admin/** 僅限 ROLE_ADMIN (SecurityConfig)；未登入 401、一般會員 403。
 * 錯誤回應由 OrderApiExceptionHandler 統一轉成 {message}。
 */
@RestController
@RequestMapping("/api/admin/orders")
@RequiredArgsConstructor
public class AdminOrderController {

    private final AdminOrderService adminOrderService;

    /** 例：GET /api/admin/orders?status=PENDING_PAYMENT&q=0912&from=2026-11-01&to=2026-11-30&page=0&size=20 */
    @GetMapping
    public PageResponse<AdminOrderSummaryDto> search(
            @RequestParam(required = false) OrderStatus status,
            @RequestParam(required = false) DeliveryMethod deliveryMethod,
            @RequestParam(name = "q", required = false) String keyword,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        return adminOrderService.search(status, deliveryMethod, keyword, from, to, page, size);
    }

    @GetMapping("/{orderNumber}")
    public AdminOrderDetailDto getDetail(@PathVariable String orderNumber) {
        return adminOrderService.getDetail(orderNumber);
    }

    /** 狀態操作：MARK_PAID / SHIP (需 trackingNumber) / COMPLETE / CANCEL (需 note 作為取消原因)。 */
    @PostMapping("/{orderNumber}/actions")
    public AdminOrderDetailDto applyAction(@AuthenticationPrincipal User admin,
                                           @PathVariable String orderNumber,
                                           @Valid @RequestBody OrderActionRequest request) {
        return adminOrderService.applyAction(orderNumber, request, admin);
    }
}
