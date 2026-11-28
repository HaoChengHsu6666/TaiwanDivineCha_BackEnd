package com.chrishsu.taiwanDivineCha.config;

import com.chrishsu.taiwanDivineCha.constant.OrderStatus;
import com.chrishsu.taiwanDivineCha.constant.PaymentMethod;
import com.chrishsu.taiwanDivineCha.model.Order;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.time.LocalDateTime;

/**
 * 訂單付款期限設定。顯示給顧客的付款期限與逾期排程 (OrderExpiryService) 共用同一個天數，兩者才會一致。
 * 只有 ATM 轉帳會逾期；超商取貨是取貨時付款，不會被自動取消。
 */
@Component
public class OrderPolicy {

    public static final String EXPIRED_CANCEL_REASON = "逾期未付款，系統自動取消。";

    private final int unpaidExpiryDays;

    public OrderPolicy(@Value("${app.orders.unpaid-expiry-days:3}") int unpaidExpiryDays) {
        if (unpaidExpiryDays < 1) {
            throw new IllegalArgumentException("app.orders.unpaid-expiry-days must be at least 1");
        }
        this.unpaidExpiryDays = unpaidExpiryDays;
    }

    public int getUnpaidExpiryDays() {
        return unpaidExpiryDays;
    }

    /** 待付款的 ATM 訂單才有付款期限 (下單時間 + N 天)，其餘回傳 null。 */
    public LocalDateTime paymentDeadline(Order order) {
        if (order.getPaymentMethod() != PaymentMethod.ATM_TRANSFER
                || order.getStatus() != OrderStatus.PENDING_PAYMENT
                || order.getCreatedDate() == null) {
            return null;
        }
        return order.getCreatedDate().plusDays(unpaidExpiryDays);
    }

    /** 早於此時間建立且仍未付款的 ATM 訂單即為逾期。 */
    public LocalDateTime expiryCutoff(LocalDateTime now) {
        return now.minusDays(unpaidExpiryDays);
    }
}
