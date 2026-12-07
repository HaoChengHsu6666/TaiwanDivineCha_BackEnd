package com.chrishsu.taiwanDivineCha.ratelimit;

import org.springframework.http.HttpMethod;

/**
 * 需要限流的公開端點 (依來源 IP 計算)。額度預設值與覆寫方式見 {@link RateLimitProperties}。
 * 這些端點都不需登入，最容易被拿來暴力猜密碼、灌註冊 / 寄信，或用驗證碼產生塞爆 Redis。
 */
public enum RateLimitRule {
    LOGIN("login", HttpMethod.POST, "/api/auth/login"),
    CAPTCHA("captcha", HttpMethod.GET, "/api/auth/captcha"),
    REGISTER("register", HttpMethod.POST, "/api/auth/register"),
    FORGOT_PASSWORD("forgot-password", HttpMethod.POST, "/api/auth/forgot-password"),
    CONTACT("contact", HttpMethod.POST, "/api/contactUs"),
    /** 公開的購物車預覽 (可試優惠碼)：寬鬆的上限，擋下大量猜碼。 */
    CART_PREVIEW("cart-preview", HttpMethod.POST, "/api/cart/preview");

    /** Redis key 與設定檔用的名稱 (app.rate-limit.limits.&lt;key&gt;)。 */
    private final String key;
    private final HttpMethod method;
    private final String path;

    RateLimitRule(String key, HttpMethod method, String path) {
        this.key = key;
        this.method = method;
        this.path = path;
    }

    public String getKey() {
        return key;
    }

    /** 方法與路徑完全相同才算 (路徑不含 context path，結尾的 / 忽略)。 */
    public static RateLimitRule match(String method, String path) {
        String normalized = path.length() > 1 && path.endsWith("/") ? path.substring(0, path.length() - 1) : path;
        for (RateLimitRule rule : values()) {
            if (rule.method.matches(method) && rule.path.equals(normalized)) {
                return rule;
            }
        }
        return null;
    }
}
