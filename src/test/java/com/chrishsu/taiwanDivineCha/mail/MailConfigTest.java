package com.chrishsu.taiwanDivineCha.mail;

import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.mail.javamail.JavaMailSenderImpl;

import java.io.IOException;
import java.net.ServerSocket;
import java.util.Properties;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;

/**
 * mail.provider 的選擇與啟動安全性 (只載入 MailConfig，不啟動整個應用程式)。
 * 「沒人在聽的 SMTP」只要被連線就會讓啟動失敗，用來證明 brevo 模式完全不碰 SMTP。
 */
class MailConfigTest {

    private final ApplicationContextRunner runner = new ApplicationContextRunner()
            .withUserConfiguration(MailConfig.class);

    private static JavaMailSenderImpl unreachableSmtp() {
        int closedPort;
        try (ServerSocket socket = new ServerSocket(0)) {
            closedPort = socket.getLocalPort();
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
        JavaMailSenderImpl sender = new JavaMailSenderImpl();
        sender.setHost("127.0.0.1");
        sender.setPort(closedPort);
        Properties props = new Properties();
        props.put("mail.smtp.connectiontimeout", "3000");
        props.put("mail.smtp.timeout", "3000");
        sender.setJavaMailProperties(props);
        return sender;
    }

    @Test
    void defaultsToSmtpWithTheGmailAccountAsSender() {
        runner.withBean(JavaMailSender.class, () -> mock(JavaMailSender.class))
                .withPropertyValues("spring.mail.username=shop@example.com")
                .run(context -> assertThat(context).hasNotFailed()
                        .getBean(MailTransport.class).isInstanceOf(SmtpMailTransport.class));
    }

    @Test
    void smtpStillChecksTheConnectionAtStartupWhenEnabled() {
        runner.withBean(JavaMailSenderImpl.class, MailConfigTest::unreachableSmtp)
                .withPropertyValues("mail.provider=smtp", "mail.test-connection=true",
                        "spring.mail.username=shop@example.com")
                .run(context -> {
                    assertThat(context).hasFailed();
                    assertThat(context.getStartupFailure()).hasStackTraceContaining("Mail server is not available");
                });
    }

    @Test
    void smtpSkipsTheCheckWhenDisabled() {
        runner.withBean(JavaMailSenderImpl.class, MailConfigTest::unreachableSmtp)
                .withPropertyValues("mail.test-connection=false", "spring.mail.username=shop@example.com")
                .run(context -> assertThat(context).hasNotFailed());
    }

    @Test
    void brevoStartsWithBlankGmailCredentialsAndTestConnectionLeftOn() {
        runner.withBean(JavaMailSenderImpl.class, MailConfigTest::unreachableSmtp)
                .withPropertyValues("mail.provider=BREVO", "mail.test-connection=true",
                        "spring.mail.username=", "spring.mail.password=",
                        "mail.brevo.api-key=xkeysib-test", "mail.from.email=shop@example.com",
                        "mail.from.name=Tea Shop")
                .run(context -> {
                    assertThat(context).hasNotFailed();
                    MailTransport transport = context.getBean(MailTransport.class);
                    assertThat(transport).isInstanceOf(BrevoMailTransport.class);
                    assertThat(((BrevoMailTransport) transport).sender())
                            .isEqualTo(new BrevoMailTransport.Party("Tea Shop", "shop@example.com"));
                });
    }

    @Test
    void brevoSenderDefaultsToTheGmailAccountAndTheShopName() {
        runner.withPropertyValues("mail.provider=brevo", "mail.brevo.api-key=xkeysib-test",
                        "spring.mail.username=shop@example.com", "mail.from.email=", "mail.from.name=")
                .run(context -> assertThat(((BrevoMailTransport) context.getBean(MailTransport.class)).sender())
                        .isEqualTo(new BrevoMailTransport.Party(MailConfig.DEFAULT_FROM_NAME, "shop@example.com")));
    }

    @Test
    void brevoWithoutAnApiKeyFailsFast() {
        runner.withPropertyValues("mail.provider=brevo", "mail.from.email=shop@example.com")
                .run(context -> {
                    assertThat(context).hasFailed();
                    assertThat(context.getStartupFailure()).hasStackTraceContaining("requires BREVO_API_KEY");
                });
    }

    @Test
    void brevoWithoutAnySenderFailsFast() {
        runner.withPropertyValues("mail.provider=brevo", "mail.brevo.api-key=xkeysib-test", "spring.mail.username=")
                .run(context -> {
                    assertThat(context).hasFailed();
                    assertThat(context.getStartupFailure()).hasStackTraceContaining("requires MAIL_FROM_EMAIL");
                });
    }

    @Test
    void unknownProviderFailsFast() {
        runner.withPropertyValues("mail.provider=sendgrid")
                .run(context -> {
                    assertThat(context).hasFailed();
                    assertThat(context.getStartupFailure())
                            .hasStackTraceContaining("Unsupported mail.provider 'sendgrid'")
                            .hasStackTraceContaining("smtp, brevo");
                });
    }
}
