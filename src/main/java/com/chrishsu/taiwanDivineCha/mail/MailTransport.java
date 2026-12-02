package com.chrishsu.taiwanDivineCha.mail;

/**
 * 實際把信送出去的管道 (Gmail SMTP 或 Brevo HTTPS API)。信件內容 (主旨、HTML 範本) 由
 * {@link com.chrishsu.taiwanDivineCha.service.EmailService} 決定，這裡只負責投遞。
 */
public interface MailTransport {

  /**
   * 寄出一封 HTML 信 (同步)。失敗時拋出 {@link MailDeliveryException}，其訊息不含任何 email 位址；
   * 實作本身不記錄 log，由呼叫端決定。
   */
  void send(OutgoingEmail email);

  MailProvider provider();
}
