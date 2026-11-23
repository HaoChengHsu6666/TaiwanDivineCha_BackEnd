package com.chrishsu.taiwanDivineCha.constant;

/**
 * 使用者角色。Spring Security 權限名稱為 "ROLE_" + name()。
 * 新註冊用戶皆為 USER；ADMIN 需手動於資料庫設定：
 * UPDATE users SET role = 'ADMIN' WHERE email = '...';
 */
public enum Role {
    USER,
    ADMIN
}
