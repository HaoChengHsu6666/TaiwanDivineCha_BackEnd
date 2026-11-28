package com.chrishsu.taiwanDivineCha.dto;

import com.chrishsu.taiwanDivineCha.constant.Role;
import lombok.Data;
import java.time.LocalDate;

@Data
public class UserProfileDto {
    private String email;
    private String name;
    private String mobile;
    private LocalDate birth;
    private Boolean isProfileCompleted;
    /** 唯讀：回應時帶出 (前端據此顯示後台入口)；PUT 時忽略，角色只能由資料庫調整。 */
    private Role role;
}
