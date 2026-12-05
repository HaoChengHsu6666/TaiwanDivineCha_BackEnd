package com.chrishsu.taiwanDivineCha.logistics;

import com.chrishsu.taiwanDivineCha.constant.OrderStatus;
import com.chrishsu.taiwanDivineCha.constant.Role;
import com.chrishsu.taiwanDivineCha.model.Order;
import com.chrishsu.taiwanDivineCha.payment.ecpay.CheckMacValue;
import com.chrishsu.taiwanDivineCha.payment.ecpay.EcpayProperties;
import com.chrishsu.taiwanDivineCha.repository.*;
import com.chrishsu.taiwanDivineCha.security.JwtUtil;
import com.chrishsu.taiwanDivineCha.service.EmailService;
import com.chrishsu.taiwanDivineCha.support.OrderFixtures;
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
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static com.chrishsu.taiwanDivineCha.support.OrderFixtures.authed;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/** 超商物流通知 (模擬綠界)：到店、取貨 → 完成、退回 → 取消 + 回補庫存；重送冪等；簽章錯誤拒絕。 */
@SpringBootTest
@AutoConfigureMockMvc
class EcpayLogisticsCallbackTest {

    private static final String TEA = "test-logistics-oolong";

    @MockBean private EmailService emailService;
    @Autowired private MockMvc mockMvc;
    @Autowired private UserRepository userRepository;
    @Autowired private CartRepository cartRepository;
    @Autowired private OrderRepository orderRepository;
    @Autowired private ProductRepository productRepository;
    @Autowired private ProductVariantRepository variantRepository;
    @Autowired private InventoryMovementRepository movementRepository;
    @Autowired private LogisticsEventRepository eventRepository;
    @Autowired private PasswordEncoder passwordEncoder;
    @Autowired private JwtUtil jwtUtil;
    @Autowired private EcpayProperties ecpay;

    private OrderFixtures fixtures;
    private String memberToken;
    private String adminToken;

    @BeforeEach
    void setUp() {
        fixtures = new OrderFixtures(mockMvc, userRepository, cartRepository, orderRepository, productRepository,
                passwordEncoder, jwtUtil, variantRepository, movementRepository);
        cleanUp();
        memberToken = fixtures.tokenFor(fixtures.saveUser("member@example.com", Role.USER));
        adminToken = fixtures.tokenFor(fixtures.saveUser("admin@example.com", Role.ADMIN));
        fixtures.saveProduct(TEA, "測試烏龍", 1000, 10);
    }

    @AfterEach
    void cleanUp() {
        fixtures.cleanUp(List.of(TEA));
    }

    @Test
    void arrivedThenPickedUpCompletesTheOrderOnce() throws Exception {
        String orderNumber = shippedPickupOrder(2);
        notify(payload(orderNumber, "2073")).andExpect(content().string("1|OK"));
        Order arrived = reload(orderNumber);
        assertThat(arrived.getStatus()).isEqualTo(OrderStatus.SHIPPED);
        assertThat(arrived.getStoreArrivedAt()).isNotNull();

        Map<String, String> pickedUp = payload(orderNumber, "2067");
        notify(pickedUp).andExpect(content().string("1|OK"));
        notify(pickedUp).andExpect(content().string("1|OK")); // 重送
        Order done = reload(orderNumber);
        assertThat(done.getStatus()).isEqualTo(OrderStatus.COMPLETED);
        assertThat(done.getPaidAt()).isNotNull();
        assertThat(eventRepository.findByOrderOrderByIdAsc(done)).hasSize(2);
    }

    @Test
    void returnedParcelCancelsAndRestoresStock() throws Exception {
        String orderNumber = shippedPickupOrder(3);
        assertThat(fixtures.stockOf(TEA)).isEqualTo(7);
        notify(payload(orderNumber, "2074")).andExpect(content().string("1|OK"));
        Order order = reload(orderNumber);
        assertThat(order.getStatus()).isEqualTo(OrderStatus.CANCELLED);
        assertThat(order.getCancelReason()).contains("退回");
        assertThat(fixtures.stockOf(TEA)).isEqualTo(10);
        assertThat(fixtures.ledgerSumOf(TEA)).as("sale + restore net to zero").isZero();
    }

    @Test
    void forgedOrUnknownNotificationsAreRejected() throws Exception {
        String orderNumber = shippedPickupOrder(1);
        Map<String, String> forged = payload(orderNumber, "2067");
        forged.put("RtnCode", "2074");
        notify(forged).andExpect(content().string("0|CheckMacValueError"));
        notify(payload("20990101000000", "2067")).andExpect(content().string("0|UnknownOrder"));
        assertThat(reload(orderNumber).getStatus()).isEqualTo(OrderStatus.SHIPPED);
    }

    @Test
    void adminCanSimulateLogisticsEventsInMockMode() throws Exception {
        String orderNumber = shippedPickupOrder(1);
        simulate(orderNumber, "PICKED_UP", adminToken).andExpect(status().isOk());
        assertThat(reload(orderNumber).getStatus()).isEqualTo(OrderStatus.COMPLETED);
        simulate(orderNumber, "PICKED_UP", adminToken).andExpect(status().isConflict()); // 已完成
        simulate(orderNumber, "ARRIVED", memberToken).andExpect(status().isForbidden());
        mockMvc.perform(authed(get("/api/admin/orders/" + orderNumber), adminToken))
                .andExpect(jsonPath("$.logisticsEvents[0].eventType").value("PICKED_UP"));
    }

    private String shippedPickupOrder(int quantity) throws Exception {
        String orderNumber = fixtures.placeOrder(memberToken, OrderFixtures.STORE_PICKUP_ORDER, TEA, quantity);
        mockMvc.perform(authed(post("/api/admin/orders/" + orderNumber + "/actions"), adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"action\":\"SHIP\",\"trackingNumber\":\"LG" + orderNumber + "\"}"))
                .andExpect(status().isOk());
        return orderNumber;
    }

    private ResultActions simulate(String orderNumber, String event, String token) throws Exception {
        return mockMvc.perform(authed(post("/api/admin/orders/" + orderNumber + "/logistics-simulations"), token)
                .contentType(MediaType.APPLICATION_JSON).content("{\"event\":\"" + event + "\"}"));
    }

    private Map<String, String> payload(String orderNumber, String rtnCode) {
        Map<String, String> params = new HashMap<>();
        params.put("MerchantID", ecpay.getMerchantId());
        params.put("MerchantTradeNo", orderNumber);
        params.put("AllPayLogisticsID", "LG" + orderNumber);
        params.put("RtnCode", rtnCode);
        params.put("RtnMsg", "status " + rtnCode);
        params.put(CheckMacValue.FIELD, CheckMacValue.md5(params, ecpay.getHashKey(), ecpay.getHashIv()));
        return params;
    }

    private ResultActions notify(Map<String, String> params) throws Exception {
        MockHttpServletRequestBuilder request = post("/api/logistics/ecpay/notify")
                .contentType(MediaType.APPLICATION_FORM_URLENCODED);
        params.forEach(request::param);
        return mockMvc.perform(request).andExpect(status().isOk());
    }

    private Order reload(String orderNumber) {
        return orderRepository.findByOrderNumber(orderNumber).orElseThrow();
    }
}
