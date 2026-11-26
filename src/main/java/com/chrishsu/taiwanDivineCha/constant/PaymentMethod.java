package com.chrishsu.taiwanDivineCha.constant;

/**
 * 付款方式。目前只有離線付款，伺服器不經手任何卡號 / 帳號資料。
 * 信用卡需等串接金流 (例如綠界) 後，以導向金流頁面的方式新增，不可在本站表單收卡號。
 */
public enum PaymentMethod {
    ATM_TRANSFER, // ATM 轉帳 (宅配到府)：顧客只提供轉出帳號後五碼供對帳
    PAY_AT_PICKUP // 超商取貨付款
}
