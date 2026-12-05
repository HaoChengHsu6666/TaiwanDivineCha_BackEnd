package com.chrishsu.taiwanDivineCha.dto.admin;

import com.chrishsu.taiwanDivineCha.constant.OrderAction;
import com.chrishsu.taiwanDivineCha.dto.OrderDto;
import lombok.Data;

import java.util.List;

/** 後台訂單詳情：訂單內容 + 會員 + 異動紀錄 + 目前可執行的操作。 */
@Data
public class AdminOrderDetailDto {
    private OrderDto order;
    private Integer memberId;
    private String memberEmail;
    private String memberName;
    private List<OrderStatusHistoryDto> history;
    /** 依 util/OrderTransitions 計算；前端只顯示這些操作的按鈕。 */
    private List<OrderAction> allowedActions;
    /** 線上付款紀錄 (信用卡)。 */
    private List<com.chrishsu.taiwanDivineCha.payment.PaymentTransactionDto> payments;
    /** 物流狀態通知 (超商)。 */
    private List<LogisticsEventDto> logisticsEvents;

    public record LogisticsEventDto(String eventType, String eventLabel, String rtnCode, String rtnMsg,
                                    java.time.LocalDateTime receivedAt) {
    }
}
