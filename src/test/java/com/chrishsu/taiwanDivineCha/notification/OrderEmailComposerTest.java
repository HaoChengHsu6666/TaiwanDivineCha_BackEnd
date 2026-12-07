package com.chrishsu.taiwanDivineCha.notification;

import com.chrishsu.taiwanDivineCha.config.ShopPaymentInfo;
import com.chrishsu.taiwanDivineCha.constant.DeliveryMethod;
import com.chrishsu.taiwanDivineCha.constant.PaymentMethod;
import org.junit.jupiter.api.Test;

import java.time.LocalDateTime;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** 訂單通知信內容 (純單元測試，不啟動 Spring)。 */
class OrderEmailComposerTest {

    private static final LocalDateTime CREATED = LocalDateTime.of(2026, 11, 29, 10, 30);
    private static final LocalDateTime DEADLINE = CREATED.plusDays(3);

    private final OrderEmailComposer composer = new OrderEmailComposer(
            new ShopPaymentInfo("013", "國泰世華", "XXXXXXXX9876", "好神茶廠股份有限公司", 3),
            "http://localhost:4200");

    private static OrderMailSnapshot home(LocalDateTime deadline, String tracking, String cancelReason, boolean paid) {
        return new OrderMailSnapshot("20261129123456", "member@example.com", "王小明", CREATED,
                DeliveryMethod.HOME_DELIVERY, PaymentMethod.ATM_TRANSFER, "王小明", "0912345678",
                "台北市信義區市府路1號", null, null, null, "12345", 2401, deadline, tracking, cancelReason, paid,
                List.of(new OrderMailSnapshot.Item("凍頂烏龍", "600g (一斤)", 1000, 2, 2000),
                        new OrderMailSnapshot.Item("杉林溪青", "300g (半斤)", 401, 1, 401)));
    }

    private static OrderMailSnapshot pickup(String tracking) {
        return new OrderMailSnapshot("20261129654321", "member@example.com", "陳小華", CREATED,
                DeliveryMethod.STORE_PICKUP, PaymentMethod.PAY_AT_PICKUP, "陳小華", "0987654321",
                null, "109220", "7-ELEVEN 博愛門市", "台北市中正區博愛路40號", null, 250, null, tracking, null, false,
                List.of(new OrderMailSnapshot.Item("凍頂烏龍", "150g (四兩)", 250, 1, 250)));
    }

    @Test
    void createdAtmEmailHasItemsTotalBankAccountAndDeadline() {
        OrderEmailComposer.OrderEmail email = composer.compose(OrderNotificationType.CREATED, home(DEADLINE, null, null, false));

        assertThat(email.subject()).isEqualTo("好神茶廠：訂單成立通知（訂單編號 20261129123456）");
        assertThat(email.html())
                .contains("王小明 您好")
                .contains("凍頂烏龍（600g (一斤)）", "NT$ 1,000", "NT$ 2,000", "杉林溪青（300g (半斤)）")
                .contains("總金額：NT$ 2,401")
                .contains("請於 <strong>2026/12/02 10:30</strong> 前轉帳 <strong>NT$ 2,401</strong>")
                .contains("013 (國泰世華)", "XXXXXXXX9876", "好神茶廠股份有限公司", "12345")
                .contains("逾期未付款的訂單將自動取消")
                .contains("http://localhost:4200/my-orders");
    }

    @Test
    void createdPickupEmailExplainsPayingAtTheStore() {
        OrderEmailComposer.OrderEmail email = composer.compose(OrderNotificationType.CREATED, pickup(null));

        assertThat(email.html())
                .contains("超商取貨付款", "7-ELEVEN 博愛門市", "3 日內至門市付款 <strong>NT$ 250</strong>")
                .contains("取貨門市：7-ELEVEN 博愛門市（店號 109220） (台北市中正區博愛路40號)")
                .doesNotContain("XXXXXXXX9876"); // 不需要匯款資訊
    }

