package com.chrishsu.taiwanDivineCha.notification;

import com.chrishsu.taiwanDivineCha.mail.MailDeliveryException;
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
 * - 失敗只記錄訂單編號、事件與例外類型 (SMTP 錯誤訊息常含收件者 email，不可原樣記錄)；
 *   MailDeliveryException 例外 (訊息已去除 email) 則記錄其訊息，例如 Brevo 的 HTTP 狀態與錯誤碼。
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
            log.warn("Order {} {} email failed ({})", order.orderNumber(), event.type(), describe(e));
        }
    }

    /**
     * MailDeliveryException 的訊息已去除 email 位址 (寄信管道、HTTP 狀態、Brevo 錯誤碼)，可以記錄以利排查；
     * 其他例外的訊息可能含收件者位址，只記錄類型。
     */
    static String describe(Throwable error) {
        for (Throwable t = error; t != null; t = t.getCause() == t ? null : t.getCause()) {
            if (t instanceof MailDeliveryException delivery) {
                return delivery.getMessage();
            }
        }
        return error.getClass().getSimpleName();
    }
}
