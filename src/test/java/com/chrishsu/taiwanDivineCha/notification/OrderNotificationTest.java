package com.chrishsu.taiwanDivineCha.notification;

import com.chrishsu.taiwanDivineCha.config.OrderPolicy;
import com.chrishsu.taiwanDivineCha.constant.OrderStatus;
import com.chrishsu.taiwanDivineCha.constant.Role;
import com.chrishsu.taiwanDivineCha.model.ProductVariant;
import com.chrishsu.taiwanDivineCha.repository.CartRepository;
import com.chrishsu.taiwanDivineCha.repository.OrderRepository;
import com.chrishsu.taiwanDivineCha.repository.ProductRepository;
import com.chrishsu.taiwanDivineCha.repository.ProductVariantRepository;
import com.chrishsu.taiwanDivineCha.repository.InventoryMovementRepository;
import com.chrishsu.taiwanDivineCha.repository.UserRepository;
import com.chrishsu.taiwanDivineCha.security.JwtUtil;
import com.chrishsu.taiwanDivineCha.service.EmailService;
import com.chrishsu.taiwanDivineCha.service.impl.OrderExpiryService;
import com.chrishsu.taiwanDivineCha.support.OrderFixtures;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mockito;
import org.mockito.invocation.Invocation;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.web.servlet.MockMvc;

import java.sql.Timestamp;
import java.time.LocalDateTime;
import java.util.List;
import java.util.function.BooleanSupplier;

import static com.chrishsu.taiwanDivineCha.support.OrderFixtures.HOME_DELIVERY_ORDER;
import static com.chrishsu.taiwanDivineCha.support.OrderFixtures.STORE_PICKUP_ORDER;
import static com.chrishsu.taiwanDivineCha.support.OrderFixtures.authed;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * 訂單通知信的觸發時機 (EmailService 為 mock)：
 * 建立訂單 / 付款確認 / 出貨 / 取消 (含系統逾期取消) 各寄一封給會員帳號 email；完成訂單不寄；
 * 交易回滾不寄；寄信失敗不影響訂單，且 log 不含 email。寄信在背景執行緒，因此以輪詢等待。
 */
@SpringBootTest
@AutoConfigureMockMvc
@ExtendWith(OutputCaptureExtension.class)
class OrderNotificationTest {

    private static final String TEA = "test-notify-oolong";
    /** 會員帳號 email，刻意與訂單上的收件人 email (buyer@example.com) 不同。 */
    private static final String MEMBER = "member@example.com";

    @MockBean private EmailService emailService;

    @Autowired private MockMvc mockMvc;
    @Autowired private UserRepository userRepository;
    @Autowired private CartRepository cartRepository;
    @Autowired private OrderRepository orderRepository;
    @Autowired private ProductRepository productRepository;
    @Autowired private ProductVariantRepository variantRepository;
    @Autowired private InventoryMovementRepository movementRepository;
    @Autowired private PasswordEncoder passwordEncoder;
    @Autowired private JwtUtil jwtUtil;
    @Autowired private JdbcTemplate jdbcTemplate;
    @Autowired private OrderExpiryService orderExpiryService;

    private OrderFixtures fixtures;
    private String memberToken;
    private String adminToken;

    private record SentEmail(String to, String subject, String html) {
    }

    @BeforeEach
    void setUp() {
        fixtures = new OrderFixtures(mockMvc, userRepository, cartRepository, orderRepository, productRepository,
                passwordEncoder, jwtUtil, variantRepository, movementRepository);
        cleanUp();
        memberToken = fixtures.tokenFor(fixtures.saveUser(MEMBER, Role.USER));
        adminToken = fixtures.tokenFor(fixtures.saveUser("admin@example.com", Role.ADMIN));
        fixtures.saveProduct(TEA, "測試烏龍", 1000, 10);
    }

    @AfterEach
    void cleanUp() {
        fixtures.cleanUp(List.of(TEA));
    }

    /** 目前為止寄出的信 (依呼叫順序)。 */
    private List<SentEmail> sent() {
        return Mockito.mockingDetails(emailService).getInvocations().stream()
                .filter(invocation -> invocation.getMethod().getName().equals("sendHtmlEmail"))
                .map(Invocation::getArguments)
                .map(args -> new SentEmail((String) args[0], (String) args[1], (String) args[2]))
                .toList();
    }

    private static void await(BooleanSupplier condition, String description) throws InterruptedException {
        long deadline = System.currentTimeMillis() + 5000;
        while (!condition.getAsBoolean()) {
            if (System.currentTimeMillis() > deadline) {
                throw new AssertionError("Timed out waiting for " + description);
            }
            Thread.sleep(50);
        }
    }

    /** 等待主旨包含 subjectPart 的信寄出 (背景執行緒)。 */
    private SentEmail awaitEmail(String subjectPart) throws InterruptedException {
        await(() -> sent().stream().anyMatch(e -> e.subject().contains(subjectPart)), "email " + subjectPart);
        return sent().stream().filter(e -> e.subject().contains(subjectPart)).reduce((a, b) -> b).orElseThrow();
    }

