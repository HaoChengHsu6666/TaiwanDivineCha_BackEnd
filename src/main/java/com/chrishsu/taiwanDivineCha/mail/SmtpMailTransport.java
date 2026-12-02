package com.chrishsu.taiwanDivineCha.mail;

import jakarta.mail.MessagingException;
import jakarta.mail.internet.MimeMessage;
import org.springframework.mail.MailException;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.mail.javamail.MimeMessageHelper;

/**
 * Gmail SMTP (預設管道)：與改版前的寄信方式完全相同，發件人 = SMTP 登入帳號 (GMAIL_USERNAME)。
 */
public class SmtpMailTransport implements MailTransport {

  private final JavaMailSender mailSender;
  private final String senderEmail;

  public SmtpMailTransport(JavaMailSender mailSender, String senderEmail) {
    if (senderEmail == null || senderEmail.isBlank()) {
      throw new IllegalStateException(
          "MAIL_PROVIDER=smtp requires GMAIL_USERNAME (spring.mail.username) as the sender address");
    }
    this.mailSender = mailSender;
    this.senderEmail = senderEmail.trim();
  }

  @Override
  public void send(OutgoingEmail email) {
    try {
      MimeMessage message = mailSender.createMimeMessage();
      // true 表示啟用 multipart (允許 HTML)，"UTF-8" 設定字符集
      MimeMessageHelper helper = new MimeMessageHelper(message, true, "UTF-8");
      helper.setFrom(senderEmail);
      helper.setTo(email.to());
      helper.setSubject(email.subject());
      helper.setText(email.html(), true); // true 表示內容是 HTML
      mailSender.send(message);
    } catch (MessagingException | MailException e) {
      // 只保留例外類型：SMTP 錯誤訊息 (例如 550 <address> rejected) 常含收件者位址
      throw new MailDeliveryException("SMTP delivery failed (" + MailDeliveryException.typeChain(e) + ")");
    }
  }

  @Override
  public MailProvider provider() {
    return MailProvider.SMTP;
  }
}
