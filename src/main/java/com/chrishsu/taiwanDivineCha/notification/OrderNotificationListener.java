package com.chrishsu.taiwanDivineCha.notification;

import com.chrishsu.taiwanDivineCha.service.EmailService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

/**
 * 寄送訂單通知信：
 * - AFTER_COMMIT：只有訂單交易成功提交才寄 (庫存不足等回滾不會寄出)；
 * - @Async：在背景執行緒寄送，SMTP 變慢或失敗不影響 API 回應，也不會回滾已提交的資料；
 * - 失敗只記錄訂單編號、事件與例外類型 (SMTP 錯誤訊息常含收件者 email，不可原樣記錄)。
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class OrderNotificationListener {

    private final OrderEmailComposer composer;
    private final EmailService emailService;

    @Async
    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void onOrderEvent(OrderNotificationEvent event) {
        OrderMailSnapshot order = event.order();
        if (order.toEmail() == null || order.toEmail().isBlank()) {
            log.warn("Order {} {} email skipped: member has no email", order.orderNumber(), event.type());
            return;
        }
        try {
            OrderEmailComposer.OrderEmail email = composer.compose(event.type(), order);
            emailService.sendHtmlEmail(order.toEmail(), email.subject(), email.html());
            log.info("Order {} {} email sent", order.orderNumber(), event.type());
        } catch (RuntimeException e) {
            log.warn("Order {} {} email failed ({})", order.orderNumber(), event.type(), e.getClass().getSimpleName());
        }
    }
}
