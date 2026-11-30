package com.chrishsu.taiwanDivineCha.dto.admin;

import com.chrishsu.taiwanDivineCha.constant.Role;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * 後台會員列表的一列。只放後台需要的欄位：絕不包含密碼、驗證 / 重設 token 等敏感資料。
 * 對應前端 core/models/admin-user.model.ts。
 */
@Data
public class AdminUserDto {
    private Integer userId;
    private String email;
    private String name;
    private String mobile;
    private Role role;
    private Boolean isEmailVerified;
    private LocalDateTime createdDate;
    /** 是否為目前登入的管理員本人 (前端據此隱藏變更權限按鈕、顯示「目前帳號」)。 */
    private boolean self;
}
