package com.chrishsu.taiwanDivineCha.payment;

import com.chrishsu.taiwanDivineCha.model.User;
import com.chrishsu.taiwanDivineCha.payment.ecpay.EcpayProperties;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.util.HtmlUtils;

import java.net.URI;
import java.util.Map;

/**
 * 金流 API。
 * <ul>
 *   <li>GET /api/payments/config (公開)：前台是否顯示信用卡、是否為模擬模式。</li>
 *   <li>POST /api/payments/ecpay/checkout/{orderNumber} (登入，限本人)：取得要 POST 到綠界的已簽章表單。</li>
 *   <li>POST /api/payments/ecpay/notify (公開，綠界 server-to-server)：付款結果通知，回純文字 1|OK。</li>
 *   <li>/api/payments/ecpay/mock/** (公開，<b>只在 mock 模式</b>，否則 404)：模擬的綠界付款頁。</li>
 * </ul>
 */
@Slf4j
@RestController
@RequestMapping("/api/payments")
@RequiredArgsConstructor
public class PaymentController {

    private final EcpayPaymentService paymentService;
    private final EcpayProperties ecpay;

    public record PaymentConfig(boolean creditCardEnabled, String mode) {
    }

    @GetMapping("/config")
    public PaymentConfig config() {
        return new PaymentConfig(ecpay.isEnabled(), ecpay.isEnabled() ? ecpay.modeName() : null);
    }

    @PostMapping("/ecpay/checkout/{orderNumber}")
    public CheckoutForm checkout(@AuthenticationPrincipal User user, @PathVariable String orderNumber) {
        return paymentService.startCheckout(user, orderNumber);
    }

    @PostMapping(value = "/ecpay/notify", consumes = MediaType.APPLICATION_FORM_URLENCODED_VALUE,
            produces = MediaType.TEXT_PLAIN_VALUE)
    public String notify(@RequestParam Map<String, String> params) {
        try {
            return paymentService.handleNotify(params);
        } catch (RuntimeException e) {
            // 回 0|… 讓綠界稍後重送 (不回 500 HTML)；不記錄參數內容
            log.error("ECPay notify failed for trade {}", params.get("MerchantTradeNo"), e);
            return "0|Error";
        }
    }

    // ---------------- 模擬付款頁 (mock) ----------------

    @RequestMapping(value = "/ecpay/mock/aio", method = {RequestMethod.GET, RequestMethod.POST},
            produces = MediaType.TEXT_HTML_VALUE)
    public String mockCheckoutPage(@RequestParam Map<String, String> params) {
        requireMock();
        PaymentTransaction tx = paymentService.verifyMockCheckout(params);
        String tradeNo = HtmlUtils.htmlEscape(tx.getMerchantTradeNo());
        String orderNumber = HtmlUtils.htmlEscape(tx.getOrder().getOrderNumber());
        return """
                <!DOCTYPE html><html lang="zh-Hant"><head><meta charset="utf-8">
                <meta name="viewport" content="width=device-width,initial-scale=1">
                <title>模擬綠界付款</title>
                <style>body{font-family:sans-serif;max-width:420px;margin:40px auto;padding:0 16px;color:#333}
                .warn{background:#fff3cd;border:1px solid #e0c36b;padding:12px;border-radius:6px}
                button{width:100%%;min-height:48px;margin-top:12px;font-size:16px;border-radius:6px;border:0;cursor:pointer}
                .ok{background:#2e7d32;color:#fff}.fail{background:#c62828;color:#fff}</style></head><body>
                <h1>模擬信用卡付款</h1>
                <p class="warn">這是<strong>模擬金流</strong> (開發 / 展示用)，不會真的扣款，也請勿輸入任何卡號。</p>
                <p>訂單編號：%s<br>交易編號：%s<br>金額：<strong>NT$ %d</strong></p>
                <form method="post" action="complete">
                  <input type="hidden" name="merchantTradeNo" value="%s">
                  <button class="ok" name="result" value="success">模擬付款成功</button>
                  <button class="fail" name="result" value="fail">模擬付款失敗</button>
                </form></body></html>
                """.formatted(orderNumber, tradeNo, tx.getAmount(), tradeNo);
    }

    /** 模擬綠界：先送出已簽章的付款結果通知 (走與真實回呼相同的處理)，再把瀏覽器導回訂單完成頁。 */
    @PostMapping("/ecpay/mock/complete")
    public ResponseEntity<Void> mockComplete(@RequestParam String merchantTradeNo,
                                             @RequestParam(defaultValue = "success") String result) {
        requireMock();
        PaymentTransaction tx = paymentService.findMockTransaction(merchantTradeNo);
        String reply = paymentService.handleNotify(paymentService.mockNotifyPayload(tx, "success".equals(result)));
        log.info("Mock ECPay notify for {} -> {}", merchantTradeNo, reply);
        return ResponseEntity.status(HttpStatus.SEE_OTHER)
                .header(HttpHeaders.LOCATION, URI.create(
                        paymentService.orderCompleteUrl(tx.getOrder().getOrderNumber())).toString())
                .build();
    }

    private void requireMock() {
        if (!ecpay.isMock()) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND);
        }
    }
}
