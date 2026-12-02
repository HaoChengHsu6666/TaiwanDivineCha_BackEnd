package com.chrishsu.taiwanDivineCha.service.impl;

import com.chrishsu.taiwanDivineCha.mail.MailDeliveryException;
import com.chrishsu.taiwanDivineCha.mail.MailTransport;
import com.chrishsu.taiwanDivineCha.mail.OutgoingEmail;
import com.chrishsu.taiwanDivineCha.service.EmailService;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

/**
 * 信件內容 (主旨與 HTML 範本)。實際投遞交給 {@link MailTransport}：
 * Gmail SMTP (預設) 或 Brevo HTTPS API，由 mail.provider (MAIL_PROVIDER) 決定，見 MailConfig。
 * 投遞失敗的 {@link MailDeliveryException} 訊息不含 email 位址，可安全記錄。
 */
@Slf4j
@Service
public class EmailServiceImpl implements EmailService {

  static final String RESET_PASSWORD_SUBJECT = "好神茶廠：重設您的密碼";
  static final String VERIFICATION_SUBJECT = "好神茶廠：請驗證您的電子郵件地址";

  private final MailTransport transport;

  public EmailServiceImpl(MailTransport transport) {
    this.transport = transport;
  }

  /**
   * 發送重設密碼郵件。
   *
   * @param toEmail 接收者的電子郵件地址
   * @param resetLink 重設密碼連結
   */
  @Override
  public void sendResetPasswordEmail(String toEmail, String resetLink) {
    String htmlContent = "<html><body>"
            + "<p>您好，</p>"
            + "<p>您最近請求重設好神茶廠的密碼。請點擊以下連結來完成重設：</p>"
            + "<p><a href=\"" + resetLink + "\">點擊此處重設密碼</a></p>" // 可點擊連結
            + "<p>如果這不是您發出的請求，請忽略此郵件。</p>"
            + "<p>此連結將在 10 分鐘後失效。</p>" // 建議與後端 Token 有效期一致
            + "<p>好神茶廠 客服團隊</p>"
            + "</body></html>";
    try {
      transport.send(new OutgoingEmail(toEmail, RESET_PASSWORD_SUBJECT, htmlContent));
    } catch (MailDeliveryException e) {
      log.error("Failed to send password reset email via {}: {}", transport.provider().id(), e.getMessage());
      throw new RuntimeException("無法發送重設密碼郵件", e);
    }
  }

  @Override
  public void sendHtmlEmail(String toEmail, String subject, String htmlBody) {
    try {
      transport.send(new OutgoingEmail(toEmail, subject, htmlBody));
    } catch (MailDeliveryException e) {
      // 不在這裡記錄，由呼叫端決定 (MailDeliveryException 的訊息不含 email，呼叫端可安全記錄)
      throw new IllegalStateException("Failed to send email", e);
    }
  }

  /**
   * 發送電子郵件驗證郵件。
   * 告知註冊者點擊連結並認證後，將被引導設定密碼。
   *
   * @param to 接收者的電子郵件地址
   * @param verificationLink 電子郵件驗證連結
   */
  @Override
  public void sendEmailVerificationAndSetPasswordEmail(String to, String verificationLink) {
    String htmlContent = "<html><body>"
            + "<p>您好，</p>"
            + "<p>感謝您註冊好神茶廠！</p>"
            + "<p>為了完成您的帳戶註冊，請點擊以下連結驗證您的電子郵件地址：</p>"
            + "<p><a href=\"" + verificationLink + "\">驗證我的電子郵件並設定密碼</a></p>" // 可點擊連結，包含提示
            + "<p>點擊此連結並成功驗證後，您將被引導完成您的帳戶設定，包括設定您的密碼。</p>"
            + "<p>此驗證連結將於 24 小時後過期。</p>"
            + "<p>如果這不是您發出的請求，請忽略此郵件。</p>"
            + "<p>好神茶廠 客服團隊</p>"
            + "</body></html>";
    try {
      transport.send(new OutgoingEmail(to, VERIFICATION_SUBJECT, htmlContent));
    } catch (MailDeliveryException e) {
      log.error("Failed to send verification email via {}: {}", transport.provider().id(), e.getMessage());
      throw new RuntimeException("無法發送電子郵件驗證郵件", e);
    }
  }
}
