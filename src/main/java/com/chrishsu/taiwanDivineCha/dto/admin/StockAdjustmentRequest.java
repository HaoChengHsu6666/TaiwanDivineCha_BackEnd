package com.chrishsu.taiwanDivineCha.dto.admin;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.Data;

/** POST /api/admin/variants/{id}/stock：規格庫存增減量 (入庫為正、盤損 / 報廢為負)，不可為 0；note 會記入庫存帳。 */
@Data
public class StockAdjustmentRequest {

    @NotNull(message = "請填寫調整數量。")
    @Min(value = -100_000, message = "單次調整不可超過 100,000。")
    @Max(value = 100_000, message = "單次調整不可超過 100,000。")
    private Integer delta;

    @Size(max = 200, message = "備註最多 200 個字。")
    private String note;
}
