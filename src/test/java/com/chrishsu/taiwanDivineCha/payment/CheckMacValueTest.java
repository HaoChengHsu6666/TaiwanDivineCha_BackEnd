package com.chrishsu.taiwanDivineCha.payment;

import com.chrishsu.taiwanDivineCha.payment.ecpay.CheckMacValue;
import org.junit.jupiter.api.Test;

import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

class CheckMacValueTest {

    /** 綠界文件「檢查碼機制說明」的 SHA256 範例 (公開測試金鑰；developers.ecpay.com.tw/?p=2902)。 */
    @Test
    void matchesEcpayDocumentationExample() {
        Map<String, String> params = new LinkedHashMap<>();
        params.put("TradeDesc", "促銷方案");
        params.put("PaymentType", "aio");
        params.put("MerchantTradeDate", "2023/03/12 15:30:23");
        params.put("MerchantTradeNo", "ecpay20230312153023");
        params.put("MerchantID", "3002607");
        params.put("ReturnURL", "https://www.ecpay.com.tw/receive.php");
        params.put("ItemName", "Apple iphone 15");
        params.put("TotalAmount", "30000");
        params.put("ChoosePayment", "ALL");
        params.put("EncryptType", "1");
        assertThat(CheckMacValue.sha256(params, "pwFHCqoQZGmho4w6", "EkRm7iFT261dpevs"))
                .isEqualTo("6C51C9E6888DE861FD62FB1DD17029FC742634498FD813DC43D4243B5685B840");
    }

    @Test
    void verifyRejectsTamperingAndIgnoresCaseOfGivenValue() {
        Map<String, String> params = new HashMap<>(Map.of("MerchantTradeNo", "20261205000001T1", "TradeAmt", "500"));
        String mac = CheckMacValue.sha256(params, "k", "iv");
        params.put(CheckMacValue.FIELD, mac.toLowerCase());
        assertThat(CheckMacValue.verifySha256(params, "k", "iv")).isTrue();
        assertThat(CheckMacValue.verifySha256(params, "k", "other")).isFalse();
        params.put("TradeAmt", "1");
        assertThat(CheckMacValue.verifySha256(params, "k", "iv")).isFalse();
        params.remove(CheckMacValue.FIELD);
        assertThat(CheckMacValue.verifySha256(params, "k", "iv")).isFalse();
    }

    @Test
    void md5VariantForLogistics() {
        Map<String, String> params = new HashMap<>(Map.of("RtnCode", "2067", "AllPayLogisticsID", "1"));
        params.put(CheckMacValue.FIELD, CheckMacValue.md5(params, "k", "iv"));
        assertThat(params.get(CheckMacValue.FIELD)).hasSize(32);
        assertThat(CheckMacValue.verifyMd5(params, "k", "iv")).isTrue();
        assertThat(CheckMacValue.verifySha256(params, "k", "iv")).isFalse();
    }
}
