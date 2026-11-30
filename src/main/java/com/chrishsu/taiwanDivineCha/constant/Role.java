package com.chrishsu.taiwanDivineCha.constant;

/**
 * 使用者角色。Spring Security 權限名稱為 "ROLE_" + name()。
 * 新註冊用戶皆為 USER。管理員可在後台「會員管理」(/api/admin/users) 升級 / 降級其他會員；
 * 第一位管理員 (還沒有任何管理員時) 仍需手動於資料庫設定：
 * UPDATE users SET role = 'ADMIN' WHERE email = '...';
 */
public enum Role {
    USER,
    ADMIN
}
