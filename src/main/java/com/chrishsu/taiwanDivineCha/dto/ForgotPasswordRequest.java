package com.chrishsu.taiwanDivineCha.dto;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import lombok.Data;

  @Data
  public class ForgotPasswordRequest {
    @NotBlank(message = "請輸入電子郵件。")
    @Email(message = "電子郵件格式不正確。")
    private String email;
  }


