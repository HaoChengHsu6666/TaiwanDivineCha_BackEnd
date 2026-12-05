package com.chrishsu.taiwanDivineCha.controller;

import com.chrishsu.taiwanDivineCha.constant.OrderActorType;
import com.chrishsu.taiwanDivineCha.constant.OrderStatus;
import com.chrishsu.taiwanDivineCha.constant.Role;
import com.chrishsu.taiwanDivineCha.model.Order;
import com.chrishsu.taiwanDivineCha.model.OrderStatusHistory;
import com.chrishsu.taiwanDivineCha.repository.CartRepository;
import com.chrishsu.taiwanDivineCha.repository.OrderRepository;
import com.chrishsu.taiwanDivineCha.repository.OrderStatusHistoryRepository;
import com.chrishsu.taiwanDivineCha.repository.ProductRepository;
import com.chrishsu.taiwanDivineCha.repository.ProductVariantRepository;
import com.chrishsu.taiwanDivineCha.repository.InventoryMovementRepository;
import com.chrishsu.taiwanDivineCha.repository.UserRepository;
import com.chrishsu.taiwanDivineCha.security.JwtUtil;
import com.chrishsu.taiwanDivineCha.service.EmailService;
import com.chrishsu.taiwanDivineCha.support.OrderFixtures;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.http.MediaType;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

import static com.chrishsu.taiwanDivineCha.support.OrderFixtures.HOME_DELIVERY_ORDER;
import static com.chrishsu.taiwanDivineCha.support.OrderFixtures.STORE_PICKUP_ORDER;
import static com.chrishsu.taiwanDivineCha.support.OrderFixtures.authed;
import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * POST /api/orders/{n}/cancel：顧客只能取消自己的「待付款」訂單。
 * 走 OrderStatusService (鎖定、回補庫存、CUSTOMER 異動紀錄、取消通知信)；其他狀態 409、別人的訂單 404。
 */
@SpringBootTest
@AutoConfigureMockMvc
class OrderSelfCancelTest {

    private static final String TEA = "test-selfcancel-oolong";
    private static final String MEMBER = "member@example.com";

    @MockBean private EmailService emailService;

    @Autowired private MockMvc mockMvc;
    @Autowired private UserRepository userRepository;
    @Autowired private CartRepository cartRepository;
    @Autowired private OrderRepository orderRepository;
    @Autowired private OrderStatusHistoryRepository historyRepository;
    @Autowired private ProductRepository productRepository;
    @Autowired private ProductVariantRepository variantRepository;
    @Autowired private InventoryMovementRepository movementRepository;
    @Autowired private PasswordEncoder passwordEncoder;
    @Autowired private JwtUtil jwtUtil;

    private OrderFixtures fixtures;
    private String memberToken;
    private String otherToken;
    private String adminToken;

    @BeforeEach
    void setUp() {
        fixtures = new OrderFixtures(mockMvc, userRepository, cartRepository, orderRepository, productRepository,
                passwordEncoder, jwtUtil, variantRepository, movementRepository);
        cleanUp();
        memberToken = fixtures.tokenFor(fixtures.saveUser(MEMBER, Role.USER));
        otherToken = fixtures.tokenFor(fixtures.saveUser("other@example.com", Role.USER));
        adminToken = fixtures.tokenFor(fixtures.saveUser("admin@example.com", Role.ADMIN));
        fixtures.saveProduct(TEA, "測試烏龍", 1000, 10);
    }

    @AfterEach
    void cleanUp() {
        fixtures.cleanUp(List.of(TEA));
    }

    private MockHttpServletRequestBuilder cancel(String orderNumber, String token, String body) {
        MockHttpServletRequestBuilder builder = authed(post("/api/orders/" + orderNumber + "/cancel"), token);
        return body == null ? builder : builder.contentType(MediaType.APPLICATION_JSON).content(body);
    }

    private ResultActions adminAction(String orderNumber, String json) throws Exception {
        return mockMvc.perform(authed(post("/api/admin/orders/" + orderNumber + "/actions"), adminToken)
                .contentType(MediaType.APPLICATION_JSON).content(json));
    }

