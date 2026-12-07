package com.chrishsu.taiwanDivineCha.dto;

import com.chrishsu.taiwanDivineCha.constant.DeliveryMethod;
import com.chrishsu.taiwanDivineCha.constant.PaymentMethod;
import com.chrishsu.taiwanDivineCha.constant.StoreChain;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import lombok.Data;

/**
 * POST /api/orders。商品與金額一律取自伺服器端購物車，請求只帶收件與付款資訊。
 * 依寄貨方式才需要的欄位 (宅配地址 / 取貨門市 / 轉出帳號後五碼) 由 OrderServiceImpl 檢查。
 * 不接收任何信用卡或完整銀行帳號資料。前端 checkout 的驗證規則需與這裡一致。
 */
@Data
public class CreateOrderRequest {

    public static final String MOBILE_REGEX = "^09\\d{8}$";

    @NotNull(message = "請選擇寄貨方式。")
    private DeliveryMethod deliveryMethod;

    @NotNull(message = "請選擇付款方式。")
    private PaymentMethod paymentMethod;

    @NotBlank(message = "請填寫收件人姓名。")
    @Size(max = 50, message = "收件人姓名最多 50 個字。")
    private String recipientName;

    @NotBlank(message = "請填寫收件人 Email。")
    @Email(message = "收件人 Email 格式不正確。")
    @Size(max = 100, message = "收件人 Email 最多 100 個字元。")
    private String recipientEmail;

    @NotBlank(message = "請填寫收件人手機。")
    @Pattern(regexp = MOBILE_REGEX, message = "手機號碼格式不正確，請輸入 09 開頭的 10 位數字。")
    private String recipientPhone;

    /** 宅配到府必填。 */
    @Size(max = 200, message = "宅配地址最多 200 個字。")
    private String deliveryAddress;

    /** 超商取貨必填：連鎖 (由門市選擇視窗帶入)。 */
    private StoreChain pickupStoreChain;

    /**
     * 超商取貨必填：6 位數店號。伺服器以 (連鎖, 店號) 查 StoreCatalog，門市名稱與地址一律取自目錄，
     * 不接受用戶端送來的名稱 / 地址 (避免竄改)。
     */
    @Pattern(regexp = "^\\d{6}$", message = "取貨門市資料不正確，請重新選擇門市。")
    private String pickupStoreId;

    @Size(max = 500, message = "備註最多 500 個字。")
    private String notes;

    /** ATM 轉帳必填：轉出帳號後五碼，供對帳。 */
    @Pattern(regexp = "^\\d{5}$", message = "轉出帳號後五碼需為 5 位數字。")
    private String atmAccountLast5;

    /** 優惠碼 (可省略；不分大小寫)。不能使用時下單失敗並回傳原因，不會默默忽略。 */
    @Size(max = 32, message = "優惠碼最多 32 個字元。")
    private String couponCode;
}
