package com.chrishsu.taiwanDivineCha.mail;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.Logger;
import com.chrishsu.taiwanDivineCha.service.impl.EmailServiceImpl;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.slf4j.LoggerFactory;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

import java.net.SocketTimeoutException;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.hamcrest.Matchers.containsString;
import static org.springframework.test.web.client.ExpectedCount.once;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.content;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.header;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.jsonPath;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withBadRequest;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withStatus;

/**
 * mail.provider=brevo：送到 Brevo 的 HTTP 請求內容、錯誤處理，以及 log / 例外訊息不含 email 位址與 API key。
 * 不啟動 Spring：RestClient 綁定 MockRestServiceServer，不會真的連到 api.brevo.com。
 */
@ExtendWith(OutputCaptureExtension.class)
class BrevoMailTransportTest {

    private static final String API_KEY = "xkeysib-test-0123456789abcdef";
    private static final String SENDER = "shop@example.com";
    private static final String CUSTOMER = "boss@example.com";
    private static final String LINK = "http://localhost:4200/auth/reset-password/abc-123";
    private static final String CREATED_BODY = "{\"messageId\":\"<202612031200.12345@smtp-relay.mailin.fr>\"}";

    private MockRestServiceServer server;
    private BrevoMailTransport transport;

    @BeforeEach
    void setUp() {
        RestClient.Builder builder = RestClient.builder();
        server = MockRestServiceServer.bindTo(builder).build();
        transport = new BrevoMailTransport(builder.build(), API_KEY, SENDER, MailConfig.DEFAULT_FROM_NAME);
    }

    @AfterEach
    void allExpectedRequestsWereMade() {
        server.verify();
    }

    private static void assertNoSecrets(String text) {
        assertThat(text.toLowerCase()).doesNotContain(CUSTOMER, SENDER, API_KEY.toLowerCase());
    }

    // --- 成功 ---

    @Test
    void postsTheBrevoPayloadWithTheApiKeyHeader() {
        server.expect(once(), requestTo(BrevoMailTransport.SEND_URL))
                .andExpect(method(HttpMethod.POST))
                .andExpect(header("api-key", API_KEY))
                .andExpect(header(HttpHeaders.CONTENT_TYPE, MediaType.APPLICATION_JSON_VALUE))
                .andExpect(header(HttpHeaders.ACCEPT, MediaType.APPLICATION_JSON_VALUE))
                .andExpect(content().json("""
                        {
                          "sender": {"name": "好神茶廠 TaiwanDivineCha", "email": "shop@example.com"},
                          "to": [{"email": "boss@example.com"}],
                          "subject": "訂單 20261203123456 已成立",
                          "htmlContent": "<p>感謝您的訂購</p>"
                        }""", true))
                .andRespond(withStatus(HttpStatus.CREATED).contentType(MediaType.APPLICATION_JSON).body(CREATED_BODY));

        transport.send(new OutgoingEmail(CUSTOMER, "訂單 20261203123456 已成立", "<p>感謝您的訂購</p>"));
    }

    @Test
    void verificationEmailKeepsItsTemplateWhenSentThroughBrevo(CapturedOutput output) {
        server.expect(once(), requestTo(BrevoMailTransport.SEND_URL))
                .andExpect(jsonPath("$.to[0].email").value(CUSTOMER))
                .andExpect(jsonPath("$.subject").value("好神茶廠：請驗證您的電子郵件地址"))
                .andExpect(jsonPath("$.htmlContent",
                        containsString("<a href=\"" + LINK + "\">驗證我的電子郵件並設定密碼</a>")))
                .andExpect(jsonPath("$.htmlContent", containsString("此驗證連結將於 24 小時後過期。")))
                .andRespond(withStatus(HttpStatus.CREATED).contentType(MediaType.APPLICATION_JSON).body(CREATED_BODY));

        // 打開 RestClient 的 DEBUG log (會以 toString() 記錄請求內容)，確認連除錯 log 也不含位址或 API key
        Logger httpClientLog = (Logger) LoggerFactory.getLogger("org.springframework.web.client");
        Level previous = httpClientLog.getLevel();
        httpClientLog.setLevel(Level.DEBUG);
        try {
            new EmailServiceImpl(transport).sendEmailVerificationAndSetPasswordEmail(CUSTOMER, LINK);
        } finally {
            httpClientLog.setLevel(previous);
        }

        assertThat(output).contains("Writing [BrevoSendEmailRequest[sender=Party[name=")
                .contains("to=[Party[name=null, email=<redacted>]]");
        assertNoSecrets(output.getAll());
    }

    @Test
    void blankSenderNameIsOmitted() {
        RestClient.Builder builder = RestClient.builder();
        MockRestServiceServer bare = MockRestServiceServer.bindTo(builder).build();
        BrevoMailTransport unnamed = new BrevoMailTransport(builder.build(), API_KEY, " " + SENDER + " ", "  ");
        bare.expect(once(), requestTo(BrevoMailTransport.SEND_URL))
                .andExpect(content().json("""
                        {"sender": {"email": "shop@example.com"}, "to": [{"email": "boss@example.com"}],
                         "subject": "s", "htmlContent": "<p>h</p>"}""", true))
                .andRespond(withStatus(HttpStatus.CREATED));

        unnamed.send(new OutgoingEmail(CUSTOMER, "s", "<p>h</p>"));
        bare.verify();
    }