    private Order reload(String orderNumber) {
        return orderRepository.findByOrderNumber(orderNumber).orElseThrow();
    }

    /** 背景執行緒寄出的信 (主旨)。 */
    private List<String> sentSubjects() {
        return Mockito.mockingDetails(emailService).getInvocations().stream()
                .filter(invocation -> invocation.getMethod().getName().equals("sendHtmlEmail"))
                .map(invocation -> (String) invocation.getArgument(1))
                .toList();
    }

    private void awaitEmail(String subjectPart) throws InterruptedException {
        long deadline = System.currentTimeMillis() + 5000;
        while (sentSubjects().stream().noneMatch(s -> s.contains(subjectPart))) {
            assertThat(System.currentTimeMillis()).as("waiting for email " + subjectPart).isLessThan(deadline);
            Thread.sleep(50);
        }
    }

    @Test
    void customerCancelsUnpaidOrderRestoresStockRecordsHistoryAndSendsEmail() throws Exception {
        String orderNumber = fixtures.placeOrder(memberToken, HOME_DELIVERY_ORDER, TEA, 3);
        assertThat(fixtures.stockOf(TEA)).isEqualTo(7);
        mockMvc.perform(authed(get("/api/orders/" + orderNumber), memberToken))
                .andExpect(jsonPath("$.customerCancellable").value(true));

        mockMvc.perform(cancel(orderNumber, memberToken, "{\"reason\":\"  想修改訂單內容 \"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("CANCELLED"))
                .andExpect(jsonPath("$.cancelReason").value("想修改訂單內容"))
                .andExpect(jsonPath("$.customerCancellable").value(false))
                .andExpect(jsonPath("$.paymentDeadline").doesNotExist());

        assertThat(fixtures.stockOf(TEA)).isEqualTo(10);
        Order order = reload(orderNumber);
        assertThat(order.getCancelledAt()).isNotNull();
        List<OrderStatusHistory> history = historyRepository.findByOrderOrderByHistoryIdAsc(order);
        OrderStatusHistory last = history.get(history.size() - 1);
        assertThat(last.getActorType()).isEqualTo(OrderActorType.CUSTOMER);
        assertThat(last.getActor().getEmail()).isEqualTo(MEMBER);
        assertThat(last.getFromStatus()).isEqualTo(OrderStatus.PENDING_PAYMENT);
        assertThat(last.getToStatus()).isEqualTo(OrderStatus.CANCELLED);

        awaitEmail("訂單取消通知");
        Mockito.verify(emailService).sendHtmlEmail(Mockito.eq(MEMBER),
                Mockito.contains(orderNumber), Mockito.contains("取消原因：想修改訂單內容"));
    }

    @Test
    void missingOrBlankReasonFallsBackToDefault() throws Exception {
        String home = fixtures.placeOrder(memberToken, HOME_DELIVERY_ORDER, TEA, 1);
        mockMvc.perform(cancel(home, memberToken, null)) // 沒有 body
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.cancelReason").value("顧客自行取消訂單"));

        String pickup = fixtures.placeOrder(memberToken, STORE_PICKUP_ORDER, TEA, 1); // 超商：待付款 = 尚未出貨
        mockMvc.perform(cancel(pickup, memberToken, "{\"reason\":\" \\n \"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.cancelReason").value("顧客自行取消訂單"));
    }

    @Test
    void reasonLongerThan200CharactersIsRejected() throws Exception {
        String orderNumber = fixtures.placeOrder(memberToken, HOME_DELIVERY_ORDER, TEA, 1);

        mockMvc.perform(cancel(orderNumber, memberToken, "{\"reason\":\"" + "長".repeat(201) + "\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("取消原因最多 200 個字。"));
        assertThat(reload(orderNumber).getStatus()).isEqualTo(OrderStatus.PENDING_PAYMENT);
    }

    @Test
    void ordersThatAreNotPendingPaymentCannotBeSelfCancelled() throws Exception {
        String paid = fixtures.placeOrder(memberToken, HOME_DELIVERY_ORDER, TEA, 1);
        adminAction(paid, "{\"action\":\"MARK_PAID\"}").andExpect(status().isOk());
        mockMvc.perform(authed(get("/api/orders/" + paid), memberToken))
                .andExpect(jsonPath("$.customerCancellable").value(false));
        mockMvc.perform(cancel(paid, memberToken, null))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.message", containsString("訂單目前為「已付款」，無法自行取消")));

        // 超商取貨出貨後，後台可以取消 (未取貨退回)，但顧客不行
        String shippedPickup = fixtures.placeOrder(memberToken, STORE_PICKUP_ORDER, TEA, 1);
        adminAction(shippedPickup, "{\"action\":\"SHIP\",\"trackingNumber\":\"711-PKG-1\"}").andExpect(status().isOk());
        mockMvc.perform(cancel(shippedPickup, memberToken, null))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.message", containsString("已出貨")));

        // 已取消的再取消一次 (例如重複點擊) → 409，庫存只回補一次
        String once = fixtures.placeOrder(memberToken, HOME_DELIVERY_ORDER, TEA, 1);
        mockMvc.perform(cancel(once, memberToken, null)).andExpect(status().isOk());
        mockMvc.perform(cancel(once, memberToken, null))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.message", containsString("已取消")));

        assertThat(reload(paid).getStatus()).isEqualTo(OrderStatus.PAID);
        assertThat(reload(shippedPickup).getStatus()).isEqualTo(OrderStatus.SHIPPED);
        assertThat(fixtures.stockOf(TEA)).isEqualTo(8); // 10 - paid 1 - shipped 1；取消的那筆已回補
    }

    @Test
    void anotherUsersOrUnknownOrderIsNotFound() throws Exception {
        String orderNumber = fixtures.placeOrder(memberToken, HOME_DELIVERY_ORDER, TEA, 1);

        mockMvc.perform(cancel(orderNumber, otherToken, null))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.message").value("找不到這筆訂單。"));
        mockMvc.perform(cancel("20990101000000", memberToken, null)).andExpect(status().isNotFound());
        mockMvc.perform(post("/api/orders/" + orderNumber + "/cancel")).andExpect(status().isUnauthorized());

        assertThat(reload(orderNumber).getStatus()).isEqualTo(OrderStatus.PENDING_PAYMENT);
        assertThat(fixtures.stockOf(TEA)).isEqualTo(9);
    }

    @Test
    void cancelRacingAdminMarkPaidHasExactlyOneWinner() throws Exception {
        String orderNumber = fixtures.placeOrder(memberToken, HOME_DELIVERY_ORDER, TEA, 2);

        CountDownLatch start = new CountDownLatch(1);
        Callable<Integer> customerCancel = () -> {
            start.await();
            return mockMvc.perform(cancel(orderNumber, memberToken, null)).andReturn().getResponse().getStatus();
        };
        Callable<Integer> adminMarkPaid = () -> {
            start.await();
            return adminAction(orderNumber, "{\"action\":\"MARK_PAID\"}").andReturn().getResponse().getStatus();
        };
        ExecutorService pool = Executors.newFixedThreadPool(2);
        List<Integer> statuses = new ArrayList<>();
        try {
            List<Future<Integer>> results = List.of(pool.submit(customerCancel), pool.submit(adminMarkPaid));
            start.countDown();
            for (Future<Integer> result : results) {
                statuses.add(result.get());
            }
        } finally {
            pool.shutdownNow();
        }

        assertThat(statuses).containsExactlyInAnyOrder(200, 409); // 鎖定後檢查：只有一個成功
        OrderStatus finalStatus = reload(orderNumber).getStatus();
        assertThat(finalStatus).isIn(OrderStatus.CANCELLED, OrderStatus.PAID);
        // 取消成功才回補庫存；被標記付款則維持扣除
        assertThat(fixtures.stockOf(TEA)).isEqualTo(finalStatus == OrderStatus.CANCELLED ? 10 : 8);
    }
}
