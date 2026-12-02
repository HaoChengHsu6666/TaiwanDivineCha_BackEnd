package com.chrishsu.taiwanDivineCha.mail;

import jakarta.mail.MessagingException;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.mail.javamail.JavaMailSenderImpl;
import org.springframework.web.client.RestClient;

import java.net.http.HttpClient;
import java.time.Duration;

/**
 * 依 {@code mail.provider} (MAIL_PROVIDER) 選擇寄信管道：
 * <ul>
 *   <li>{@code smtp} (預設)：Gmail SMTP，發件人 = GMAIL_USERNAME。{@code mail.test-connection}
 *       (MAIL_TEST_CONNECTION，預設 true) 時於啟動檢查 SMTP 連線，帳密錯誤或連不上就啟動失敗。</li>
 *   <li>{@code brevo}：Brevo HTTPS API，需要 BREVO_API_KEY 與已驗證的寄件者 (MAIL_FROM_EMAIL，預設 GMAIL_USERNAME)。
 *       不使用也不檢查 SMTP：GMAIL_* 可留空，MAIL_TEST_CONNECTION=true 也不會在啟動時連 SMTP。</li>
 * </ul>
 * 啟動連線檢查由這裡負責 (而非 Spring Boot 的 spring.mail.test-connection)，才能只在 smtp 模式執行。
 */
@Slf4j
@Configuration
public class MailConfig {

  public static final String DEFAULT_FROM_NAME = "好神茶廠 TaiwanDivineCha";

  static final Duration BREVO_CONNECT_TIMEOUT = Duration.ofSeconds(5);
  static final Duration BREVO_READ_TIMEOUT = Duration.ofSeconds(10);

  @Bean
  public MailTransport mailTransport(@Value("${mail.provider:smtp}") String provider,
                                     @Value("${mail.test-connection:false}") boolean testConnection,
                                     @Value("${spring.mail.username:}") String smtpUsername,
                                     @Value("${mail.brevo.api-key:}") String brevoApiKey,
                                     @Value("${mail.from.email:}") String fromEmail,
                                     @Value("${mail.from.name:}") String fromName,
                                     ObjectProvider<JavaMailSender> javaMailSender,
                                     ObjectProvider<RestClient.Builder> restClientBuilder) {
    MailProvider selected = MailProvider.from(provider);
    log.info("Mail provider: {}", selected.id());
    return switch (selected) {
      case SMTP -> smtp(javaMailSender.getObject(), smtpUsername, testConnection);
      case BREVO -> brevo(restClientBuilder.getIfAvailable(RestClient::builder), brevoApiKey,
          fromEmail.isBlank() ? smtpUsername : fromEmail,
          fromName.isBlank() ? DEFAULT_FROM_NAME : fromName);
    };
  }

  private static MailTransport smtp(JavaMailSender sender, String username, boolean testConnection) {
    SmtpMailTransport transport = new SmtpMailTransport(sender, username);
    if (testConnection && sender instanceof JavaMailSenderImpl impl) {
      try {
        impl.testConnection();
      } catch (MessagingException e) {
        throw new IllegalStateException(
            "Mail server is not available (set MAIL_TEST_CONNECTION=false to skip this startup check)", e);
      }
    }
    return transport;
  }

  private static MailTransport brevo(RestClient.Builder builder, String apiKey, String fromEmail, String fromName) {
    // 明確的逾時：寄驗證信是在註冊 / 忘記密碼請求中同步進行，不能讓請求無限期卡住
    JdkClientHttpRequestFactory requestFactory = new JdkClientHttpRequestFactory(
        HttpClient.newBuilder().connectTimeout(BREVO_CONNECT_TIMEOUT).build());
    requestFactory.setReadTimeout(BREVO_READ_TIMEOUT);
    return new BrevoMailTransport(builder.requestFactory(requestFactory).build(), apiKey, fromEmail, fromName);
  }
}
