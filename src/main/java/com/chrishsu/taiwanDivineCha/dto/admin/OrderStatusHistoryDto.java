package com.chrishsu.taiwanDivineCha.dto.admin;

import com.chrishsu.taiwanDivineCha.constant.OrderActorType;
import com.chrishsu.taiwanDivineCha.constant.OrderStatus;
import lombok.Data;

import java.time.LocalDateTime;

/** 訂單狀態異動紀錄 (只在後台顯示；備註可能是內部對帳資訊)。 */
@Data
public class OrderStatusHistoryDto {
    private OrderStatus fromStatus;
    private OrderStatus toStatus;
    private OrderActorType actorType;
    /** 執行者 email；系統排程為 null。 */
    private String actorEmail;
    private String note;
    private LocalDateTime createdDate;
}
