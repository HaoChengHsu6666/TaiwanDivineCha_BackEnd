package com.chrishsu.taiwanDivineCha.dto;

import jakarta.validation.constraints.Size;
import lombok.Data;

/**
 * POST /api/orders/{orderNumber}/cancel (顧客自行取消)。body 可省略；原因空白時使用「顧客自行取消訂單」。
 * 原因會顯示在我的訂單與取消通知信 (信件內容會 HTML 跳脫)。
 */
@Data
public class CancelOrderRequest {

    @Size(max = 200, message = "取消原因最多 200 個字。")
    private String reason;
}
