package com.chrishsu.taiwanDivineCha.notification;

import com.chrishsu.taiwanDivineCha.constant.DeliveryMethod;
import com.chrishsu.taiwanDivineCha.constant.PaymentMethod;

import java.time.LocalDateTime;
import java.util.List;

/**
 * 寄信所需的訂單資料快照，在交易內建立，寄信時不再讀資料庫 (避免延遲載入與交易邊界問題)。
 * 內含個資：不可寫進 log (也不要呼叫 toString 記錄)。
 *
 * @param toEmail      收件者：會員帳號的 email (已驗證)，不是結帳時填的收件人 email
 * @param customerName 稱呼：會員姓名，未填時用收件人姓名
 * @param paid         是否已付款 (取消信據此提示退款)
 */
public record OrderMailSnapshot(
        String orderNumber,
        String toEmail,
        String customerName,
        LocalDateTime createdDate,
        DeliveryMethod deliveryMethod,
        PaymentMethod paymentMethod,
        String recipientName,
        String recipientPhone,
        String deliveryAddress,
        String pickupStoreId,
        String pickupStoreName,
        String pickupStoreAddress,
        String atmAccountLast5,
        int totalAmount,
        LocalDateTime paymentDeadline,
        String trackingNumber,
        String cancelReason,
        boolean paid,
        List<Item> items,
        Pricing pricing) {

    /** 沒有折扣明細的快照 (舊的呼叫方式)：小計 = 總金額。 */
    public OrderMailSnapshot(String orderNumber, String toEmail, String customerName, LocalDateTime createdDate,
                             DeliveryMethod deliveryMethod, PaymentMethod paymentMethod, String recipientName,
                             String recipientPhone, String deliveryAddress, String pickupStoreId, String pickupStoreName,
                             String pickupStoreAddress, String atmAccountLast5, int totalAmount,
                             LocalDateTime paymentDeadline, String trackingNumber, String cancelReason, boolean paid,
                             List<Item> items) {
        this(orderNumber, toEmail, customerName, createdDate, deliveryMethod, paymentMethod, recipientName,
                recipientPhone, deliveryAddress, pickupStoreId, pickupStoreName, pickupStoreAddress, atmAccountLast5,
                totalAmount, paymentDeadline, trackingNumber, cancelReason, paid, items,
                new Pricing(totalAmount, null, 0, null, 0, 0));
    }

    /** 金額明細：totalAmount = subtotal - promotionDiscount - couponDiscount + shippingFee。 */
    public record Pricing(int subtotal, String promotionName, int promotionDiscount, String couponCode,
                          int couponDiscount, int shippingFee) {
        boolean hasAdjustments() {
            return promotionDiscount > 0 || couponDiscount > 0 || shippingFee > 0;
        }
    }

    /** variantLabel：規格名稱，例如「150g (四兩)」(可為 null)。 */
    public record Item(String productName, String variantLabel, int unitPrice, int quantity, int subtotal) {
    }
}
