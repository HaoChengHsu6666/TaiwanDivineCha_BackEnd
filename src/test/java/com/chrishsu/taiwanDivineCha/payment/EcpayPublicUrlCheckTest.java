package com.chrishsu.taiwanDivineCha.payment;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** 開啟刷卡時 BACKEND_URL / FRONTEND_URL 必須一致地是本機或公開網址，否則拒絕啟動。 */
class EcpayPublicUrlCheckTest {

    private static final String RENDER = "https://taiwandivinecha-backend.onrender.com";
    private static final String VERCEL = "https://taiwan-divine-cha.vercel.app";

    @Test
    void forgottenBackendUrlInProductionFailsStartup() {
        assertThatThrownBy(() -> EcpayPaymentService.checkPublicUrls(true, "http://localhost:8080", VERCEL))
                .isInstanceOf(IllegalStateException.class).hasMessageContaining("set BACKEND_URL");
        assertThatThrownBy(() -> EcpayPaymentService.checkPublicUrls(true, RENDER, "http://localhost:4200"))
                .isInstanceOf(IllegalStateException.class).hasMessageContaining("set FRONTEND_URL");
    }

    @Test
    void consistentOrDisabledSettingsStart() {
        assertThatCode(() -> EcpayPaymentService.checkPublicUrls(true, RENDER, VERCEL)).doesNotThrowAnyException();
        assertThatCode(() -> EcpayPaymentService.checkPublicUrls(true, "http://localhost:8080", "http://localhost:4200"))
                .doesNotThrowAnyException();
        assertThatCode(() -> EcpayPaymentService.checkPublicUrls(false, "http://localhost:8080", VERCEL))
                .doesNotThrowAnyException(); // 沒開刷卡：不檢查 (現況的正式環境照常啟動)
    }
}
