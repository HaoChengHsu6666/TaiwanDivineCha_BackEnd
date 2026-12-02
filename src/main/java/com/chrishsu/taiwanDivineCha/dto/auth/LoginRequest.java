package com.chrishsu.taiwanDivineCha.dto.auth;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@Builder
@AllArgsConstructor
@NoArgsConstructor
public class LoginRequest {
    private String email;
    private String password;
    private String captcha;
    /**
     * GET /captcha 回應標頭 X-Captcha-Id 的值。前後端不同網域 (例如 Vercel + Render) 時第三方 cookie 會被瀏覽器擋下，
     * 所以由前端放在登入請求中送回；沒有時才改讀 captchaId cookie (同網域部署)。
     */
    private String captchaId;
}
