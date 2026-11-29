package com.chrishsu.taiwanDivineCha.service;

public interface EmailService {

    void sendResetPasswordEmail(String toEmail, String resetLink);

    void sendEmailVerificationAndSetPasswordEmail(String toEmail, String verificationLink);

    /**
     * 寄送 HTML 信件 (訂單通知等)。失敗時拋出 RuntimeException；本方法不記錄 log，
     * 由呼叫端決定如何處理 (SMTP 錯誤訊息常含收件者 email，不可原樣寫進 log)。
     */
    void sendHtmlEmail(String toEmail, String subject, String htmlBody);
}
