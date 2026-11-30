package com.chrishsu.taiwanDivineCha.service;

import com.chrishsu.taiwanDivineCha.constant.Role;
import com.chrishsu.taiwanDivineCha.dto.PageResponse;
import com.chrishsu.taiwanDivineCha.dto.admin.AdminUserDto;
import com.chrishsu.taiwanDivineCha.model.User;

/** 後台會員與權限管理 (僅 ADMIN；權限由 SecurityConfig 的 /api/admin/** 規則控管)。 */
public interface AdminUserService {

    /**
     * 會員列表 (新到舊)。
     *
     * @param keyword 比對 email 或姓名 (部分符合、不分大小寫)；可省略
     * @param role    角色篩選；可省略
     * @param actor   目前登入的管理員 (標記 self)
     */
    PageResponse<AdminUserDto> search(String keyword, Role role, int page, int size, User actor);

    /**
     * 變更其他會員的角色。
     * 變更自己 → 409；降級後會沒有任何管理員 → 409；會員不存在 → 404；
     * 執行者在鎖定後已不是管理員 (剛被別人降級) → 403。角色相同時不做任何變更。
     */
    AdminUserDto changeRole(User actor, Integer targetUserId, Role newRole);
}
