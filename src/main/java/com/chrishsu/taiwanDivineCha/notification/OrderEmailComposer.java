package com.chrishsu.taiwanDivineCha.notification;

import com.chrishsu.taiwanDivineCha.config.ShopPaymentInfo;
import com.chrishsu.taiwanDivineCha.constant.DeliveryMethod;
import com.chrishsu.taiwanDivineCha.constant.PaymentMethod;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import org.springframework.web.util.HtmlUtils;

import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;

/**
 * 產生訂單通知信 (繁體中文 HTML)。純函式、不讀資料庫，方便單元測試 (OrderEmailComposerTest)。
 * 顧客輸入的內容 (姓名、地址、門市、取消原因…) 一律 HTML 跳脫，避免信件被注入 HTML。
 */
@Component
public class OrderEmailComposer {

    private static final DateTimeFormatter DATE_TIME = DateTimeFormatter.ofPattern("yyyy/MM/dd HH:mm");

    private final ShopPaymentInfo shop;
    private final String myOrdersUrl;

    public OrderEmailComposer(ShopPaymentInfo shop, @Value("${app.frontend.url}") String frontendUrl) {
        this.shop = shop;
        this.myOrdersUrl = frontendUrl + "/my-orders";
    }

    public record OrderEmail(String subject, String html) {
    }

    public OrderEmail compose(OrderNotificationType type, OrderMailSnapshot order) {
        String subject = "好神茶廠：" + type.getTitle() + "（訂單編號 " + order.orderNumber() + "）";
        StringBuilder body = new StringBuilder();
        paragraph(body, esc(order.customerName()) + " 您好，");
        switch (type) {
            case CREATED -> created(body, order);
            case PAID -> paid(body, order);
            case SHIPPED -> shipped(body, order);
            case CANCELLED -> cancelled(body, order);
        }
        paragraph(body, "<a href=\"" + esc(myOrdersUrl) + "\">前往「我的訂單」查看訂單狀態</a>");
        paragraph(body, "<small style=\"color:#777\">此信件由系統自動發送，請勿直接回覆。如有疑問，歡迎透過網站「聯絡我們」與我們聯繫。</small>"
                + "<br>好神茶廠 客服團隊");
        String html = "<html><body style=\"font-family:sans-serif;line-height:1.6;color:#333\">" + body + "</body></html>";
        return new OrderEmail(subject, html);
    }

    // ---- 各事件內容 ----

    private void created(StringBuilder body, OrderMailSnapshot order) {
        paragraph(body, "感謝您的訂購！您的訂單已成立，內容如下：");
        orderSummary(body, order);
        itemTable(body, order);
        if (order.paymentMethod() == PaymentMethod.ATM_TRANSFER) {
            String deadline = order.paymentDeadline() != null
                    ? "請於 <strong>" + format(order.paymentDeadline()) + "</strong> 前"
                    : "請";
            paragraph(body, "<strong>付款方式：ATM 轉帳</strong><br>"
                    + deadline + "轉帳 <strong>" + money(order.totalAmount()) + "</strong> 至以下帳戶，逾期未付款的訂單將自動取消：<br>"
                    + "收款銀行：" + esc(shop.getBankCode()) + " (" + esc(shop.getBankName()) + ")<br>"
                    + "收款帳號：" + esc(shop.getAccountNumber()) + "<br>"
                    + "戶名：" + esc(shop.getAccountName()) + "<br>"
                    + "您登記的轉出帳號後五碼：" + esc(order.atmAccountLast5()));
            paragraph(body, "我們確認入帳後會寄信通知您，並盡快安排出貨。");
        } else if (order.paymentMethod() == PaymentMethod.CREDIT_CARD) {
            String deadline = order.paymentDeadline() != null
                    ? "請於 <strong>" + format(order.paymentDeadline()) + "</strong> 前" : "請";
            paragraph(body, "<strong>付款方式：信用卡 (綠界)</strong><br>"
                    + "若尚未完成付款，" + deadline + "至「我的訂單」或訂單頁面點選「前往付款」，逾期未付款的訂單將自動取消。"
                    + "完成付款後會再寄信通知您。");
        } else {
            paragraph(body, "<strong>付款方式：超商取貨付款</strong><br>"
                    + "商品送達「" + esc(order.pickupStoreName()) + "」後，請於 " + shop.getPickupPaymentDays()
                    + " 日內至門市付款 <strong>" + money(order.totalAmount()) + "</strong> 並取貨。出貨時會再寄信通知您。");
        }
    }

    private void paid(StringBuilder body, OrderMailSnapshot order) {
        paragraph(body, "我們已確認收到您的款項 <strong>" + money(order.totalAmount())
                + "</strong>，將盡快為您安排出貨，出貨時會再寄信通知您。");
        orderSummary(body, order);
        itemTable(body, order);
    }

