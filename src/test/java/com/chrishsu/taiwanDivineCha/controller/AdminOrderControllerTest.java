package com.chrishsu.taiwanDivineCha.controller;

import com.chrishsu.taiwanDivineCha.constant.Role;
import com.chrishsu.taiwanDivineCha.repository.CartRepository;
import com.chrishsu.taiwanDivineCha.repository.OrderRepository;
import com.chrishsu.taiwanDivineCha.repository.ProductRepository;
import com.chrishsu.taiwanDivineCha.repository.ProductVariantRepository;
import com.chrishsu.taiwanDivineCha.repository.InventoryMovementRepository;
import com.chrishsu.taiwanDivineCha.repository.UserRepository;
import com.chrishsu.taiwanDivineCha.security.JwtUtil;
import com.chrishsu.taiwanDivineCha.support.OrderFixtures;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

import java.time.LocalDate;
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
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.empty;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.notNullValue;
import static org.hamcrest.Matchers.nullValue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * /api/admin/orders：只有 ADMIN 能用；狀態只能依 OrderTransitions 流程變更；
 * 每次變更都有時間戳記與異動紀錄；取消會回補庫存且只回補一次。
 */
@SpringBootTest
@AutoConfigureMockMvc
class AdminOrderControllerTest {

    private static final String TEA = "test-admin-oolong";

    @Autowired private MockMvc mockMvc;
    @Autowired private UserRepository userRepository;
    @Autowired private CartRepository cartRepository;
    @Autowired private OrderRepository orderRepository;
    @Autowired private ProductRepository productRepository;
    @Autowired private ProductVariantRepository variantRepository;
    @Autowired private InventoryMovementRepository movementRepository;
    @Autowired private PasswordEncoder passwordEncoder;
    @Autowired private JwtUtil jwtUtil;

    private OrderFixtures fixtures;
    private String buyerToken;
    private String adminToken;

    @BeforeEach
    void setUp() {
        fixtures = new OrderFixtures(mockMvc, userRepository, cartRepository, orderRepository, productRepository,
                passwordEncoder, jwtUtil, variantRepository, movementRepository);
        cleanUp();
        buyerToken = fixtures.tokenFor(fixtures.saveUser("buyer@example.com", Role.USER));
        adminToken = fixtures.tokenFor(fixtures.saveUser("admin@example.com", Role.ADMIN));
        fixtures.saveProduct(TEA, "測試烏龍", 1000, 10);
    }

    @AfterEach
    void cleanUp() {
        fixtures.cleanUp(List.of(TEA));
    }

    private ResultActions act(String orderNumber, String json) throws Exception {
        return mockMvc.perform(authed(post("/api/admin/orders/" + orderNumber + "/actions"), adminToken)
                .contentType(MediaType.APPLICATION_JSON)
                .content(json));
    }

    private ResultActions detail(String orderNumber) throws Exception {
        return mockMvc.perform(authed(get("/api/admin/orders/" + orderNumber), adminToken));
    }

    private ResultActions search(String query) throws Exception {
        return mockMvc.perform(authed(get("/api/admin/orders" + query), adminToken));
    }

    @Test
    void adminEndpointsRequireAdminRole() throws Exception {
        String orderNumber = fixtures.placeOrder(buyerToken, HOME_DELIVERY_ORDER, TEA, 1);

        mockMvc.perform(get("/api/admin/orders")).andExpect(status().isUnauthorized());
        mockMvc.perform(authed(get("/api/admin/orders"), buyerToken)).andExpect(status().isForbidden());
        mockMvc.perform(authed(post("/api/admin/orders/" + orderNumber + "/actions"), buyerToken)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"action\":\"MARK_PAID\"}"))
                .andExpect(status().isForbidden());

