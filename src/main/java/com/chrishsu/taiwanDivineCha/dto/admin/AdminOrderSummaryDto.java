package com.chrishsu.taiwanDivineCha.dto.admin;

import com.chrishsu.taiwanDivineCha.constant.DeliveryMethod;
import com.chrishsu.taiwanDivineCha.constant.OrderStatus;
import com.chrishsu.taiwanDivineCha.constant.PaymentMethod;
import lombok.Data;

import java.time.LocalDateTime;

/** 後台訂單列表的一列。 */
@Data
public class AdminOrderSummaryDto {
    private String orderNumber;
    private LocalDateTime createdDate;
    private OrderStatus status;
    private DeliveryMethod deliveryMethod;
    private PaymentMethod paymentMethod;
    private String recipientName;
    private String recipientPhone;
    private Integer totalAmount;
    /** ATM 對帳用。 */
    private String atmAccountLast5;
    private LocalDateTime paymentDeadline;
    private String trackingNumber;
}
