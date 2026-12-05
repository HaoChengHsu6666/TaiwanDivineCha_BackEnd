package com.chrishsu.taiwanDivineCha.payment;

import java.time.LocalDateTime;

/** 後台訂單詳情的付款紀錄。 */
public record PaymentTransactionDto(String provider, String merchantTradeNo, String tradeNo, int amount,
                                    PaymentStatus status, String statusLabel, String paymentType, boolean simulated,
                                    LocalDateTime createdDate, LocalDateTime paidAt, LocalDateTime refundedAt) {

    public static PaymentTransactionDto of(PaymentTransaction tx) {
        return new PaymentTransactionDto(tx.getProvider(), tx.getMerchantTradeNo(), tx.getTradeNo(), tx.getAmount(),
                tx.getStatus(), tx.getStatus().getLabel(), tx.getPaymentType(), Boolean.TRUE.equals(tx.getSimulated()),
                tx.getCreatedDate(), tx.getPaidAt(), tx.getRefundedAt());
    }
}
