package com.chrishsu.taiwanDivineCha.service;

import com.chrishsu.taiwanDivineCha.constant.DeliveryMethod;
import com.chrishsu.taiwanDivineCha.constant.OrderStatus;
import com.chrishsu.taiwanDivineCha.dto.PageResponse;
import com.chrishsu.taiwanDivineCha.dto.admin.AdminOrderDetailDto;
import com.chrishsu.taiwanDivineCha.dto.admin.AdminOrderSummaryDto;
import com.chrishsu.taiwanDivineCha.dto.admin.OrderActionRequest;
import com.chrishsu.taiwanDivineCha.model.User;

import java.time.LocalDate;

/** 後台訂單管理 (僅 ADMIN；權限由 SecurityConfig 的 /api/admin/** 規則控管)。 */
public interface AdminOrderService {

    /**
     * 訂單列表 (新到舊)。所有條件皆可省略。
     *
     * @param keyword 比對訂單編號、收件人姓名或手機 (部分符合)
     * @param from    下單日期起 (含)
     * @param to      下單日期迄 (含)
     */
    PageResponse<AdminOrderSummaryDto> search(OrderStatus status, DeliveryMethod deliveryMethod, String keyword,
                                              LocalDate from, LocalDate to, int page, int size);

    AdminOrderDetailDto getDetail(String orderNumber);

    /** 執行狀態操作並回傳更新後的詳情。 */
    AdminOrderDetailDto applyAction(String orderNumber, OrderActionRequest request, User admin);
}
