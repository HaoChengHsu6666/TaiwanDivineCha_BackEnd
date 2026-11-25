package com.chrishsu.taiwanDivineCha.dto.auth;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/** POST /api/auth/login 的成功回應。 */
@Data
@Builder
@AllArgsConstructor
@NoArgsConstructor
public class AuthenticationResponse {
    private String token;
    /** 是否已填寫姓名；false 時前端會導向個人中心要求首次登入先完成會員資料。 (JSON 欄位名稱：isProfileCompleted) */
    private Boolean isProfileCompleted;
}
