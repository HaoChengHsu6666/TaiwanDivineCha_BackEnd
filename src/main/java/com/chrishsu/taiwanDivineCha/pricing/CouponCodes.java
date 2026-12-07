package com.chrishsu.taiwanDivineCha.pricing;

import java.util.Locale;

/** 優惠碼正規化：去除前後空白、轉大寫；空白視為沒有輸入。 */
public final class CouponCodes {

    private CouponCodes() {
    }

    public static String normalize(String code) {
        if (code == null || code.isBlank()) {
            return null;
        }
        return code.trim().toUpperCase(Locale.ROOT);
    }
}
