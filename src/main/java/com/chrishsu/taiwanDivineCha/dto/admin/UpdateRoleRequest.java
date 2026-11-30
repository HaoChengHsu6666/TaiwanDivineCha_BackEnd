package com.chrishsu.taiwanDivineCha.dto.admin;

import com.chrishsu.taiwanDivineCha.constant.Role;
import jakarta.validation.constraints.NotNull;
import lombok.Data;

/** PUT /api/admin/users/{userId}/role：{"role": "ADMIN" | "USER"}。 */
@Data
public class UpdateRoleRequest {

    @NotNull(message = "請選擇角色。")
    private Role role;
}
