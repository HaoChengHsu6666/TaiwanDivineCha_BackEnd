package com.chrishsu.taiwanDivineCha.mail;

import com.chrishsu.taiwanDivineCha.service.impl.EmailServiceImpl;
import jakarta.mail.Address;
import jakarta.mail.AuthenticationFailedException;
import jakarta.mail.Message;
import jakarta.mail.Multipart;
import jakarta.mail.Part;
import jakarta.mail.Session;
import jakarta.mail.internet.MimeMessage;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.mail.MailAuthenticationException;
import org.springframework.mail.MailSendException;
import org.springframework.mail.javamail.JavaMailSender;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * mail.provider=smtp (預設)：EmailServiceImpl 仍交給 JavaMailSender 寄出，發件人 = SMTP 帳號，範本不變；
 * SMTP 錯誤 (訊息常含收件者位址) 轉成不含位址的 MailDeliveryException。
 */
@ExtendWith(OutputCaptureExtension.class)
class SmtpMailTransportTest {

    private static final String SENDER = "shop@example.com";
    private static final String CUSTOMER = "boss@example.com";
    private static final String LINK = "http://localhost:4200/auth/reset-password/abc-123";

    private final JavaMailSender mailSender = mock(JavaMailSender.class);
    private final EmailServiceImpl emailService = new EmailServiceImpl(new SmtpMailTransport(mailSender, SENDER));

    @BeforeEach
    void setUp() {
        when(mailSender.createMimeMessage()).thenAnswer(invocation -> new MimeMessage((Session) null));
    }

    private MimeMessage sentMessage() {
        ArgumentCaptor<MimeMessage> captor = ArgumentCaptor.forClass(MimeMessage.class);
        verify(mailSender).send(captor.capture());
        return captor.getValue();
    }

    /** multipart 內所有文字內容 (MimeMessageHelper 會把 HTML 包在 mixed → related 裡)。 */
    private static String textOf(Part part) throws Exception {
        Object content = part.getContent();
        if (content instanceof String text) {
            return text;
        }
        StringBuilder all = new StringBuilder();
        if (content instanceof Multipart multipart) {
            for (int i = 0; i < multipart.getCount(); i++) {
                all.append(textOf(multipart.getBodyPart(i)));
            }
        }
        return all.toString();
    }

    @Test
    void htmlEmailIsHandedToJavaMailSender() throws Exception {
        emailService.sendHtmlEmail(CUSTOMER, "訂單 20261203123456 已成立", "<p>感謝您的訂購</p>");

        MimeMessage message = sentMessage();
        assertThat(message.getFrom()).extracting(Address::toString).containsExactly(SENDER);
        assertThat(message.getRecipients(Message.RecipientType.TO)).extracting(Address::toString).containsExactly(CUSTOMER);
        assertThat(message.getSubject()).isEqualTo("訂單 20261203123456 已成立");
        assertThat(textOf(message)).isEqualTo("<p>感謝您的訂購</p>");
    }

    @Test
    void resetPasswordEmailKeepsItsTemplate() throws Exception {
        emailService.sendResetPasswordEmail(CUSTOMER, LINK);

        MimeMessage message = sentMessage();
        assertThat(message.getSubject()).isEqualTo("好神茶廠：重設您的密碼");
        assertThat(textOf(message))
                .contains("<a href=\"" + LINK + "\">點擊此處重設密碼</a>")
                .contains("此連結將在 10 分鐘後失效。");
    }

    @Test
    void smtpRejectionIsReportedWithoutTheAddress(CapturedOutput output) {
        doThrow(new MailSendException("Failed messages: 550 5.1.1 <" + CUSTOMER + ">: Recipient address rejected"))
                .when(mailSender).send(any(MimeMessage.class));

        assertThatThrownBy(() -> emailService.sendEmailVerificationAndSetPasswordEmail(CUSTOMER, LINK))
                .isInstanceOf(RuntimeException.class)
                .hasMessage("無法發送電子郵件驗證郵件")
                .cause()
                .isInstanceOf(MailDeliveryException.class)
                .hasNoCause()
                .hasMessage("SMTP delivery failed (MailSendException)");

        assertThat(output).contains("Failed to send verification email via smtp: SMTP delivery failed (MailSendException)");
        assertThat(output.getAll().toLowerCase()).doesNotContain(CUSTOMER);
    }

    @Test
    void authenticationFailureKeepsOnlyTheExceptionTypes() {
        doThrow(new MailAuthenticationException(new AuthenticationFailedException("535 5.7.8 rejected for " + SENDER)))
                .when(mailSender).send(any(MimeMessage.class));

        assertThatThrownBy(() -> emailService.sendHtmlEmail(CUSTOMER, "主旨", "<p>內容</p>"))
                .isInstanceOf(IllegalStateException.class)
                .hasMessage("Failed to send email")
                .cause()
                .hasMessage("SMTP delivery failed (MailAuthenticationException <- AuthenticationFailedException)");
    }

    @Test
    void blankSenderFailsFast() {
        assertThatThrownBy(() -> new SmtpMailTransport(mailSender, " "))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("GMAIL_USERNAME");
    }
}