    private void act(String orderNumber, String json) throws Exception {
        mockMvc.perform(authed(post("/api/admin/orders/" + orderNumber + "/actions"), adminToken)
                        .contentType(MediaType.APPLICATION_JSON).content(json))
                .andExpect(status().isOk());
    }

    @Test
    void orderConfirmationGoesToMemberAccountWithPaymentInstructions() throws Exception {
        String orderNumber = fixtures.placeOrder(memberToken, HOME_DELIVERY_ORDER, TEA, 2);

        SentEmail email = awaitEmail("訂單成立通知");
        assertThat(email.to()).isEqualTo(MEMBER); // 不是收件人欄位的 buyer@example.com
        assertThat(email.subject()).contains(orderNumber);
        assertThat(email.html())
                .contains(orderNumber, "測試烏龍（600g (一斤)）", "NT$ 2,000", "XXXXXXXX9876", "12345", "前轉帳");
        assertThat(sent()).hasSize(1);
    }

    @Test
    void paidShippedAndCancelledSendEmailsButCompletedDoesNot() throws Exception {
        String home = fixtures.placeOrder(memberToken, HOME_DELIVERY_ORDER, TEA, 1);
        awaitEmail("訂單成立通知");

        act(home, "{\"action\":\"MARK_PAID\"}");
        assertThat(awaitEmail("付款確認通知").html()).contains(home, "已確認收到您的款項");

        act(home, "{\"action\":\"SHIP\",\"trackingNumber\":\"TW123456789\"}");
        assertThat(awaitEmail("出貨通知").html()).contains("TW123456789");

        act(home, "{\"action\":\"COMPLETE\"}");
        Thread.sleep(500); // 給背景執行緒時間：完成訂單不應寄信
        assertThat(sent()).extracting(SentEmail::subject)
                .noneMatch(subject -> subject.contains("完成"))
                .hasSize(3);

        String pickup = fixtures.placeOrder(memberToken, STORE_PICKUP_ORDER, TEA, 1);
        act(pickup, "{\"action\":\"CANCEL\",\"note\":\"顧客來電要求取消\"}");
        SentEmail cancelled = awaitEmail("訂單取消通知");
        assertThat(cancelled.subject()).contains(pickup);
        assertThat(cancelled.html()).contains("取消原因：顧客來電要求取消");
        assertThat(cancelled.to()).isEqualTo(MEMBER);
    }

    @Test
    void systemExpiryCancellationAlsoNotifiesTheCustomer() throws Exception {
        String orderNumber = fixtures.placeOrder(memberToken, HOME_DELIVERY_ORDER, TEA, 1);
        awaitEmail("訂單成立通知");
        jdbcTemplate.update("update orders set created_date = ? where order_number = ?",
                Timestamp.valueOf(LocalDateTime.now().minusDays(4)), orderNumber);

        assertThat(orderExpiryService.cancelExpiredUnpaidOrders()).isEqualTo(1);

        assertThat(awaitEmail("訂單取消通知").html()).contains(OrderPolicy.EXPIRED_CANCEL_REASON);
    }

    @Test
    void rolledBackOrderSendsNoEmail() throws Exception {
        mockMvc.perform(authed(post("/api/cart/items"), memberToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"variantId\":" + fixtures.variantIdOf(TEA) + ",\"quantity\":2}"))
                .andExpect(status().isCreated());
        // 加入購物車後被買走 → 下單時庫存不足，整筆回滾 (實體的 stock 欄位不可更新，直接改資料庫)
        jdbcTemplate.update("update product_variants set stock = 1 where id = ?", fixtures.variantIdOf(TEA));

        mockMvc.perform(authed(post("/api/orders"), memberToken)
                        .contentType(MediaType.APPLICATION_JSON).content(HOME_DELIVERY_ORDER))
                .andExpect(status().isConflict());

        Thread.sleep(500);
        assertThat(sent()).isEmpty();
    }

    @Test
    void emailFailureKeepsTheOrderAndDoesNotLogTheAddress(CapturedOutput output) throws Exception {
        doThrow(new IllegalStateException("550 5.1.1 <" + MEMBER + ">: Recipient address rejected"))
                .when(emailService).sendHtmlEmail(any(), any(), any());

        String orderNumber = fixtures.placeOrder(memberToken, HOME_DELIVERY_ORDER, TEA, 1); // 仍然 201
        await(() -> output.getAll().contains("Order " + orderNumber + " CREATED email failed (IllegalStateException)"),
                "failure log");

        act(orderNumber, "{\"action\":\"MARK_PAID\"}"); // 狀態變更不受寄信失敗影響
        await(() -> output.getAll().contains("Order " + orderNumber + " PAID email failed"), "paid failure log");

        assertThat(orderRepository.findByOrderNumber(orderNumber).orElseThrow().getStatus())
                .isEqualTo(OrderStatus.PAID);
        assertThat(fixtures.stockOf(TEA)).isEqualTo(9);
        assertThat(output.getAll()).doesNotContain(MEMBER);
    }
}
