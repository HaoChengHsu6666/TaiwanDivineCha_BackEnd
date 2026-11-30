package com.chrishsu.taiwanDivineCha.service.impl;

import com.chrishsu.taiwanDivineCha.constant.DeliveryMethod;
import com.chrishsu.taiwanDivineCha.constant.OrderActorType;
import com.chrishsu.taiwanDivineCha.constant.OrderStatus;
import com.chrishsu.taiwanDivineCha.constant.PaymentMethod;
import com.chrishsu.taiwanDivineCha.dto.CreateOrderRequest;
import com.chrishsu.taiwanDivineCha.dto.OrderDto;
import com.chrishsu.taiwanDivineCha.model.Cart;
import com.chrishsu.taiwanDivineCha.model.CartItem;
import com.chrishsu.taiwanDivineCha.mapper.OrderMapper;
import com.chrishsu.taiwanDivineCha.model.Order;
import com.chrishsu.taiwanDivineCha.model.OrderItem;
import com.chrishsu.taiwanDivineCha.model.OrderStatusHistory;
import com.chrishsu.taiwanDivineCha.model.Product;
import com.chrishsu.taiwanDivineCha.model.User;
import com.chrishsu.taiwanDivineCha.notification.OrderNotificationPublisher;
import com.chrishsu.taiwanDivineCha.notification.OrderNotificationType;
import com.chrishsu.taiwanDivineCha.repository.CartRepository;
import com.chrishsu.taiwanDivineCha.repository.OrderRepository;
import com.chrishsu.taiwanDivineCha.repository.OrderStatusHistoryRepository;
import com.chrishsu.taiwanDivineCha.repository.ProductRepository;
import com.chrishsu.taiwanDivineCha.constant.OrderAction;
import com.chrishsu.taiwanDivineCha.service.OrderActor;
import com.chrishsu.taiwanDivineCha.service.OrderService;
import com.chrishsu.taiwanDivineCha.service.OrderStatusService;
import com.chrishsu.taiwanDivineCha.store.ConvenienceStore;
import com.chrishsu.taiwanDivineCha.store.StoreCatalog;
import com.chrishsu.taiwanDivineCha.util.WeightPricing;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.security.SecureRandom;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.List;

@Slf4j
@Service
@RequiredArgsConstructor
public class OrderServiceImpl implements OrderService {

    private static final ZoneId TAIPEI = ZoneId.of("Asia/Taipei");
    private static final int ORDER_NUMBER_ATTEMPTS = 5;
    static final String DEFAULT_CUSTOMER_CANCEL_REASON = "顧客自行取消訂單";

    private final OrderRepository orderRepository;
    private final CartRepository cartRepository;
    private final ProductRepository productRepository;
    private final OrderStatusHistoryRepository historyRepository;
    private final OrderMapper orderMapper;
    private final OrderNotificationPublisher notificationPublisher;
    private final OrderStatusService orderStatusService;
    private final StoreCatalog storeCatalog;
    private final SecureRandom random = new SecureRandom();

    @Override
    @Transactional
    public OrderDto createOrder(User user, CreateOrderRequest request) {
        Order order = new Order();
        applyShippingAndPayment(order, request);

        // 鎖住購物車列，避免重複送出造成重複下單 (第二個請求會看到已清空的購物車)
        Cart cart = cartRepository.findByUserForUpdate(user)
                .filter(c -> !c.getCartItems().isEmpty())
                .orElseThrow(() -> badRequest("購物車是空的，無法建立訂單。"));

        int total = 0;
        for (CartItem cartItem : cart.getCartItems()) {
            Product product = cartItem.getProduct();
            if (!Boolean.TRUE.equals(product.getActive())) {
                throw new ResponseStatusException(HttpStatus.CONFLICT,
                        "「" + product.getName() + "」已下架，請從購物車移除後再結帳。");
            }
            if (!WeightPricing.isSupported(cartItem.getWeight())) {
                throw badRequest("購物車內「" + product.getName() + "」的重量規格無效，請移除後重新加入。");
            }
            // 庫存不足時整筆交易回滾 (先前已扣的品項也會還原)，購物車保持原樣
            if (productRepository.decreaseStock(product.getId(), cartItem.getQuantity(), LocalDateTime.now()) == 0) {
                throw new ResponseStatusException(HttpStatus.CONFLICT,
                        "「" + product.getName() + "」庫存不足，請回購物車調整數量後再試。");
            }

            int unitPrice = WeightPricing.unitPrice(product.getPrice(), cartItem.getWeight());
            OrderItem item = new OrderItem();
            item.setProductId(product.getId());
            item.setProductName(product.getName());
            item.setImageUrl(product.getImageUrl());
            item.setWeight(cartItem.getWeight());
            item.setUnitPrice(unitPrice);
            item.setQuantity(cartItem.getQuantity());
            item.setSubtotal(unitPrice * cartItem.getQuantity());
            order.addItem(item);
            total += item.getSubtotal();
        }

        order.setUser(user);
        order.setStatus(OrderStatus.PENDING_PAYMENT);
        order.setRecipientName(request.getRecipientName().trim());
        order.setRecipientEmail(request.getRecipientEmail().trim());
        order.setRecipientPhone(request.getRecipientPhone());
        order.setNotes(trimToNull(request.getNotes()));
        order.setTotalAmount(total);
        order.setOrderNumber(generateOrderNumber());
        Order saved = orderRepository.save(order);

        OrderStatusHistory created = new OrderStatusHistory();
        created.setOrder(saved);
        created.setToStatus(OrderStatus.PENDING_PAYMENT);
        created.setActorType(OrderActorType.CUSTOMER);
        created.setActor(user);
        created.setNote("建立訂單");
        historyRepository.save(created);

        cart.getCartItems().clear(); // orphanRemoval：交易提交時刪除購物車項目

        // 訂單成立通知信：交易提交後才在背景寄出 (回滾不寄；寄信失敗不影響訂單)
        notificationPublisher.publish(OrderNotificationType.CREATED, saved);

        // 不記收件人個資，只記使用者 id 與訂單摘要
        log.info("Order {} created by user {}: {} items, total {}, {} / {}",
                saved.getOrderNumber(), user.getUserId(), saved.getItems().size(), total,
                saved.getDeliveryMethod(), saved.getPaymentMethod());
        return orderMapper.toDto(saved);
    }

