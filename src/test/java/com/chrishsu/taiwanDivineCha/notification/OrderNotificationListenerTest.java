package com.chrishsu.taiwanDivineCha.notification;

import com.chrishsu.taiwanDivineCha.mail.MailDeliveryException;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 訂單通知寄信失敗時記錄的說明：MailDeliveryException (訊息已去除 email) 記錄其訊息，其他例外只記類型。
 */
class OrderNotificationListenerTest {

    @Test
    void deliveryFailuresAreDescribedWithTheirSanitizedMessage() {
        RuntimeException failure = new IllegalStateException("Failed to send email",
                new MailDeliveryException("Brevo API rejected the email: HTTP 401 (code=unauthorized)"));

        assertThat(OrderNotificationListener.describe(failure))
                .isEqualTo("Brevo API rejected the email: HTTP 401 (code=unauthorized)");
    }

    @Test
    void otherFailuresOnlyRevealTheirType() {
        RuntimeException failure = new IllegalStateException("550 5.1.1 <boss@example.com>: Recipient address rejected");

        assertThat(OrderNotificationListener.describe(failure)).isEqualTo("IllegalStateException");
    }
}
