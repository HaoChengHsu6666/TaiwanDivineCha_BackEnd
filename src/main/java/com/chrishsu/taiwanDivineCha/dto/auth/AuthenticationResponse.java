package com.chrishsu.taiwanDivineCha.dto.auth;

import com.chrishsu.taiwanDivineCha.constant.Role;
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
    /** 角色 (USER / ADMIN)：只供前端決定是否顯示後台入口；實際權限每次請求都由伺服器依資料庫判斷。 */
    private Role role;
}
