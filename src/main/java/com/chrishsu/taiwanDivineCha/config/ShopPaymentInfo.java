package com.chrishsu.taiwanDivineCha.config;

import lombok.Getter;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/**
 * 本店收款資訊，用於訂單通知信的付款說明。
 * 預設值是遮蔽過的示範帳號 (與前端 core/constants/shop-payment.ts 相同)，正式上線前兩邊都要換成實際收款帳戶；
 * 後端可用環境變數 SHOP_ATM_BANK_CODE / SHOP_ATM_BANK_NAME / SHOP_ATM_ACCOUNT_NUMBER / SHOP_ATM_ACCOUNT_NAME 覆寫。
 */
@Getter
@Component
public class ShopPaymentInfo {

    private final String bankCode;
    private final String bankName;
    private final String accountNumber;
    private final String accountName;
    /** 超商取貨付款：商品到店後幾天內取貨 (前端 PICKUP_PAYMENT_DAYS)。 */
    private final int pickupPaymentDays;

    public ShopPaymentInfo(@Value("${SHOP_ATM_BANK_CODE:013}") String bankCode,
                           @Value("${SHOP_ATM_BANK_NAME:國泰世華}") String bankName,
                           @Value("${SHOP_ATM_ACCOUNT_NUMBER:XXXXXXXX9876}") String accountNumber,
                           @Value("${SHOP_ATM_ACCOUNT_NAME:好神茶廠股份有限公司}") String accountName,
                           @Value("${SHOP_PICKUP_PAYMENT_DAYS:3}") int pickupPaymentDays) {
        this.bankCode = bankCode;
        this.bankName = bankName;
        this.accountNumber = accountNumber;
        this.accountName = accountName;
        this.pickupPaymentDays = pickupPaymentDays;
    }
}