    // --- 錯誤：訊息與 log 不含位址 / API key ---

    @Test
    void clientErrorIsReportedWithoutAddresses(CapturedOutput output) {
        server.expect(once(), requestTo(BrevoMailTransport.SEND_URL))
                .andRespond(withBadRequest().contentType(MediaType.APPLICATION_JSON).body("""
                        {"code":"invalid_parameter",
                         "message":"Invalid recipient Boss@Example.COM for sender shop@example.com (cc: other@example.org)"}"""));

        assertThatThrownBy(() -> new EmailServiceImpl(transport).sendEmailVerificationAndSetPasswordEmail(CUSTOMER, LINK))
                .isInstanceOf(RuntimeException.class)
                .hasMessage("無法發送電子郵件驗證郵件")
                .cause()
                .isInstanceOf(MailDeliveryException.class)
                .hasNoCause()
                .hasMessage("Brevo API rejected the email: HTTP 400 (code=invalid_parameter, "
                        + "message=Invalid recipient <redacted> for sender <redacted> (cc: <email>))");

        assertThat(output).contains("Failed to send verification email via brevo: Brevo API rejected the email: HTTP 400");
        assertNoSecrets(output.getAll());
        assertThat(output.getAll()).doesNotContain("other@example.org");
    }

    @Test
    void unauthorizedNeverEchoesTheApiKey(CapturedOutput output) {
        server.expect(once(), requestTo(BrevoMailTransport.SEND_URL))
                .andRespond(withStatus(HttpStatus.UNAUTHORIZED).contentType(MediaType.APPLICATION_JSON)
                        .body("{\"code\":\"unauthorized\",\"message\":\"Key not found: " + API_KEY + "\"}"));

        assertThatThrownBy(() -> new EmailServiceImpl(transport).sendHtmlEmail(CUSTOMER, "主旨", "<p>內容</p>"))
                .isInstanceOf(IllegalStateException.class)
                .hasMessage("Failed to send email")
                .cause()
                .isInstanceOf(MailDeliveryException.class)
                .hasMessage("Brevo API rejected the email: HTTP 401 (code=unauthorized, message=Key not found: <redacted>)");

        // sendHtmlEmail 本身不記錄 log (由呼叫端決定)
        assertThat(output.getAll()).doesNotContain("Brevo API rejected");
        assertNoSecrets(output.getAll());
    }

    @Test
    void serverErrorWithANonJsonBodyKeepsOnlyTheStatus(CapturedOutput output) {
        server.expect(once(), requestTo(BrevoMailTransport.SEND_URL))
                .andRespond(withStatus(HttpStatus.BAD_GATEWAY).contentType(MediaType.TEXT_HTML)
                        .body("<html><body>502 Bad Gateway while sending to boss@example.com</body></html>"));

        assertThatThrownBy(() -> new EmailServiceImpl(transport).sendResetPasswordEmail(CUSTOMER, LINK))
                .hasMessage("無法發送重設密碼郵件")
                .cause()
                .isInstanceOf(MailDeliveryException.class)
                .hasMessage("Brevo API rejected the email: HTTP 502");

        assertThat(output).contains("Failed to send password reset email via brevo: Brevo API rejected the email: HTTP 502");
        assertNoSecrets(output.getAll());
    }

    @Test
    void timeoutBecomesADeliveryFailure(CapturedOutput output) {
        server.expect(once(), requestTo(BrevoMailTransport.SEND_URL))
                .andRespond(request -> {
                    throw new SocketTimeoutException("Read timed out while sending to " + CUSTOMER);
                });

        assertThatThrownBy(() -> transport.send(new OutgoingEmail(CUSTOMER, "s", "<p>h</p>")))
                .isInstanceOf(MailDeliveryException.class)
                .hasNoCause()
                .hasMessage("Brevo API request failed (ResourceAccessException <- SocketTimeoutException)");
        assertNoSecrets(output.getAll());
    }

    // --- 設定 ---

    @Test
    void missingApiKeyOrSenderFailsFast() {
        RestClient client = RestClient.create();
        assertThatThrownBy(() -> new BrevoMailTransport(client, "  ", SENDER, "n"))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("BREVO_API_KEY");
        assertThatThrownBy(() -> new BrevoMailTransport(client, API_KEY, "", "n"))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("MAIL_FROM_EMAIL");
    }

    @Test
    void payloadToStringNeverContainsAddresses() {
        var request = new BrevoMailTransport.SendEmailRequest(transport.sender(),
                java.util.List.of(new BrevoMailTransport.Party(null, CUSTOMER)), "主旨", "<p>h</p>");
        assertNoSecrets(request.toString());
        assertNoSecrets(new OutgoingEmail(CUSTOMER, "主旨", "<p>h</p>").toString());
    }

    @Test
    void redactRemovesControlCharactersAndCapsTheLength() {
        String redacted = BrevoMailTransport.redact("line1\nline2\r\n" + "x".repeat(500));
        assertThat(redacted).doesNotContain("\n", "\r").startsWith("line1 line2");
        assertThat(redacted.length()).isLessThanOrEqualTo(203);
    }
}
