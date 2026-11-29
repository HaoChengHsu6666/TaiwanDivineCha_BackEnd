package com.chrishsu.taiwanDivineCha.dto.admin;

import jakarta.validation.constraints.NotNull;
import lombok.Data;

/** PUT /api/admin/products/{id}/active：上架 (true) / 下架 (false)。 */
@Data
public class ProductActiveRequest {

    @NotNull(message = "請指定上架或下架。")
    private Boolean active;
}
