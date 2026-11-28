package com.chrishsu.taiwanDivineCha.dto.admin;

import com.chrishsu.taiwanDivineCha.constant.OrderAction;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.Data;

/**
 * POST /api/admin/orders/{orderNumber}/actions。
 * 出貨 (SHIP) 必填 trackingNumber；取消 (CANCEL) 必填 note 作為取消原因 (會顯示給顧客)。
 */
@Data
public class OrderActionRequest {

    @NotNull(message = "請選擇要執行的操作。")
    private OrderAction action;

    @Size(max = 50, message = "物流單號最多 50 個字元。")
    private String trackingNumber;

    @Size(max = 200, message = "備註最多 200 個字。")
    private String note;
}
