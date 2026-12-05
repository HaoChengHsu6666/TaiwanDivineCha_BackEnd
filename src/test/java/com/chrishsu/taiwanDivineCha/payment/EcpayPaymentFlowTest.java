package com.chrishsu.taiwanDivineCha.payment;

import com.chrishsu.taiwanDivineCha.constant.OrderActorType;
import com.chrishsu.taiwanDivineCha.constant.OrderStatus;
import com.chrishsu.taiwanDivineCha.constant.Role;
import com.chrishsu.taiwanDivineCha.model.Order;
import com.chrishsu.taiwanDivineCha.payment.ecpay.CheckMacValue;
import com.chrishsu.taiwanDivineCha.payment.ecpay.EcpayProperties;
import com.chrishsu.taiwanDivineCha.repository.*;
import com.chrishsu.taiwanDivineCha.security.JwtUtil;
import com.chrishsu.taiwanDivineCha.service.EmailService;
import com.chrishsu.taiwanDivineCha.support.OrderFixtures;
import com.jayway.jsonpath.JsonPath;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.http.MediaType;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static com.chrishsu.taiwanDivineCha.support.OrderFixtures.authed;
import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/**
 * 模擬綠界信用卡：建立信用卡訂單 → 取得已簽章付款表單 → 付款結果通知 (冪等 1|OK) → 已付款；
 * 取消已付款訂單 → REFUNDED + 交易退款；付款晚於取消 → 自動退款；模擬付款頁。
 */
@SpringBootTest
@AutoConfigureMockMvc
class EcpayPaymentFlowTest {

    private static final String TEA = "test-ecpay-oolong";
    static final String CARD_ORDER = """
            {"deliveryMethod":"HOME_DELIVERY","paymentMethod":"CREDIT_CARD",
             "recipientName":"王小明","recipientEmail":"buyer@example.com","recipientPhone":"0912345678",
             "deliveryAddress":"台北市信義區市府路1號","atmAccountLast5":"99999"}
            """;

    @MockBean private EmailService emailService;
    @Autowired private MockMvc mockMvc;
    @Autowired private UserRepository userRepository;
    @Autowired private CartRepository cartRepository;
    @Autowired private OrderRepository orderRepository;
    @Autowired private OrderStatusHistoryRepository historyRepository;
    @Autowired private ProductRepository productRepository;
    @Autowired private ProductVariantRepository variantRepository;
    @Autowired private InventoryMovementRepository movementRepository;
    @Autowired private PaymentTransactionRepository transactionRepository;
    @Autowired private PasswordEncoder passwordEncoder;
    @Autowired private JwtUtil jwtUtil;
    @Autowired private EcpayProperties ecpay;
    @Autowired private EcpayPaymentService paymentService;
    @Autowired private com.chrishsu.taiwanDivineCha.service.impl.OrderExpiryService orderExpiryService;
    @Autowired private org.springframework.jdbc.core.JdbcTemplate jdbcTemplate;
    @Autowired private org.springframework.transaction.support.TransactionTemplate transactionTemplate;

    private OrderFixtures fixtures;
    private String memberToken;
    private String otherToken;
    private String adminToken;

    @BeforeEach
    void setUp() {
        fixtures = new OrderFixtures(mockMvc, userRepository, cartRepository, orderRepository, productRepository,
                passwordEncoder, jwtUtil, variantRepository, movementRepository);
        cleanUp();
        memberToken = fixtures.tokenFor(fixtures.saveUser("member@example.com", Role.USER));
        otherToken = fixtures.tokenFor(fixtures.saveUser("other@example.com", Role.USER));
        adminToken = fixtures.tokenFor(fixtures.saveUser("admin@example.com", Role.ADMIN));
        fixtures.saveProduct(TEA, "測試烏龍", 1000, 10);
    }

    @AfterEach
    void cleanUp() {
        fixtures.cleanUp(List.of(TEA));
    }

