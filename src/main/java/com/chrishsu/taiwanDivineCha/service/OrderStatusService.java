package com.chrishsu.taiwanDivineCha.service;

import com.chrishsu.taiwanDivineCha.constant.OrderAction;
import com.chrishsu.taiwanDivineCha.model.Order;

/**
 * 訂單狀態變更的唯一入口：後台操作、逾期排程，以及未來的金流付款回呼 (呼叫 MARK_PAID) 都必須經過這裡，
 * 確保規則 (util/OrderTransitions)、時間戳記、庫存回補與異動紀錄一致。
 */
public interface OrderStatusService {

    /**
     * 執行狀態操作 (鎖定訂單列後檢查目前狀態)。
     *
     * @param trackingNumber 出貨 (SHIP) 必填
     * @param note           取消 (CANCEL) 必填，作為取消原因；其他操作選填，記在異動紀錄
     * @return 已更新的訂單 (仍在呼叫端的交易內)
     * @throws org.springframework.web.server.ResponseStatusException 404 找不到訂單、409 目前狀態不允許、400 缺少必填資料
     */
    Order apply(String orderNumber, OrderAction action, String trackingNumber, String note, OrderActor actor);
}
