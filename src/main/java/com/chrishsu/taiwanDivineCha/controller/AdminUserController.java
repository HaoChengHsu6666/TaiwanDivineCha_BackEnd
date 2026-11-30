package com.chrishsu.taiwanDivineCha.controller;

import com.chrishsu.taiwanDivineCha.constant.Role;
import com.chrishsu.taiwanDivineCha.dto.PageResponse;
import com.chrishsu.taiwanDivineCha.dto.admin.AdminUserDto;
import com.chrishsu.taiwanDivineCha.dto.admin.UpdateRoleRequest;
import com.chrishsu.taiwanDivineCha.model.User;
import com.chrishsu.taiwanDivineCha.service.AdminUserService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

/**
 * 後台會員與權限管理 API (/api/admin/** 僅 ROLE_ADMIN)。錯誤回應由 ApiExceptionHandler 統一轉成 {message}。
 * 角色每次請求都從資料庫讀取，所以升級 / 降級在對方下一次請求就生效。
 */
@RestController
@RequestMapping("/api/admin/users")
@RequiredArgsConstructor
public class AdminUserController {

    private final AdminUserService adminUserService;

    /** 例：GET /api/admin/users?q=gmail&role=ADMIN&page=0&size=20 */
    @GetMapping
    public PageResponse<AdminUserDto> search(@AuthenticationPrincipal User admin,
                                             @RequestParam(name = "q", required = false) String keyword,
                                             @RequestParam(required = false) Role role,
                                             @RequestParam(defaultValue = "0") int page,
                                             @RequestParam(defaultValue = "20") int size) {
        return adminUserService.search(keyword, role, page, size, admin);
    }

    /** 變更其他會員的角色；不能改自己 (409)、不能讓管理員一個都不剩 (409)。 */
    @PutMapping("/{userId}/role")
    public AdminUserDto changeRole(@AuthenticationPrincipal User admin, @PathVariable Integer userId,
                                   @Valid @RequestBody UpdateRoleRequest request) {
        return adminUserService.changeRole(admin, userId, request.getRole());
    }
}