    @Test
    void cardOrderIsPaidByTheGatewayNotifyExactlyOnce() throws Exception {
        String orderNumber = fixtures.placeOrder(memberToken, CARD_ORDER, TEA, 2);
        Order created = reload(orderNumber);
        assertThat(created.getStatus()).isEqualTo(OrderStatus.PENDING_PAYMENT);
        assertThat(created.getAtmAccountLast5()).as("card orders keep no ATM digits").isNull();

        Map<String, String> form = checkout(orderNumber, memberToken);
        assertThat(form.get("MerchantTradeNo")).isEqualTo(orderNumber + "T1");
        assertThat(form.get("TotalAmount")).isEqualTo("2000");
        assertThat(form.get("ChoosePayment")).isEqualTo("Credit");
        assertThat(form.get("ReturnURL")).isEqualTo("http://localhost:8080/api/payments/ecpay/notify");
        assertThat(CheckMacValue.verifySha256(form, ecpay.getHashKey(), ecpay.getHashIv())).isTrue();

        Map<String, String> paid = gatewayNotify(form.get("MerchantTradeNo"), "1", "2000", "T-001");
        notify(paid).andExpect(content().string("1|OK"));
        Order order = reload(orderNumber);
        assertThat(order.getStatus()).isEqualTo(OrderStatus.PAID);
        assertThat(order.getPaidAt()).isNotNull();
        long historyRows = historyRepository.findByOrderOrderByHistoryIdAsc(order).size();
        assertThat(historyRepository.findByOrderOrderByHistoryIdAsc(order).get((int) historyRows - 1).getActorType())
                .isEqualTo(OrderActorType.SYSTEM);

        // 綠界重送同一通知：仍回 1|OK，不重複處理
        notify(paid).andExpect(content().string("1|OK"));
        notify(paid).andExpect(content().string("1|OK"));
        assertThat(historyRepository.findByOrderOrderByHistoryIdAsc(reload(orderNumber))).hasSize((int) historyRows);
        PaymentTransaction tx = transactionRepository.findByProviderAndMerchantTradeNo("ECPAY", orderNumber + "T1")
                .orElseThrow();
        assertThat(tx.getStatus()).isEqualTo(PaymentStatus.PAID);
        assertThat(tx.getTradeNo()).isEqualTo("T-001");

        // 已付款：不能再前往付款
        mockMvc.perform(authed(post("/api/payments/ecpay/checkout/" + orderNumber), memberToken))
                .andExpect(status().isConflict());
    }

    @Test
    void forgedOrMismatchedNotificationsAreRejected() throws Exception {
        String orderNumber = fixtures.placeOrder(memberToken, CARD_ORDER, TEA, 1);
        String tradeNo = checkout(orderNumber, memberToken).get("MerchantTradeNo");

        Map<String, String> forged = gatewayNotify(tradeNo, "1", "1000", "T-X");
        forged.put("TradeAmt", "1"); // 竄改後簽章不符
        notify(forged).andExpect(content().string("0|CheckMacValueError"));

        notify(gatewayNotify(tradeNo, "1", "1", "T-Y")).andExpect(content().string("0|AmountMismatch"));
        notify(gatewayNotify("20990101000000T1", "1", "1000", "T-Z")).andExpect(content().string("0|UnknownTrade"));
        assertThat(reload(orderNumber).getStatus()).isEqualTo(OrderStatus.PENDING_PAYMENT);
    }

    @Test
    void failedPaymentCanBeRetriedWithANewTrade() throws Exception {
        String orderNumber = fixtures.placeOrder(memberToken, CARD_ORDER, TEA, 1);
        String first = checkout(orderNumber, memberToken).get("MerchantTradeNo");
        notify(gatewayNotify(first, "10100058", "1000", "T-F")).andExpect(content().string("1|OK"));
        assertThat(reload(orderNumber).getStatus()).isEqualTo(OrderStatus.PENDING_PAYMENT);

        String second = checkout(orderNumber, memberToken).get("MerchantTradeNo");
        assertThat(second).isEqualTo(orderNumber + "T2");
        notify(gatewayNotify(second, "1", "1000", "T-S")).andExpect(content().string("1|OK"));
        assertThat(reload(orderNumber).getStatus()).isEqualTo(OrderStatus.PAID);
        assertThat(transactionRepository.findByProviderAndMerchantTradeNo("ECPAY", first).orElseThrow().getStatus())
                .isEqualTo(PaymentStatus.FAILED);
    }

    @Test
    void cancellingAPaidCardOrderRefundsIt() throws Exception {
        String orderNumber = fixtures.placeOrder(memberToken, CARD_ORDER, TEA, 3);
        String tradeNo = checkout(orderNumber, memberToken).get("MerchantTradeNo");
        notify(gatewayNotify(tradeNo, "1", "3000", "T-R")).andExpect(content().string("1|OK"));
        assertThat(fixtures.stockOf(TEA)).isEqualTo(7);

        mockMvc.perform(authed(post("/api/admin/orders/" + orderNumber + "/actions"), adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"action\":\"CANCEL\",\"note\":\"缺貨\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.order.status").value("REFUNDED"))
                .andExpect(jsonPath("$.order.refundedAt").isNotEmpty())
                .andExpect(jsonPath("$.payments[0].status").value("REFUNDED"))
                .andExpect(jsonPath("$.allowedActions").isEmpty());
        assertThat(fixtures.stockOf(TEA)).isEqualTo(10);
        assertThat(fixtures.ledgerSumOf(TEA)).as("sale + restore net to zero").isZero();
    }