    @Override
    @Transactional(readOnly = true)
    public OrderDto getOrder(User user, String orderNumber) {
        return orderRepository.findByOrderNumberAndUser(orderNumber, user)
                .map(orderMapper::toDto)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "找不到這筆訂單。"));
    }

    @Override
    @Transactional(readOnly = true)
    public List<OrderDto> getMyOrders(User user) {
        return orderRepository.findByUserOrderByCreatedDateDescOrderIdDesc(user).stream()
                .map(orderMapper::toDto)
                .toList();
    }

    @Override
    @Transactional
    public OrderDto cancelMyOrder(User user, String orderNumber, String reason) {
        // 控制字元換成空白 (原因會顯示在頁面與信件；HTML 由 Angular / OrderEmailComposer 跳脫)
        String cleanReason = reason == null ? null : trimToNull(reason.replaceAll("\\p{Cntrl}", " "));
        Order order = orderStatusService.apply(orderNumber, OrderAction.CANCEL, null,
                cleanReason != null ? cleanReason : DEFAULT_CUSTOMER_CANCEL_REASON, OrderActor.customer(user));
        return orderMapper.toDto(order);
    }

    /** 依寄貨方式檢查必填欄位與付款方式組合，只保留該寄貨方式用得到的欄位。 */
    private void applyShippingAndPayment(Order order, CreateOrderRequest request) {
        DeliveryMethod delivery = request.getDeliveryMethod();
        PaymentMethod payment = request.getPaymentMethod();

        if (delivery == DeliveryMethod.HOME_DELIVERY) {
            if (payment != PaymentMethod.ATM_TRANSFER) {
                throw badRequest("宅配到府目前僅提供 ATM 轉帳付款。");
            }
            String address = trimToNull(request.getDeliveryAddress());
            if (address == null) {
                throw badRequest("請填寫宅配地址。");
            }
            if (request.getAtmAccountLast5() == null) { // 格式已由 DTO @Pattern 檢查
                throw badRequest("請填寫轉出帳號後五碼。");
            }
            order.setDeliveryAddress(address);
            order.setAtmAccountLast5(request.getAtmAccountLast5());
        } else {
            if (payment != PaymentMethod.PAY_AT_PICKUP) {
                throw badRequest("超商取貨僅提供取貨付款。");
            }
            String storeId = trimToNull(request.getPickupStoreId());
            if (request.getPickupStoreChain() == null || storeId == null) {
                throw badRequest("請選擇取貨門市。");
            }
            // 名稱與地址一律以門市目錄為準 (不採用用戶端資料)；日後改接綠界物流地圖時，改由綠界回傳結果驗證
            ConvenienceStore store = storeCatalog.find(request.getPickupStoreChain(), storeId)
                    .orElseThrow(() -> badRequest("找不到此取貨門市，請重新選擇門市。"));
            order.setPickupStoreChain(store.chain());
            order.setPickupStoreId(store.storeId());
            order.setPickupStoreName(store.name());
            order.setPickupStoreAddress(store.address());
        }
        order.setDeliveryMethod(delivery);
        order.setPaymentMethod(payment);
    }

    /** yyyyMMdd (台北時間) + 6 位亂數，例如 20261126048213。 */
    private String generateOrderNumber() {
        String date = LocalDate.now(TAIPEI).format(DateTimeFormatter.BASIC_ISO_DATE);
        for (int i = 0; i < ORDER_NUMBER_ATTEMPTS; i++) {
            String candidate = date + String.format("%06d", random.nextInt(1_000_000));
            if (!orderRepository.existsByOrderNumber(candidate)) {
                return candidate;
            }
        }
        throw new IllegalStateException("Could not generate a unique order number");
    }

    private static String trimToNull(String value) {
        if (value == null) {
            return null;
        }
        String trimmed = value.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }

    private static ResponseStatusException badRequest(String message) {
        return new ResponseStatusException(HttpStatus.BAD_REQUEST, message);
    }
}