    @Test
    void paidEmailConfirmsTheAmount() {
        OrderEmailComposer.OrderEmail email = composer.compose(OrderNotificationType.PAID, home(null, null, null, true));

        assertThat(email.subject()).contains("付款確認通知");
        assertThat(email.html()).contains("已確認收到您的款項 <strong>NT$ 2,401</strong>");
    }

    @Test
    void shippedEmailsIncludeTrackingNumber() {
        assertThat(composer.compose(OrderNotificationType.SHIPPED, home(null, "TW123456789", null, true)).html())
                .contains("物流單號：<strong>TW123456789</strong>", "台北市信義區市府路1號");

        OrderEmailComposer.OrderEmail pickupEmail = composer.compose(OrderNotificationType.SHIPPED, pickup("711-PKG-001"));
        assertThat(pickupEmail.subject()).contains("出貨通知");
        assertThat(pickupEmail.html())
                .contains("711-PKG-001", "7-ELEVEN 博愛門市（店號 109220）", "3 日內至門市付款", "逾期未取貨");
    }

    @Test
    void cancelledEmailShowsReasonAndMentionsRefundOnlyWhenPaid() {
        OrderEmailComposer.OrderEmail unpaid = composer.compose(OrderNotificationType.CANCELLED,
                home(null, null, "逾期未付款，系統自動取消。", false));
        assertThat(unpaid.subject()).contains("訂單取消通知");
        assertThat(unpaid.html()).contains("取消原因：逾期未付款，系統自動取消。").doesNotContain("退款");

        assertThat(composer.compose(OrderNotificationType.CANCELLED, home(null, null, "缺貨", true)).html())
                .contains("取消原因：缺貨", "辦理退款");
    }

    @Test
    void customerInputIsHtmlEscaped() {
        OrderMailSnapshot order = new OrderMailSnapshot("20261129000001", "member@example.com",
                "<script>alert(1)</script>", CREATED, DeliveryMethod.HOME_DELIVERY, PaymentMethod.ATM_TRANSFER,
                "<b>收件人</b>", "0912345678", "<img src=x onerror=alert(1)>", null, null, null, "12345", 100,
                DEADLINE, null, "<a href=\"http://evil\">點我</a>", false, List.of());

        String created = composer.compose(OrderNotificationType.CREATED, order).html();
        String cancelled = composer.compose(OrderNotificationType.CANCELLED, order).html();

        assertThat(created).doesNotContain("<script>", "<b>收件人</b>", "<img").contains("&lt;script&gt;");
        assertThat(cancelled).doesNotContain("<a href=\"http://evil\">").contains("&lt;a href=");
    }

    /** 有促銷 / 優惠碼時列出金額明細；總金額是折扣後的實付金額。 */
    @Test
    void discountBreakdownIsListedAboveTheTotal() {
        OrderMailSnapshot base = home(DEADLINE, null, null, false);
        OrderMailSnapshot discounted = new OrderMailSnapshot(base.orderNumber(), base.toEmail(), base.customerName(),
                base.createdDate(), base.deliveryMethod(), base.paymentMethod(), base.recipientName(),
                base.recipientPhone(), base.deliveryAddress(), null, null, null, base.atmAccountLast5(), 2101,
                base.paymentDeadline(), null, null, false, base.items(),
                new OrderMailSnapshot.Pricing(2401, "品茗<三件組>", 200, "TEA100", 100, 0));
        String html = composer.compose(OrderNotificationType.CREATED, discounted).html();
        assertThat(html)
                .contains("商品小計：NT$ 2,401")
                .contains("優惠「品茗&lt;三件組&gt;」：-NT$ 200") // 名稱由後台輸入：跳脫
                .contains("優惠碼 TEA100：-NT$ 100")
                .contains("運費：免運")
                .contains("總金額：NT$ 2,101");
        // 沒有折扣的訂單維持原樣
        assertThat(composer.compose(OrderNotificationType.CREATED, base).html()).doesNotContain("商品小計");
    }
}