    @Test
    void paymentArrivingAfterCancellationIsRefundedAndTheOrderStaysCancelled() throws Exception {
        String orderNumber = fixtures.placeOrder(memberToken, CARD_ORDER, TEA, 1);
        String tradeNo = checkout(orderNumber, memberToken).get("MerchantTradeNo");
        mockMvc.perform(authed(post("/api/orders/" + orderNumber + "/cancel"), memberToken))
                .andExpect(status().isOk());

        notify(gatewayNotify(tradeNo, "1", "1000", "T-L")).andExpect(content().string("1|OK"));
        assertThat(reload(orderNumber).getStatus()).isEqualTo(OrderStatus.CANCELLED);
        assertThat(transactionRepository.findByProviderAndMerchantTradeNo("ECPAY", tradeNo).orElseThrow().getStatus())
                .isEqualTo(PaymentStatus.REFUNDED);
    }

    /**
     * 同一個持久化內容 (open-in-view、或處理過程中較早的查詢) 已經載入過這筆訂單時，SELECT ... FOR UPDATE 會回傳
     * 那份舊的實體而不會更新它。付款通知必須以鎖定後的最新狀態判斷：期間被取消的訂單不可被「標記已付款」覆蓋。
     */
    @Test
    void notifyDecidesOnTheLockedRowNotOnAStaleCopy() throws Exception {
        String orderNumber = fixtures.placeOrder(memberToken, CARD_ORDER, TEA, 2);
        String tradeNo = checkout(orderNumber, memberToken).get("MerchantTradeNo");
        java.util.concurrent.ExecutorService other = java.util.concurrent.Executors.newSingleThreadExecutor();
        try {
            String reply = transactionTemplate.execute(status -> {
                // 先讀到「待付款」(未鎖定)，就像 OSIV 下同一請求裡較早的讀取
                assertThat(orderRepository.findByOrderNumber(orderNumber).orElseThrow().getStatus())
                        .isEqualTo(OrderStatus.PENDING_PAYMENT);
                try { // 這時顧客在另一個交易取消了訂單 (回補庫存)
                    other.submit(() -> mockMvc.perform(authed(post("/api/orders/" + orderNumber + "/cancel"),
                            memberToken)).andExpect(status().isOk())).get();
                } catch (Exception e) {
                    throw new IllegalStateException(e);
                }
                return paymentService.handleNotify(gatewayNotify(tradeNo, "1", "2000", "T-STALE"));
            });
            assertThat(reply).isEqualTo("1|OK");
        } finally {
            other.shutdownNow();
        }
        assertThat(reload(orderNumber).getStatus()).isEqualTo(OrderStatus.CANCELLED);
        assertThat(transactionRepository.findByProviderAndMerchantTradeNo("ECPAY", tradeNo).orElseThrow().getStatus())
                .as("the late payment is refunded, not booked onto a cancelled order").isEqualTo(PaymentStatus.REFUNDED);
        assertThat(fixtures.stockOf(TEA)).isEqualTo(10);
    }

    /** 信用卡訂單逾期未付款同樣自動取消 (回補庫存)；之後才到的付款通知 → 退款。 */
    @Test
    void unpaidCardOrdersExpireAndALatePaymentIsRefunded() throws Exception {
        String orderNumber = fixtures.placeOrder(memberToken, CARD_ORDER, TEA, 4);
        String tradeNo = checkout(orderNumber, memberToken).get("MerchantTradeNo");
        jdbcTemplate.update("update orders set created_date = ? where order_number = ?",
                java.time.LocalDateTime.now().minusDays(4), orderNumber);

        assertThat(orderExpiryService.cancelExpiredUnpaidOrders()).isEqualTo(1);
        assertThat(reload(orderNumber).getStatus()).isEqualTo(OrderStatus.CANCELLED);
        assertThat(fixtures.stockOf(TEA)).isEqualTo(10);

        notify(gatewayNotify(tradeNo, "1", "4000", "T-LATE")).andExpect(content().string("1|OK"));
        assertThat(reload(orderNumber).getStatus()).isEqualTo(OrderStatus.CANCELLED);
        assertThat(transactionRepository.findByProviderAndMerchantTradeNo("ECPAY", tradeNo).orElseThrow().getStatus())
                .isEqualTo(PaymentStatus.REFUNDED);
    }

