package com.chrishsu.taiwanDivineCha.payment;

import com.chrishsu.taiwanDivineCha.model.Order;
import com.chrishsu.taiwanDivineCha.payment.ecpay.EcpayProperties;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;

/**
 * 退款：已付款訂單被取消 (OrderStatusService → REFUNDED)，或付款通知晚於訂單取消時呼叫。
 * 模擬金流直接標記為已退款；stage / production 尚未串接綠界退刷 API → 標記「待退款」並記 WARN，
 * 由店家至綠界廠商後台退刷 (串接 DoAction 屬於後續工作)。ATM 轉帳沒有交易紀錄，由店家匯回。
 */
@Slf4j
@Service
@RequiredArgsConstructor
@Transactional(propagation = Propagation.MANDATORY)
public class PaymentRefundService {

    private final PaymentTransactionRepository transactionRepository;
    private final EcpayProperties ecpay;

    /** 把訂單所有已付款的線上交易退款。 */
    public void refundOrder(Order order) {
        transactionRepository.findByOrderOrderByIdAsc(order).stream()
                .filter(tx -> tx.getStatus() == PaymentStatus.PAID)
                .forEach(this::refund);
    }

    public void refund(PaymentTransaction tx) {
        if (ecpay.getMode() == EcpayProperties.Mode.MOCK) {
            tx.setStatus(PaymentStatus.REFUNDED);
            tx.setRefundedAt(LocalDateTime.now());
            log.info("Payment {} refunded (mock gateway)", tx.getMerchantTradeNo());
        } else {
            tx.setStatus(PaymentStatus.REFUND_PENDING);
            log.warn("Payment {} needs a manual refund in the ECPay merchant console", tx.getMerchantTradeNo());
        }
        transactionRepository.save(tx);
    }
}
