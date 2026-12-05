package com.chrishsu.taiwanDivineCha.service;

import com.chrishsu.taiwanDivineCha.config.OrderPolicy;
import com.chrishsu.taiwanDivineCha.constant.OrderAction;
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
import com.chrishsu.taiwanDivineCha.service.impl.OrderExpiryService;
import com.chrishsu.taiwanDivineCha.support.OrderFixtures;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.web.servlet.MockMvc;

import java.sql.Timestamp;
import java.time.LocalDateTime;
import java.util.List;

import static com.chrishsu.taiwanDivineCha.support.OrderFixtures.HOME_DELIVERY_ORDER;
import static com.chrishsu.taiwanDivineCha.support.OrderFixtures.STORE_PICKUP_ORDER;
import static org.assertj.core.api.Assertions.assertThat;

/**
 * 逾期未付款自動取消：只取消「待付款 + ATM 轉帳 + 超過期限 (預設 3 天)」的訂單，
 * 並回補庫存、記錄為系統操作；已付款、超商取貨、未逾期的訂單不受影響。重複執行不會重複取消。
 */
@SpringBootTest
@AutoConfigureMockMvc
class OrderExpiryServiceTest {

    private static final String TEA = "test-expiry-oolong";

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
    @Autowired private JdbcTemplate jdbcTemplate;
    @Autowired private OrderExpiryService orderExpiryService;
    @Autowired private OrderStatusService orderStatusService;
    @Autowired private OrderPolicy orderPolicy;

    private OrderFixtures fixtures;
    private String buyerToken;

    @BeforeEach
    void setUp() {
        fixtures = new OrderFixtures(mockMvc, userRepository, cartRepository, orderRepository, productRepository,
                passwordEncoder, jwtUtil, variantRepository, movementRepository);
        cleanUp();
        buyerToken = fixtures.tokenFor(fixtures.saveUser("buyer@example.com", Role.USER));
        fixtures.saveProduct(TEA, "測試烏龍", 1000, 10);
    }

    @AfterEach
    void cleanUp() {
        fixtures.cleanUp(List.of(TEA));
    }

    /** created_date 不可經由 JPA 更新 (updatable = false)，直接改資料庫模擬舊訂單。 */
    private void backdate(String orderNumber, int days) {
        jdbcTemplate.update("update orders set created_date = ? where order_number = ?",
                Timestamp.valueOf(LocalDateTime.now().minusDays(days)), orderNumber);
    }

    private Order reload(String orderNumber) {
        return orderRepository.findByOrderNumber(orderNumber).orElseThrow();
    }

    @Test
    void cancelsOnlyOverdueUnpaidAtmOrdersAndRestoresStock() throws Exception {
        assertThat(orderPolicy.getUnpaidExpiryDays()).isEqualTo(3);

        String overdue = fixtures.placeOrder(buyerToken, HOME_DELIVERY_ORDER, TEA, 2);
        String recent = fixtures.placeOrder(buyerToken, HOME_DELIVERY_ORDER, TEA, 1);
        String paid = fixtures.placeOrder(buyerToken, HOME_DELIVERY_ORDER, TEA, 1);
        String pickup = fixtures.placeOrder(buyerToken, STORE_PICKUP_ORDER, TEA, 1);
        assertThat(fixtures.stockOf(TEA)).isEqualTo(5);

        backdate(overdue, 4);
        backdate(recent, 2);
        backdate(paid, 4);
        backdate(pickup, 10);
        orderStatusService.apply(paid, OrderAction.MARK_PAID, null, null, OrderActor.system());

        assertThat(orderExpiryService.cancelExpiredUnpaidOrders()).isEqualTo(1);

        Order cancelled = reload(overdue);
        assertThat(cancelled.getStatus()).isEqualTo(OrderStatus.CANCELLED);
        assertThat(cancelled.getCancelReason()).isEqualTo(OrderPolicy.EXPIRED_CANCEL_REASON);
        assertThat(cancelled.getCancelledAt()).isNotNull();
        assertThat(fixtures.stockOf(TEA)).isEqualTo(7); // 回補 2 件

        List<OrderStatusHistory> history = historyRepository.findByOrderOrderByHistoryIdAsc(cancelled);
        OrderStatusHistory last = history.get(history.size() - 1);
        assertThat(last.getActorType()).isEqualTo(OrderActorType.SYSTEM);
        assertThat(last.getActor()).isNull();
        assertThat(last.getToStatus()).isEqualTo(OrderStatus.CANCELLED);

        assertThat(reload(recent).getStatus()).isEqualTo(OrderStatus.PENDING_PAYMENT);
        assertThat(reload(paid).getStatus()).isEqualTo(OrderStatus.PAID);
        assertThat(reload(pickup).getStatus()).isEqualTo(OrderStatus.PENDING_PAYMENT);

        // 再跑一次不會重複取消或重複回補庫存
        assertThat(orderExpiryService.cancelExpiredUnpaidOrders()).isZero();
        assertThat(fixtures.stockOf(TEA)).isEqualTo(7);
    }
}