    @Test
    void checkoutRules() throws Exception {
        String atmOrder = fixtures.placeOrder(memberToken, OrderFixtures.HOME_DELIVERY_ORDER, TEA, 1);
        mockMvc.perform(authed(post("/api/payments/ecpay/checkout/" + atmOrder), memberToken))
                .andExpect(status().isConflict());
        String cardOrder = fixtures.placeOrder(memberToken, CARD_ORDER, TEA, 1);
        mockMvc.perform(authed(post("/api/payments/ecpay/checkout/" + cardOrder), otherToken))
                .andExpect(status().isNotFound());
        mockMvc.perform(post("/api/payments/ecpay/checkout/" + cardOrder)).andExpect(status().isUnauthorized());
        // 後台不能手動把信用卡訂單標記已付款
        mockMvc.perform(authed(post("/api/admin/orders/" + cardOrder + "/actions"), adminToken)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"action\":\"MARK_PAID\"}"))
                .andExpect(status().isConflict());
        mockMvc.perform(authed(get("/api/admin/orders/" + cardOrder), adminToken))
                .andExpect(jsonPath("$.allowedActions[0]").value("CANCEL"))
                .andExpect(jsonPath("$.order.paymentDeadline").isNotEmpty());
        mockMvc.perform(get("/api/payments/config"))
                .andExpect(jsonPath("$.creditCardEnabled").value(true))
                .andExpect(jsonPath("$.mode").value("mock"));
    }

    @Test
    void mockPaymentPagePaysAndRedirectsBack() throws Exception {
        String orderNumber = fixtures.placeOrder(memberToken, CARD_ORDER, TEA, 1);
        Map<String, String> form = checkout(orderNumber, memberToken);
        MockHttpServletRequestBuilder page = post("/api/payments/ecpay/mock/aio")
                .contentType(MediaType.APPLICATION_FORM_URLENCODED);
        form.forEach(page::param);
        mockMvc.perform(page)
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("模擬信用卡付款")))
                .andExpect(content().string(containsString("NT$ 1000")));

        form.put("TotalAmount", "1");
        MockHttpServletRequestBuilder tampered = post("/api/payments/ecpay/mock/aio")
                .contentType(MediaType.APPLICATION_FORM_URLENCODED);
        form.forEach(tampered::param);
        mockMvc.perform(tampered).andExpect(status().isBadRequest());

        mockMvc.perform(post("/api/payments/ecpay/mock/complete")
                        .contentType(MediaType.APPLICATION_FORM_URLENCODED)
                        .param("merchantTradeNo", orderNumber + "T1").param("result", "success"))
                .andExpect(status().isSeeOther())
                .andExpect(header().string("Location", "http://localhost:4200/order-complete/" + orderNumber));
        assertThat(reload(orderNumber).getStatus()).isEqualTo(OrderStatus.PAID);
    }

    // ---- helpers ----

    private Map<String, String> checkout(String orderNumber, String token) throws Exception {
        String json = mockMvc.perform(authed(post("/api/payments/ecpay/checkout/" + orderNumber), token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.action").value("http://localhost:8080/api/payments/ecpay/mock/aio"))
                .andReturn().getResponse().getContentAsString(java.nio.charset.StandardCharsets.UTF_8);
        return new HashMap<>(JsonPath.read(json, "$.params"));
    }

    private Map<String, String> gatewayNotify(String merchantTradeNo, String rtnCode, String amount, String tradeNo) {
        Map<String, String> params = new HashMap<>();
        params.put("MerchantID", ecpay.getMerchantId());
        params.put("MerchantTradeNo", merchantTradeNo);
        params.put("RtnCode", rtnCode);
        params.put("RtnMsg", "1".equals(rtnCode) ? "Succeeded" : "Failed");
        params.put("TradeNo", tradeNo);
        params.put("TradeAmt", amount);
        params.put("PaymentType", "Credit_CreditCard");
        params.put("SimulatePaid", "0");
        params.put(CheckMacValue.FIELD, CheckMacValue.sha256(params, ecpay.getHashKey(), ecpay.getHashIv()));
        return params;
    }

    private org.springframework.test.web.servlet.ResultActions notify(Map<String, String> params) throws Exception {
        MockHttpServletRequestBuilder request = post("/api/payments/ecpay/notify")
                .contentType(MediaType.APPLICATION_FORM_URLENCODED);
        params.forEach(request::param);
        return mockMvc.perform(request).andExpect(status().isOk());
    }

    private Order reload(String orderNumber) {
        return orderRepository.findByOrderNumber(orderNumber).orElseThrow();
    }
}
