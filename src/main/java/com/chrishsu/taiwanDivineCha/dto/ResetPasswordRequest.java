package com.chrishsu.taiwanDivineCha.dto;

import com.chrishsu.taiwanDivineCha.constant.PasswordPolicy;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import lombok.Data;

/** POST /api/auth/reset-password：忘記密碼的重設，以及新註冊帳號的首次設定密碼 (兩者共用)。 */
@Data
public class ResetPasswordRequest {
  @NotBlank(message = "連結無效，請使用「忘記密碼」重新申請。")
  private String token;

  @NotBlank(message = "請輸入新密碼。")
  @Pattern(regexp = PasswordPolicy.REGEX, message = PasswordPolicy.MESSAGE) // 規則見 PasswordPolicy (含長度 8–64)
  private String newPassword;
}
