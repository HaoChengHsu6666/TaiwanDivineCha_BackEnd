package com.chrishsu.taiwanDivineCha.mail;

/**
 * 一封要寄出的 HTML 信。
 * toString() 刻意不含收件者：即使整個物件不小心被寫進 log，也不會洩露 email 位址。
 */
public record OutgoingEmail(String to, String subject, String html) {

  @Override
  public String toString() {
    return "OutgoingEmail[to=<redacted>, subject=" + subject + "]";
  }
}