        detail(orderNumber).andExpect(jsonPath("$.order.status").value("PENDING_PAYMENT"));
    }

    @Test
    void homeDeliveryOrderGoesThroughPaidShippedCompleted() throws Exception {
        String orderNumber = fixtures.placeOrder(buyerToken, HOME_DELIVERY_ORDER, TEA, 1);

        detail(orderNumber)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.memberEmail").value("buyer@example.com"))
                .andExpect(jsonPath("$.order.paymentDeadline", notNullValue()))
                .andExpect(jsonPath("$.allowedActions", contains("MARK_PAID", "CANCEL")))
                .andExpect(jsonPath("$.history", hasSize(1)))
                .andExpect(jsonPath("$.history[0].actorType").value("CUSTOMER"))
                .andExpect(jsonPath("$.history[0].fromStatus", nullValue()))
                .andExpect(jsonPath("$.history[0].toStatus").value("PENDING_PAYMENT"));

        act(orderNumber, "{\"action\":\"MARK_PAID\",\"note\":\"已對帳，末五碼 12345\"}")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.order.status").value("PAID"))
                .andExpect(jsonPath("$.order.paidAt", notNullValue()))
                .andExpect(jsonPath("$.order.paymentDeadline", nullValue()))
                .andExpect(jsonPath("$.allowedActions", contains("SHIP", "CANCEL")));

        act(orderNumber, "{\"action\":\"SHIP\",\"trackingNumber\":\"  \"}")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("請填寫物流單號。"));

        act(orderNumber, "{\"action\":\"SHIP\",\"trackingNumber\":\"TW123456789\"}")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.order.status").value("SHIPPED"))
                .andExpect(jsonPath("$.order.trackingNumber").value("TW123456789"))
                .andExpect(jsonPath("$.allowedActions", contains("COMPLETE")));

        act(orderNumber, "{\"action\":\"CANCEL\",\"note\":\"想取消\"}")
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.message", containsString("已出貨")));

        act(orderNumber, "{\"action\":\"COMPLETE\"}")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.order.status").value("COMPLETED"))
                .andExpect(jsonPath("$.order.completedAt", notNullValue()))
                .andExpect(jsonPath("$.allowedActions", empty()))
                .andExpect(jsonPath("$.history", hasSize(4)))
                .andExpect(jsonPath("$.history[1].note").value("已對帳，末五碼 12345"))
                .andExpect(jsonPath("$.history[3].actorType").value("ADMIN"))
                .andExpect(jsonPath("$.history[3].actorEmail").value("admin@example.com"))
                .andExpect(jsonPath("$.history[3].fromStatus").value("SHIPPED"));

        // 顧客端看得到新狀態與物流單號
        mockMvc.perform(authed(get("/api/orders/" + orderNumber), buyerToken))
                .andExpect(jsonPath("$.status").value("COMPLETED"))
                .andExpect(jsonPath("$.trackingNumber").value("TW123456789"));
    }

    @Test
    void storePickupSkipsPaidAndCompletingMarksItPaid() throws Exception {
        String orderNumber = fixtures.placeOrder(buyerToken, STORE_PICKUP_ORDER, TEA, 1);

        detail(orderNumber)
                .andExpect(jsonPath("$.order.paymentDeadline", nullValue())) // 取貨付款沒有轉帳期限
                .andExpect(jsonPath("$.allowedActions", contains("SHIP", "CANCEL")));
        act(orderNumber, "{\"action\":\"MARK_PAID\"}").andExpect(status().isConflict());

        act(orderNumber, "{\"action\":\"SHIP\",\"trackingNumber\":\"711-PKG-001\"}")
                .andExpect(jsonPath("$.allowedActions", contains("COMPLETE", "CANCEL")));
        act(orderNumber, "{\"action\":\"COMPLETE\"}")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.order.status").value("COMPLETED"))
                .andExpect(jsonPath("$.order.paidAt", notNullValue()));
    }

    @Test
    void cancelRequiresReasonRestoresStockAndShowsReasonToCustomer() throws Exception {
        String orderNumber = fixtures.placeOrder(buyerToken, HOME_DELIVERY_ORDER, TEA, 3);
        assertThat(fixtures.stockOf(TEA)).isEqualTo(7);

        act(orderNumber, "{\"action\":\"CANCEL\"}")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("請填寫取消原因。"));
        assertThat(fixtures.stockOf(TEA)).isEqualTo(7);

        act(orderNumber, "{\"action\":\"CANCEL\",\"note\":\"顧客來電要求取消\"}")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.order.status").value("CANCELLED"))
                .andExpect(jsonPath("$.order.cancelledAt", notNullValue()));
        assertThat(fixtures.stockOf(TEA)).isEqualTo(10);

        act(orderNumber, "{\"action\":\"CANCEL\",\"note\":\"再取消一次\"}").andExpect(status().isConflict());
        assertThat(fixtures.stockOf(TEA)).isEqualTo(10);

        mockMvc.perform(authed(get("/api/orders/" + orderNumber), buyerToken))
                .andExpect(jsonPath("$.status").value("CANCELLED"))
                .andExpect(jsonPath("$.cancelReason").value("顧客來電要求取消"))
                .andExpect(jsonPath("$.paymentDeadline", nullValue()));
    }

    @Test
    void concurrentCancelsRestoreStockOnlyOnce() throws Exception {
        String orderNumber = fixtures.placeOrder(buyerToken, HOME_DELIVERY_ORDER, TEA, 2);

        CountDownLatch start = new CountDownLatch(1);
        Callable<Integer> cancel = () -> {
            start.await();
            return act(orderNumber, "{\"action\":\"CANCEL\",\"note\":\"重複點擊\"}").andReturn().getResponse().getStatus();
        };
        ExecutorService pool = Executors.newFixedThreadPool(2);
        try {
            List<Future<Integer>> results = List.of(pool.submit(cancel), pool.submit(cancel));
            start.countDown();
            List<Integer> statuses = new ArrayList<>();
            for (Future<Integer> result : results) {
                statuses.add(result.get());
            }
            assertThat(statuses).containsExactlyInAnyOrder(200, 409);
        } finally {
            pool.shutdownNow();
        }
        assertThat(fixtures.stockOf(TEA)).isEqualTo(10);
    }

    @Test
    void searchFiltersSortsAndPaginates() throws Exception {
        String first = fixtures.placeOrder(buyerToken, HOME_DELIVERY_ORDER, TEA, 1);
        String paid = fixtures.placeOrder(buyerToken, HOME_DELIVERY_ORDER.replace("王小明", "林大同"), TEA, 1);
        String pickup = fixtures.placeOrder(buyerToken, STORE_PICKUP_ORDER, TEA, 1);
        act(paid, "{\"action\":\"MARK_PAID\"}").andExpect(status().isOk());

        search("?size=2")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content", hasSize(2)))
                .andExpect(jsonPath("$.content[0].orderNumber").value(pickup)) // 新到舊
                .andExpect(jsonPath("$.totalElements").value(3))
                .andExpect(jsonPath("$.totalPages").value(2));
        search("?size=2&page=1").andExpect(jsonPath("$.content[0].orderNumber").value(first));

        search("?status=PENDING_PAYMENT").andExpect(jsonPath("$.totalElements").value(2));
        search("?status=PAID").andExpect(jsonPath("$.content[0].orderNumber").value(paid));
        search("?deliveryMethod=STORE_PICKUP").andExpect(jsonPath("$.content[0].orderNumber").value(pickup));
        search("?q=林大同").andExpect(jsonPath("$.content[0].orderNumber").value(paid));
        search("?q=0987654321").andExpect(jsonPath("$.content[0].orderNumber").value(pickup));
        search("?q=" + first).andExpect(jsonPath("$.totalElements").value(1));
        mockMvc.perform(authed(get("/api/admin/orders").param("q", "%"), adminToken))
                .andExpect(jsonPath("$.totalElements").value(0)); // % 視為一般字元，不是萬用字元

        String today = LocalDate.now().toString();
        String tomorrow = LocalDate.now().plusDays(1).toString();
        search("?from=" + today + "&to=" + today).andExpect(jsonPath("$.totalElements").value(3));
        search("?from=" + tomorrow).andExpect(jsonPath("$.totalElements").value(0));

        search("?status=SOMETHING")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message", containsString("status")));
        search("?from=" + tomorrow + "&to=" + today)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("開始日期不可晚於結束日期。"));
    }

    @Test
    void unknownOrderIsNotFound() throws Exception {
        detail("20990101000000").andExpect(status().isNotFound())
                .andExpect(jsonPath("$.message").value("找不到這筆訂單。"));
        act("20990101000000", "{\"action\":\"MARK_PAID\"}").andExpect(status().isNotFound());
    }
}
