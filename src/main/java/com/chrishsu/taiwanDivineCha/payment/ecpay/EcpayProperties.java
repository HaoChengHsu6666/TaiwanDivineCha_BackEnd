package com.chrishsu.taiwanDivineCha.payment.ecpay;

import jakarta.annotation.PostConstruct;
import lombok.Data;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.context.properties.ConfigurationProperties;

import java.util.Locale;

/**
 * 綠界設定 (app.payment.ecpay.*)。預設 <b>關閉</b> (ECPAY_ENABLED=false)：前台不顯示信用卡、回呼端點回 0|Disabled。
 * <ul>
 *   <li>mock：本站自己的模擬付款頁 (/api/payments/ecpay/mock/**) 與模擬物流通知，不連綠界。
 *       任何人都能「付款成功」，<b>只能用於開發 / 展示</b>。</li>
 *   <li>stage：綠界測試環境 (需公開可連的 BACKEND_URL 才收得到付款通知)。</li>
 *   <li>production：正式環境，必須換成自己的 MerchantID / HashKey / HashIV (用公開測試金鑰會拒絕啟動)，
 *       且模擬付款 (SimulatePaid=1) 不會被當成已付款。</li>
 * </ul>
 * 預設的 MerchantID / HashKey / HashIV 是綠界文件公開的測試帳號，不是祕密。
 */
@Slf4j
@Data
@ConfigurationProperties(prefix = "app.payment.ecpay")
public class EcpayProperties {

    public static final String STAGE_MERCHANT_ID = "3002607";
    public static final String STAGE_HASH_KEY = "pwFHCqoQZGmho4w6";
    public static final String STAGE_HASH_IV = "EkRm7iFT261dpevs";

    public enum Mode { MOCK, STAGE, PRODUCTION }

    private boolean enabled = false;
    private Mode mode = Mode.MOCK;
    private String merchantId = STAGE_MERCHANT_ID;
    private String hashKey = STAGE_HASH_KEY;
    private String hashIv = STAGE_HASH_IV;

    @PostConstruct
    void validate() {
        if (!enabled) {
            return;
        }
        if (isBlank(merchantId) || isBlank(hashKey) || isBlank(hashIv)) {
            throw new IllegalStateException("ECPay is enabled but ECPAY_MERCHANT_ID, ECPAY_HASH_KEY or ECPAY_HASH_IV is blank");
        }
        if (mode == Mode.PRODUCTION && (STAGE_HASH_KEY.equals(hashKey) || STAGE_HASH_IV.equals(hashIv)
                || STAGE_MERCHANT_ID.equals(merchantId))) {
            throw new IllegalStateException("app.payment.ecpay.mode=production requires your own ECPAY_MERCHANT_ID, "
                    + "ECPAY_HASH_KEY and ECPAY_HASH_IV (the public stage credentials are not allowed)");
        }
        if (mode == Mode.MOCK) {
            log.warn("ECPay is in MOCK mode: anyone can complete a simulated card payment. Never use this in production.");
        }
    }

    private static boolean isBlank(String value) {
        return value == null || value.isBlank();
    }

    public boolean isMock() {
        return enabled && mode == Mode.MOCK;
    }

    public String modeName() {
        return mode.name().toLowerCase(Locale.ROOT);
    }

    /** 綠界 AIO 付款頁網址 (mock 時為本站的模擬頁)。 */
    public String checkoutUrl(String backendUrl) {
        return switch (mode) {
            case MOCK -> backendUrl + "/api/payments/ecpay/mock/aio";
            case STAGE -> "https://payment-stage.ecpay.com.tw/Cashier/AioCheckOut/V5";
            case PRODUCTION -> "https://payment.ecpay.com.tw/Cashier/AioCheckOut/V5";
        };
    }
}