    private void shipped(StringBuilder body, OrderMailSnapshot order) {
        paragraph(body, "您的訂單已出貨！");
        String tracking = order.trackingNumber() != null ? esc(order.trackingNumber()) : "—";
        if (order.deliveryMethod() == DeliveryMethod.STORE_PICKUP) {
            paragraph(body, "物流單號：<strong>" + tracking + "</strong><br>"
                    + "取貨門市：" + storeLabel(order) + " (" + esc(order.pickupStoreAddress()) + ")<br>"
                    + "商品送達門市後，請於 " + shop.getPickupPaymentDays() + " 日內至門市付款 <strong>"
                    + money(order.totalAmount()) + "</strong> 並取貨，逾期未取貨的商品將退回。");
        } else {
            paragraph(body, "物流單號：<strong>" + tracking + "</strong><br>"
                    + "宅配地址：" + esc(order.deliveryAddress()) + "<br>"
                    + "收件人：" + esc(order.recipientName()) + " / " + esc(order.recipientPhone()));
        }
        itemTable(body, order);
    }

    private void cancelled(StringBuilder body, OrderMailSnapshot order) {
        paragraph(body, "您的訂單已取消。");
        paragraph(body, "取消原因：" + (order.cancelReason() != null ? esc(order.cancelReason()) : "—"));
        if (order.paid() && order.paymentMethod() == PaymentMethod.CREDIT_CARD) {
            paragraph(body, "您以信用卡支付的款項 <strong>" + money(order.totalAmount())
                    + "</strong> 將退回原信用卡，實際入帳時間依發卡銀行作業而定。");
        } else if (order.paid()) {
            paragraph(body, "您已支付的款項 <strong>" + money(order.totalAmount())
                    + "</strong>，我們將盡快與您聯繫辦理退款。");
        }
        orderSummary(body, order);
        itemTable(body, order);
    }

    // ---- 共用區塊 ----

    private void orderSummary(StringBuilder body, OrderMailSnapshot order) {
        StringBuilder s = new StringBuilder()
                .append("訂單編號：").append(esc(order.orderNumber())).append("<br>");
        if (order.createdDate() != null) {
            s.append("下單時間：").append(format(order.createdDate())).append("<br>");
        }
        s.append("寄貨方式：").append(deliveryLabel(order.deliveryMethod())).append("<br>")
                .append("收件人：").append(esc(order.recipientName())).append(" / ").append(esc(order.recipientPhone()));
        if (order.deliveryMethod() == DeliveryMethod.STORE_PICKUP) {
            s.append("<br>取貨門市：").append(storeLabel(order))
                    .append(" (").append(esc(order.pickupStoreAddress())).append(")");
        } else {
            s.append("<br>宅配地址：").append(esc(order.deliveryAddress()));
        }
        paragraph(body, s.toString());
    }

    private void itemTable(StringBuilder body, OrderMailSnapshot order) {
        String cell = "style=\"padding:4px 8px;border-bottom:1px solid #eee;text-align:left\"";
        body.append("<table style=\"border-collapse:collapse\"><tr>")
                .append("<th ").append(cell).append(">商品</th><th ").append(cell).append(">單價</th>")
                .append("<th ").append(cell).append(">數量</th><th ").append(cell).append(">小計</th></tr>");
        for (OrderMailSnapshot.Item item : order.items()) {
            body.append("<tr><td ").append(cell).append(">").append(esc(item.productName()));
            if (item.variantLabel() != null) {
                body.append("（").append(esc(item.variantLabel())).append("）"); // 規格名稱由後台輸入，同樣要跳脫
            }
            body.append("</td>")
                    .append("<td ").append(cell).append(">").append(money(item.unitPrice())).append("</td>")
                    .append("<td ").append(cell).append(">").append(item.quantity()).append("</td>")
                    .append("<td ").append(cell).append(">").append(money(item.subtotal())).append("</td></tr>");
        }
        body.append("</table>");
        OrderMailSnapshot.Pricing pricing = order.pricing();
        if (pricing != null && pricing.hasAdjustments()) {
            StringBuilder s = new StringBuilder("商品小計：").append(money(pricing.subtotal()));
            if (pricing.promotionDiscount() > 0) {
                s.append("<br>優惠「").append(esc(pricing.promotionName())).append("」：-").append(money(pricing.promotionDiscount()));
            }
            if (pricing.couponDiscount() > 0) {
                s.append("<br>優惠碼 ").append(esc(pricing.couponCode())).append("：-").append(money(pricing.couponDiscount()));
            }
            s.append("<br>運費：").append(pricing.shippingFee() > 0 ? money(pricing.shippingFee()) : "免運");
            paragraph(body, s.toString());
        }
        paragraph(body, "<strong>總金額：" + money(order.totalAmount()) + "</strong>");
    }

    /** 門市名稱 + 店號，例如「7-ELEVEN 博愛門市（店號 109220）」(舊訂單可能沒有店號)。 */
    private static String storeLabel(OrderMailSnapshot order) {
        String name = esc(order.pickupStoreName());
        return order.pickupStoreId() != null ? name + "（店號 " + esc(order.pickupStoreId()) + "）" : name;
    }

    private static void paragraph(StringBuilder body, String html) {
        body.append("<p>").append(html).append("</p>");
    }

    private static String deliveryLabel(DeliveryMethod method) {
        return method == DeliveryMethod.STORE_PICKUP ? "超商取貨" : "宅配到府";
    }

    private static String money(int amount) {
        return String.format("NT$ %,d", amount);
    }

    private static String format(LocalDateTime time) {
        return time.format(DATE_TIME);
    }

    private static String esc(String value) {
        return value == null ? "" : HtmlUtils.htmlEscape(value, "UTF-8");
    }
}
