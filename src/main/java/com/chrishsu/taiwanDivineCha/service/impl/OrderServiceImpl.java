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
import com.chrishsu.taiwanDivineCha.model.ProductVariant;
import com.chrishsu.taiwanDivineCha.model.User;
import com.chrishsu.taiwanDivineCha.notification.OrderNotificationPublisher;
import com.chrishsu.taiwanDivineCha.notification.OrderNotificationType;
import com.chrishsu.taiwanDivineCha.repository.CartRepository;
import com.chrishsu.taiwanDivineCha.repository.OrderRepository;
import com.chrishsu.taiwanDivineCha.repository.OrderStatusHistoryRepository;
import com.chrishsu.taiwanDivineCha.constant.OrderAction;
import com.chrishsu.taiwanDivineCha.service.OrderActor;
import com.chrishsu.taiwanDivineCha.service.OrderService;
import com.chrishsu.taiwanDivineCha.service.OrderStatusService;
import com.chrishsu.taiwanDivineCha.store.ConvenienceStore;
import com.chrishsu.taiwanDivineCha.store.StoreCatalog;
import com.chrishsu.taiwanDivineCha.payment.ecpay.EcpayProperties;
import com.chrishsu.taiwanDivineCha.pricing.CouponCodes;
import com.chrishsu.taiwanDivineCha.pricing.PricingLine;
import com.chrishsu.taiwanDivineCha.pricing.PricingResult;
import com.chrishsu.taiwanDivineCha.pricing.PricingService;
import com.chrishsu.taiwanDivineCha.repository.CouponRepository;
import java.time.LocalDateTime;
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
import java.util.Comparator;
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
    private final InventoryService inventoryService;
    private final OrderStatusHistoryRepository historyRepository;
    private final OrderMapper orderMapper;
    private final OrderNotificationPublisher notificationPublisher;
    private final OrderStatusService orderStatusService;
    private final StoreCatalog storeCatalog;
    private final EcpayProperties ecpay;
    private final PricingService pricingService;
    private final CouponRepository couponRepository;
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

        // 已下架的商品先擋下 (優惠碼與扣庫存之前)
        for (CartItem cartItem : cart.getCartItems()) {
            if (!cartItem.getVariant().isPurchasable()) {
                throw new ResponseStatusException(HttpStatus.CONFLICT,
                        "「" + cartItem.getVariant().getProduct().getName() + "」已下架，請從購物車移除後再結帳。");
            }
        }

        // 金額一律由伺服器計算 (與購物車預覽同一套規則)；輸入了優惠碼但不能用 → 下單失敗並說明原因，不默默忽略
        PricingResult pricing = pricingService.price(cart.getCartItems().stream()
                .map(item -> new PricingLine(item.getVariant(), item.getQuantity())).toList(), request.getCouponCode());
        if (CouponCodes.normalize(request.getCouponCode()) != null && pricing.coupon() == null) {
            throw badRequest(pricing.couponError());
        }
        if (pricing.finalTotal() <= 0) {
            throw badRequest("訂單金額需大於 0，請調整購物車內容或優惠碼。");
        }

        String orderNumber = generateOrderNumber();

        // 固定的上鎖順序：依規格 id 由小到大扣庫存。兩張購物車同時結帳、內容相同但加入順序相反時，
        // 若各自照購物車順序扣，可能 A 鎖了規格 1 等規格 2、B 鎖了規格 2 等規格 1 → MySQL 死結。
        List<CartItem> lines = cart.getCartItems().stream()
                .sorted(Comparator.comparing((CartItem item) -> item.getVariant().getId()))
                .toList();

        int total = 0;
        for (CartItem cartItem : lines) {
            ProductVariant variant = cartItem.getVariant();
            Product product = variant.getProduct();
            // 庫存不足時整筆交易回滾 (先前已扣的規格也會還原)，購物車保持原樣
            inventoryService.deductForOrder(variant, cartItem.getQuantity(), orderNumber, user.getUserId());

            OrderItem item = new OrderItem();
            item.setProductId(product.getId());
            item.setProductName(product.getName());
            item.setImageUrl(product.getImageUrl());
            item.setVariantId(variant.getId());
            item.setSku(variant.getSku());
            item.setVariantLabel(variant.getLabel());
            item.setWeight(variant.getNetWeightGrams());
            item.setUnitPrice(variant.getPrice());
            item.setQuantity(cartItem.getQuantity());
            item.setSubtotal(variant.getPrice() * cartItem.getQuantity());
            order.addItem(item);
            total += item.getSubtotal();
        }

        // 優惠碼使用次數：條件式 UPDATE (同時搶最後一次只有一筆成功)；在同一交易中，訂單回滾時一併還原。
        // 上鎖順序：購物車 → 規格 (由小到大) → 優惠碼，與取消訂單 (訂單 → 規格 → 優惠碼) 一致，不會死結
        if (pricing.coupon() != null && couponRepository.claim(pricing.coupon().getId(), LocalDateTime.now()) == 0) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "此優惠碼已被使用完畢，請移除優惠碼後再結帳。");
        }
        if (total != pricing.itemsSubtotal()) { // 同一份購物車、同一個價格：不應發生
            throw new IllegalStateException("Order subtotal " + total + " != priced subtotal " + pricing.itemsSubtotal());
        }

        order.setUser(user);
        order.setStatus(OrderStatus.PENDING_PAYMENT);
        order.setRecipientName(request.getRecipientName().trim());
        order.setRecipientEmail(request.getRecipientEmail().trim());
        order.setRecipientPhone(request.getRecipientPhone());
        order.setNotes(trimToNull(request.getNotes()));
        order.setSubtotalAmount(pricing.itemsSubtotal());
        order.setPromotionName(pricing.promotion() == null ? null : pricing.promotion().getName());
        order.setPromotionDiscount(pricing.promotionDiscount());
        order.setCouponCode(pricing.coupon() == null ? null : pricing.coupon().getCode());
        order.setCouponDiscount(pricing.couponDiscount());
        order.setShippingFee(pricing.shippingFee());
        order.setTotalAmount(pricing.finalTotal()); // 實付金額 (綠界付款金額也取這個)
        order.setOrderNumber(orderNumber);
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
        log.info("Order {} created by user {}: {} items, subtotal {}, discounts {}+{}, total {}, {} / {}",
                saved.getOrderNumber(), user.getUserId(), saved.getItems().size(), total,
                saved.getPromotionDiscount(), saved.getCouponDiscount(), saved.getTotalAmount(),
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
            if (payment == PaymentMethod.CREDIT_CARD) {
                if (!ecpay.isEnabled()) {
                    throw badRequest("目前未開放信用卡付款，請改用 ATM 轉帳。");
                }
            } else if (payment != PaymentMethod.ATM_TRANSFER) {
                throw badRequest("宅配到府僅提供 ATM 轉帳或信用卡付款。");
            }
            String address = trimToNull(request.getDeliveryAddress());
            if (address == null) {
                throw badRequest("請填寫宅配地址。");
            }
            order.setDeliveryAddress(address);
            if (payment == PaymentMethod.ATM_TRANSFER) {
                if (request.getAtmAccountLast5() == null) { // 格式已由 DTO @Pattern 檢查
                    throw badRequest("請填寫轉出帳號後五碼。");
                }
                order.setAtmAccountLast5(request.getAtmAccountLast5());
            }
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
