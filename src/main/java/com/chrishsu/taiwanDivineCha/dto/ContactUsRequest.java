package com.chrishsu.taiwanDivineCha.dto;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.Size;
import lombok.Data;

import java.time.LocalDate;

/**
 * 「聯絡我們」表單的請求 DTO (公開端點，不需登入)。
 * 刻意不含 id 等由伺服器決定的欄位，避免用戶端覆寫既有資料 (mass assignment)。
 * 長度上限對應 resources/sql/contact_us.sql。
 */
@Data
public class ContactUsRequest {

    @NotBlank(message = "請選擇詢問項目")
    @Size(max = 255, message = "詢問項目過長")
    private String inquiryItem;

    /** 選填：表單也收一般顧客的訂單、退換貨與商品問題，不一定有公司名稱。 */
    @Size(max = 255, message = "公司名稱過長")
    private String companyName;

    @NotBlank(message = "請填寫聯絡人")
    @Size(max = 255, message = "聯絡人過長")
    private String contactPerson;

    @NotBlank(message = "請填寫聯絡電話")
    @Pattern(regexp = "^[0-9+()# -]{6,50}$", message = "聯絡電話格式不正確")
    private String contactPhone;

    @NotBlank(message = "請填寫電子郵件")
    @Email(message = "電子郵件格式不正確")
    @Size(max = 255, message = "電子郵件過長")
    private String email;

    @PositiveOrZero(message = "預估數量不可為負數")
    @Max(value = 1_000_000, message = "預估數量過大")
    private Integer estimatedQuantity;

    @Size(max = 100, message = "預算欄位過長")
    private String budgetPerUnit;

    private LocalDate deliveryDate;

    @Size(max = 2000, message = "備註最多 2000 字")
    private String remarks;
}
