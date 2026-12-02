package com.chrishsu.taiwanDivineCha.mail;

import java.util.ArrayList;
import java.util.List;

/**
 * 寄信失敗。訊息只含寄信管道、HTTP 狀態或例外類型，以及已遮蔽 email 位址的錯誤說明，因此可以安全寫進 log。
 * 刻意<b>不</b>串接原始例外：SMTP 例外與 HTTP 錯誤回應的訊息常含收件者位址，
 * 一旦被 Spring 的錯誤處理連同 cause 印出 stack trace 就會外洩。
 */
public class MailDeliveryException extends RuntimeException {

  private static final int MAX_CHAIN_DEPTH = 5;

  public MailDeliveryException(String message) {
    super(message);
  }

  /** 例外鏈上各層的類型名稱 (不含訊息)，例如 {@code MailSendException <- SocketTimeoutException}。 */
  static String typeChain(Throwable error) {
    List<String> names = new ArrayList<>();
    for (Throwable t = error; t != null && names.size() < MAX_CHAIN_DEPTH; t = t.getCause()) {
      names.add(t.getClass().getSimpleName());
      if (t.getCause() == t) {
        break;
      }
    }
    return String.join(" <- ", names);
  }
}
