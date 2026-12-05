package com.chrishsu.taiwanDivineCha.dto.admin;

import com.chrishsu.taiwanDivineCha.constant.InventoryReason;

import java.time.LocalDateTime;

/** 庫存異動紀錄 (GET /api/admin/variants/{id}/movements)。reasonLabel 為中文原因。 */
public record InventoryMovementDto(Long id, int delta, int stockAfter, InventoryReason reason, String reasonLabel,
                                   String orderNumber, Integer actorUserId, String note, LocalDateTime createdDate) {
}
