package com.chrishsu.taiwanDivineCha.constant;

/**
 * 付款方式。伺服器不經手任何卡號 / 帳號資料：
 * 信用卡一律導向金流 (綠界) 的付款頁輸入，本站只收到付款結果通知。
 */
public enum PaymentMethod {
    ATM_TRANSFER, // ATM 轉帳 (宅配到府)：顧客只提供轉出帳號後五碼供對帳
    PAY_AT_PICKUP, // 超商取貨付款
    CREDIT_CARD    // 信用卡 (宅配到府；導向綠界付款頁，目前為模擬金流，見 payment/ 套件)
}
