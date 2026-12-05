package com.chrishsu.taiwanDivineCha.payment.ecpay;

import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.Locale;
import java.util.Map;
import java.util.TreeMap;

/**
 * 綠界檢查碼 (CheckMacValue)：
 * <ol>
 *   <li>參數 (不含 CheckMacValue) 依名稱 A–Z 排序 (不分大小寫)，串成 key=value&amp;…</li>
 *   <li>前面加 HashKey=…&amp;、後面加 &amp;HashIV=…</li>
 *   <li>URL encode 後轉小寫，並把 -_.!*() 還原 (與 .NET 的 UrlEncode 一致)</li>
 *   <li>金流用 SHA256、物流用 MD5，結果轉大寫</li>
 * </ol>
 * 驗證時以固定時間比較，避免計時攻擊。
 */
public final class CheckMacValue {

    public static final String FIELD = "CheckMacValue";

    private CheckMacValue() {
    }

    /** 金流 (AIO 付款、付款結果通知)。 */
    public static String sha256(Map<String, String> params, String hashKey, String hashIv) {
        return digest(params, hashKey, hashIv, "SHA-256");
    }

    /** 物流 (物流狀態通知)。 */
    public static String md5(Map<String, String> params, String hashKey, String hashIv) {
        return digest(params, hashKey, hashIv, "MD5");
    }

    public static boolean verifySha256(Map<String, String> params, String hashKey, String hashIv) {
        return matches(params, sha256(params, hashKey, hashIv));
    }

    public static boolean verifyMd5(Map<String, String> params, String hashKey, String hashIv) {
        return matches(params, md5(params, hashKey, hashIv));
    }

    private static boolean matches(Map<String, String> params, String expected) {
        String given = params.get(FIELD);
        if (given == null) {
            return false;
        }
        return MessageDigest.isEqual(expected.getBytes(StandardCharsets.US_ASCII),
                given.trim().toUpperCase(Locale.ROOT).getBytes(StandardCharsets.US_ASCII));
    }

    static String digest(Map<String, String> params, String hashKey, String hashIv, String algorithm) {
        TreeMap<String, String> sorted = new TreeMap<>(String.CASE_INSENSITIVE_ORDER);
        params.forEach((key, value) -> {
            if (!FIELD.equalsIgnoreCase(key)) {
                sorted.put(key, value == null ? "" : value);
            }
        });
        StringBuilder raw = new StringBuilder("HashKey=").append(hashKey);
        sorted.forEach((key, value) -> raw.append('&').append(key).append('=').append(value));
        raw.append("&HashIV=").append(hashIv);

        String encoded = URLEncoder.encode(raw.toString(), StandardCharsets.UTF_8).toLowerCase(Locale.ROOT)
                .replace("%2d", "-").replace("%5f", "_").replace("%2e", ".").replace("%21", "!")
                .replace("%2a", "*").replace("%28", "(").replace("%29", ")");
        try {
            byte[] hash = MessageDigest.getInstance(algorithm).digest(encoded.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().withUpperCase().formatHex(hash);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(algorithm + " not available", e);
        }
    }
}
