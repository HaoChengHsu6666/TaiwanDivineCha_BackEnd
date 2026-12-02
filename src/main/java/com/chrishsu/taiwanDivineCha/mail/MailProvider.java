package com.chrishsu.taiwanDivineCha.mail;

import java.util.Locale;

/**
 * 寄信管道 ({@code mail.provider} / {@code MAIL_PROVIDER})，由 {@link MailConfig} 選定實作。
 */
public enum MailProvider {

  /** Gmail SMTP (JavaMailSender)：預設，給本機開發用。 */
  SMTP,

  /** Brevo HTTPS API：給封鎖對外 SMTP 連線的主機 (例如 Render 免費方案)。 */
  BREVO;

  /** 不分大小寫；空值 = SMTP；其他值讓啟動失敗並說明可用的值。 */
  public static MailProvider from(String value) {
    if (value == null || value.isBlank()) {
      return SMTP;
    }
    String trimmed = value.trim();
    for (MailProvider provider : values()) {
      if (provider.name().equalsIgnoreCase(trimmed)) {
        return provider;
      }
    }
    throw new IllegalStateException(
        "Unsupported mail.provider '" + trimmed + "' (MAIL_PROVIDER); supported values: smtp, brevo");
  }

  /** 設定值 / log 用的小寫名稱。 */
  public String id() {
    return name().toLowerCase(Locale.ROOT);
  }
}
