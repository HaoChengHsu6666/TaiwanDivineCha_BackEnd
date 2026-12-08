package com.chrishsu.taiwanDivineCha.dto.admin;

import jakarta.validation.constraints.NotNull;
import lombok.Data;

/** PATCH …/{id}/active：啟用 (true) / 停用 (false)。 */
@Data
public class ActiveRequest {

    @NotNull(message = "請指定啟用或停用。")
    private Boolean active;
}
