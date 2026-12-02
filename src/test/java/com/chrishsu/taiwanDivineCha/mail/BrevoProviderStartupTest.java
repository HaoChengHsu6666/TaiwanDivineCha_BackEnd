package com.chrishsu.taiwanDivineCha.mail;

import com.chrishsu.taiwanDivineCha.service.EmailService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.util.ReflectionTestUtils;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 整個應用程式以 brevo 模式啟動，模擬 Render：沒有 Gmail 帳密、MAIL_TEST_CONNECTION 仍為 true。
 * 測試設定的 SMTP 指向沒人在聽的 localhost:2525，只要啟動時去連 SMTP，context 就會載入失敗。
 */
@SpringBootTest(properties = {
        "mail.provider=brevo",
        "mail.brevo.api-key=xkeysib-test",
        "mail.from.email=shop@example.com",
        "spring.mail.username=",
        "spring.mail.password=",
        "mail.test-connection=true"})
class BrevoProviderStartupTest {

    @Autowired private MailTransport mailTransport;
    @Autowired private EmailService emailService;

    @Test
    void appStartsOnBrevoWithoutGmailCredentialsOrAnSmtpCheck() {
        assertThat(mailTransport).isInstanceOf(BrevoMailTransport.class);
        assertThat(ReflectionTestUtils.getField(emailService, "transport")).isSameAs(mailTransport);
    }
}
