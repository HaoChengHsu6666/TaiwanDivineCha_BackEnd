package com.chrishsu.taiwanDivineCha.mail;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.http.MediaType;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestClientResponseException;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Brevo 交易信 API (HTTPS 443)：給封鎖對外 SMTP (25 / 465 / 587) 的主機，例如 Render 免費方案。
 * {@code POST https://api.brevo.com/v3/smtp/email}，以 {@code api-key} 標頭驗證；成功回 201 {messageId}。
 * <p>
 * 錯誤 (4xx / 5xx、逾時) 一律轉成 {@link MailDeliveryException}：只保留 HTTP 狀態與 Brevo 的錯誤
 * code / message，且先遮蔽其中的 email 位址與 API key，不串接原始例外 (其訊息含完整回應內容)。
 */
public class BrevoMailTransport implements MailTransport {

  public static final String SEND_URL = "https://api.brevo.com/v3/smtp/email";

  private static final ObjectMapper ERROR_PARSER = new ObjectMapper();
  /** 任何長得像 email 的字串 (寬鬆比對，寧可多遮)。 */
  private static final Pattern EMAIL_LIKE = Pattern.compile("[^\\s@<>\"'(),;:\\[\\]]+@[^\\s@<>\"'(),;:\\[\\]]+");
  private static final int MAX_DETAIL_LENGTH = 200;

  private final RestClient restClient;
  private final String apiKey;
  private final Party sender;

  /**
   * @param restClient  已設定逾時的 RestClient (見 {@link MailConfig})；測試可綁定 MockRestServiceServer
   * @param senderEmail 必須是 Brevo 後台已驗證的寄件者或網域
   * @param senderName  顯示名稱；空白則不送
   */
  public BrevoMailTransport(RestClient restClient, String apiKey, String senderEmail, String senderName) {
    if (apiKey == null || apiKey.isBlank()) {
      throw new IllegalStateException("MAIL_PROVIDER=brevo requires BREVO_API_KEY");
    }
    if (senderEmail == null || senderEmail.isBlank()) {
      throw new IllegalStateException(
          "MAIL_PROVIDER=brevo requires MAIL_FROM_EMAIL (or GMAIL_USERNAME): a sender verified in Brevo");
    }
    this.restClient = restClient;
    this.apiKey = apiKey.trim();
    this.sender = new Party(senderName == null || senderName.isBlank() ? null : senderName.trim(), senderEmail.trim());
  }

  @Override
  public void send(OutgoingEmail email) {
    SendEmailRequest body = new SendEmailRequest(
        sender, List.of(new Party(null, email.to())), email.subject(), email.html());
    try {
      restClient.post()
          .uri(SEND_URL)
          .header("api-key", apiKey)
          .contentType(MediaType.APPLICATION_JSON)
          .accept(MediaType.APPLICATION_JSON)
          .body(body)
          .retrieve()
          .toBodilessEntity();
    } catch (RestClientResponseException e) {
      // 4xx：設定問題 (API key、未驗證的寄件者、帳號未啟用、IP 未授權…)；5xx：Brevo 暫時故障
      throw new MailDeliveryException("Brevo API rejected the email: HTTP " + e.getStatusCode().value()
          + errorDetail(e.getResponseBodyAsString(StandardCharsets.UTF_8), email.to(), sender.email(), apiKey));
    } catch (RestClientException e) {
      // 連線失敗、逾時等 (ResourceAccessException)
      throw new MailDeliveryException("Brevo API request failed (" + MailDeliveryException.typeChain(e) + ")");
    }
  }

  @Override
  public MailProvider provider() {
    return MailProvider.BREVO;
  }

  /**
   * Brevo 錯誤回應 {@code {"code":"...","message":"..."}} → {@code " (code=..., message=...)"}，已遮蔽；
   * 不是 JSON (例如代理伺服器的 HTML 錯誤頁) 則回傳空字串，只留 HTTP 狀態。
   */
  static String errorDetail(String body, String... secrets) {
    if (body == null || body.isBlank()) {
      return "";
    }
    JsonNode json;
    try {
      json = ERROR_PARSER.readTree(body);
    } catch (JsonProcessingException e) {
      return "";
    }
    List<String> parts = new ArrayList<>();
    String code = json.path("code").asText("");
    String message = json.path("message").asText("");
    if (!code.isBlank()) {
      parts.add("code=" + code);
    }
    if (!message.isBlank()) {
      parts.add("message=" + message);
    }
    return parts.isEmpty() ? "" : " (" + redact(String.join(", ", parts), secrets) + ")";
  }

  /** 遮蔽已知的敏感值 (收件者、寄件者、API key) 與任何像 email 的字串，移除控制字元並截斷長度。 */
  static String redact(String text, String... secrets) {
    String result = text;
    for (String secret : secrets) {
      if (secret != null && !secret.isBlank()) {
        result = Pattern.compile(Pattern.quote(secret.trim()), Pattern.CASE_INSENSITIVE)
            .matcher(result).replaceAll("<redacted>");
      }
    }
    result = EMAIL_LIKE.matcher(result).replaceAll(Matcher.quoteReplacement("<email>"));
    result = result.replaceAll("\\p{Cntrl}", " ");
    return result.length() > MAX_DETAIL_LENGTH ? result.substring(0, MAX_DETAIL_LENGTH) + "..." : result;
  }

  /** 測試用：設定解析後的寄件者。 */
  Party sender() {
    return sender;
  }

  /**
   * Brevo v3 /smtp/email 的請求內容 (只用到需要的欄位)。
   * toString() 不含位址：Spring 的 HTTP client 在 DEBUG 等級會用 toString() 記錄請求內容。
   */
  record SendEmailRequest(Party sender, List<Party> to, String subject, String htmlContent) {
    @Override
    public String toString() {
      return "BrevoSendEmailRequest[sender=" + sender + ", to=" + to + ", subject=" + subject + "]";
    }
  }

  /** 寄件者 / 收件者；沒有名稱時不輸出 name 欄位。toString() 不含位址。 */
  @JsonInclude(JsonInclude.Include.NON_EMPTY)
  record Party(String name, String email) {
    @Override
    public String toString() {
      return "Party[name=" + name + ", email=<redacted>]";
    }
  }
}
