package com.chrishsu.taiwanDivineCha.payment;

import com.chrishsu.taiwanDivineCha.constant.OrderAction;
import com.chrishsu.taiwanDivineCha.constant.OrderStatus;
import com.chrishsu.taiwanDivineCha.constant.PaymentMethod;
import com.chrishsu.taiwanDivineCha.model.Order;
import com.chrishsu.taiwanDivineCha.model.OrderItem;
import com.chrishsu.taiwanDivineCha.model.User;
import com.chrishsu.taiwanDivineCha.payment.ecpay.CheckMacValue;
import com.chrishsu.taiwanDivineCha.payment.ecpay.EcpayProperties;
import com.chrishsu.taiwanDivineCha.repository.OrderRepository;
import com.chrishsu.taiwanDivineCha.service.OrderActor;
import com.chrishsu.taiwanDivineCha.service.OrderStatusService;
import jakarta.persistence.EntityManager;
import jakarta.persistence.LockModeType;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.stream.Collectors;

/**
 * 綠界信用卡 (AIO) 付款。
 * <ul>
 *   <li>{@link #startCheckout}：為待付款的信用卡訂單建立一筆付款交易 (每次重試一筆，MerchantTradeNo = 訂單編號 + T + 序號)，
 *       回傳要 POST 到綠界的已簽章表單。</li>
 *   <li>{@link #handleNotify}：綠界的付款結果通知 (ReturnURL，server-to-server)。驗 CheckMacValue → 回 {@code 1|OK}。
 *       <b>冪等</b>：同一通知重送只處理一次 (交易已結案就直接 1|OK)；(provider, trade_no) 唯一鍵是最後防線。
 *       付款成功 → 經 OrderStatusService 執行 MARK_PAID (系統)。訂單已先被取消 (例如逾期) → 這筆款項直接退款。</li>
 * </ul>
 * 鎖定順序與取消相同：先鎖訂單列、再鎖交易列，避免與取消 / 逾期排程互相死結。
 */
@Slf4j
@Service
public class EcpayPaymentService {

    public static final String PROVIDER = "ECPAY";
    public static final String OK = "1|OK";
    private static final DateTimeFormatter TRADE_DATE = DateTimeFormatter.ofPattern("yyyy/MM/dd HH:mm:ss");
    private static final ZoneId TAIPEI = ZoneId.of("Asia/Taipei");
    private static final int MAX_ATTEMPTS = 99;

    private final EcpayProperties ecpay;
    private final PaymentTransactionRepository transactionRepository;
    private final OrderRepository orderRepository;
    private final OrderStatusService orderStatusService;
    private final PaymentRefundService refundService;
    private final EntityManager entityManager;
    private final String backendUrl;
    private final String frontendUrl;

    public EcpayPaymentService(EcpayProperties ecpay, PaymentTransactionRepository transactionRepository,
                               OrderRepository orderRepository, OrderStatusService orderStatusService,
                               PaymentRefundService refundService, EntityManager entityManager,
                               @Value("${app.backend.url}") String backendUrl,
                               @Value("${app.frontend.url}") String frontendUrl) {
        this.ecpay = ecpay;
        this.transactionRepository = transactionRepository;
        this.orderRepository = orderRepository;
        this.orderStatusService = orderStatusService;
        this.refundService = refundService;
        this.entityManager = entityManager;
        this.backendUrl = stripSlash(backendUrl);
        this.frontendUrl = stripSlash(frontendUrl);
        checkPublicUrls(ecpay.isEnabled(), this.backendUrl, this.frontendUrl);
    }

    /**
     * 開啟刷卡時，BACKEND_URL 與 FRONTEND_URL 必須同為本機或同為公開網址。正式環境只設了 ECPAY_ENABLED、忘了
     * BACKEND_URL 時，付款表單會送到 http://localhost:8080 (使用者自己的電腦)，綠界的 ReturnURL 也收不到通知 →
     * 直接拒絕啟動並說明要設哪個變數，而不是讓顧客付款時才失敗。
     */
    static void checkPublicUrls(boolean enabled, String backendUrl, String frontendUrl) {
        if (!enabled) {
            return;
        }
        boolean backendLocal = isLocal(backendUrl);
        boolean frontendLocal = isLocal(frontendUrl);
        if (backendLocal && !frontendLocal) {
            throw new IllegalStateException("ECPay is enabled but BACKEND_URL is " + backendUrl
                    + ": set BACKEND_URL to the public backend origin (e.g. https://<api>.onrender.com)");
        }
        if (frontendLocal && !backendLocal) {
            throw new IllegalStateException("ECPay is enabled but FRONTEND_URL is " + frontendUrl
                    + ": set FRONTEND_URL to the public storefront origin (e.g. https://<shop>.vercel.app)");
        }
    }

    private static boolean isLocal(String url) {
        String host = java.net.URI.create(url).getHost();
        return host == null || host.equals("localhost") || host.equals("127.0.0.1") || host.equals("[::1]")
                || host.endsWith(".localhost");
    }

    public boolean isEnabled() {
        return ecpay.isEnabled();
    }

    @Transactional
    public CheckoutForm startCheckout(User user, String orderNumber) {
        requireEnabled();
        Order order = orderRepository.findByOrderNumberForUpdate(orderNumber)
                .filter(o -> o.getUser().getUserId().equals(user.getUserId()))
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "找不到這筆訂單。"));
        if (order.getPaymentMethod() != PaymentMethod.CREDIT_CARD) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "此訂單不是信用卡付款。");
        }
        if (order.getStatus() != OrderStatus.PENDING_PAYMENT) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "訂單目前為「" + order.getStatus().getLabel() + "」，不需要付款。");
        }
        long attempt = transactionRepository.countByOrder(order) + 1;
        if (attempt > MAX_ATTEMPTS) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "付款嘗試次數過多，請聯絡客服。");
        }
        PaymentTransaction tx = new PaymentTransaction();
        tx.setOrder(order);
        tx.setProvider(PROVIDER);
        tx.setMerchantTradeNo(order.getOrderNumber() + "T" + attempt);
        tx.setAmount(order.getTotalAmount());
        tx.setStatus(PaymentStatus.PENDING);
        transactionRepository.save(tx);

        Map<String, String> params = new LinkedHashMap<>();
        params.put("MerchantID", ecpay.getMerchantId());
        params.put("MerchantTradeNo", tx.getMerchantTradeNo());
        params.put("MerchantTradeDate", LocalDateTime.now(TAIPEI).format(TRADE_DATE));
        params.put("PaymentType", "aio");
        params.put("TotalAmount", String.valueOf(tx.getAmount()));
        params.put("TradeDesc", "TaiwanDivineCha order");
        params.put("ItemName", itemName(order.getItems()));
        params.put("ReturnURL", backendUrl + "/api/payments/ecpay/notify");
        params.put("ClientBackURL", frontendUrl + "/order-complete/" + order.getOrderNumber());
        params.put("ChoosePayment", "Credit");
        params.put("EncryptType", "1");
        params.put(CheckMacValue.FIELD, CheckMacValue.sha256(params, ecpay.getHashKey(), ecpay.getHashIv()));
        log.info("Payment {} started for order {} (attempt {}, {})", tx.getMerchantTradeNo(), order.getOrderNumber(),
                attempt, ecpay.modeName());
        return new CheckoutForm(ecpay.checkoutUrl(backendUrl), params);
    }

    /** @return 回給綠界的純文字：成功 (含重送) 1|OK，簽章 / 資料錯誤 0|… (綠界會重送)。 */
    @Transactional
    public String handleNotify(Map<String, String> params) {
        if (!ecpay.isEnabled()) {
            return "0|Disabled";
        }
        if (!CheckMacValue.verifySha256(params, ecpay.getHashKey(), ecpay.getHashIv())) {
            log.warn("ECPay notify rejected: CheckMacValue mismatch");
            return "0|CheckMacValueError";
        }
        if (!ecpay.getMerchantId().equals(params.get("MerchantID"))) {
            log.warn("ECPay notify rejected: unexpected MerchantID");
            return "0|MerchantIDError";
        }
        String merchantTradeNo = params.getOrDefault("MerchantTradeNo", "");
        String orderNumber = transactionRepository.findOrderNumber(PROVIDER, merchantTradeNo).orElse(null);
        if (orderNumber == null) {
            log.warn("ECPay notify for unknown trade {}", merchantTradeNo);
            return "0|UnknownTrade";
        }
        Order order = orderRepository.findByOrderNumberForUpdate(orderNumber).orElseThrow();
        PaymentTransaction tx = transactionRepository.findForUpdate(PROVIDER, merchantTradeNo).orElseThrow();
        // 持久化內容裡可能已有舊的實體 (open-in-view、模擬付款頁先查過交易)：以鎖定讀取更新成最新狀態再判斷
        entityManager.refresh(order, LockModeType.PESSIMISTIC_WRITE);
        entityManager.refresh(tx, LockModeType.PESSIMISTIC_WRITE);
        if (tx.getStatus() != PaymentStatus.PENDING && tx.getStatus() != PaymentStatus.FAILED) {
            log.info("ECPay notify for {} already processed ({}), ignored", merchantTradeNo, tx.getStatus());
            return OK; // 重送：不重複處理
        }

        boolean success = "1".equals(params.get("RtnCode"));
        boolean simulated = "1".equals(params.get("SimulatePaid"));
        tx.setRtnCode(params.get("RtnCode"));
        tx.setRtnMsg(truncate(params.get("RtnMsg"), 200));
        tx.setPaymentType(truncate(params.get("PaymentType"), 40));
        tx.setSimulated(simulated);
        if (!success) {
            tx.setStatus(PaymentStatus.FAILED);
            transactionRepository.save(tx);
            log.info("Payment {} failed (RtnCode {})", merchantTradeNo, tx.getRtnCode());
            return OK;
        }
        if (simulated && ecpay.getMode() == EcpayProperties.Mode.PRODUCTION) {
            transactionRepository.save(tx);
            log.warn("Payment {}: simulated payment ignored in production", merchantTradeNo);
            return OK;
        }
        if (!Objects.equals(String.valueOf(tx.getAmount()), params.get("TradeAmt"))) {
            log.error("Payment {}: amount mismatch (expected {}), not marked paid", merchantTradeNo, tx.getAmount());
            return "0|AmountMismatch";
        }
        tx.setTradeNo(truncate(params.get("TradeNo"), 30));
        tx.setStatus(PaymentStatus.PAID);
        tx.setPaidAt(LocalDateTime.now());
        transactionRepository.saveAndFlush(tx); // (provider, trade_no) 唯一：同一金流交易不會入帳兩次

        if (order.getStatus() == OrderStatus.PENDING_PAYMENT) {
            orderStatusService.apply(orderNumber, OrderAction.MARK_PAID, null,
                    "綠界信用卡付款 (交易 " + tx.getMerchantTradeNo() + ")", OrderActor.system());
        } else if (order.getStatus() == OrderStatus.CANCELLED || order.getStatus() == OrderStatus.REFUNDED) {
            // 付款通知晚於取消 (例如逾期取消後才完成付款)：訂單不復活，款項退回
            log.warn("Payment {} arrived after order {} was {}, refunding", merchantTradeNo, orderNumber,
                    order.getStatus());
            refundService.refund(tx);
        } else {
            // 已用其他交易付款 (重複付款)：退掉這一筆
            log.warn("Payment {}: order {} already {}, refunding duplicate payment", merchantTradeNo, orderNumber,
                    order.getStatus());
            refundService.refund(tx);
        }
        return OK;
    }

    /** 模擬付款頁：檢查瀏覽器送來的表單簽章 (與綠界收到時相同) 並取出交易 (只在 mock 模式由 controller 呼叫)。 */
    @Transactional(readOnly = true)
    public PaymentTransaction verifyMockCheckout(Map<String, String> params) {
        if (!CheckMacValue.verifySha256(params, ecpay.getHashKey(), ecpay.getHashIv())) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "付款資料驗證失敗。");
        }
        return findMockTransaction(params.getOrDefault("MerchantTradeNo", ""));
    }

    /** 模擬付款頁按下結果：依交易編號取出交易 (含訂單)。 */
    @Transactional(readOnly = true)
    public PaymentTransaction findMockTransaction(String merchantTradeNo) {
        PaymentTransaction tx = transactionRepository.findByProviderAndMerchantTradeNo(PROVIDER, merchantTradeNo)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "找不到這筆付款。"));
        tx.getOrder().getOrderNumber(); // 載入訂單 (lazy)
        return tx;
    }

    /** 模擬金流回呼：產生與綠界相同格式、已簽章的付款結果通知。 */
    public Map<String, String> mockNotifyPayload(PaymentTransaction tx, boolean success) {
        Map<String, String> params = new LinkedHashMap<>();
        params.put("MerchantID", ecpay.getMerchantId());
        params.put("MerchantTradeNo", tx.getMerchantTradeNo());
        params.put("StoreID", "");
        params.put("RtnCode", success ? "1" : "10100058");
        params.put("RtnMsg", success ? "Succeeded" : "Payment failed (mock)");
        params.put("TradeNo", "MOCK" + tx.getMerchantTradeNo());
        params.put("TradeAmt", String.valueOf(tx.getAmount()));
        params.put("PaymentDate", LocalDateTime.now(TAIPEI).format(TRADE_DATE));
        params.put("PaymentType", "Credit_CreditCard");
        params.put("PaymentTypeChargeFee", "0");
        params.put("TradeDate", tx.getCreatedDate().format(TRADE_DATE));
        params.put("SimulatePaid", "0");
        params.put(CheckMacValue.FIELD, CheckMacValue.sha256(params, ecpay.getHashKey(), ecpay.getHashIv()));
        return params;
    }

    @Transactional(readOnly = true)
    public List<PaymentTransactionDto> transactionsOf(Order order) {
        return transactionRepository.findByOrderOrderByIdAsc(order).stream().map(PaymentTransactionDto::of).toList();
    }

    public String orderCompleteUrl(String orderNumber) {
        return frontendUrl + "/order-complete/" + orderNumber;
    }

    private void requireEnabled() {
        if (!ecpay.isEnabled()) {
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "目前未開放信用卡付款。");
        }
    }

    /** 綠界 ItemName：品名以 # 分隔，最長 400 字。 */
    private static String itemName(List<OrderItem> items) {
        String joined = items.stream()
                .map(item -> item.getProductName()
                        + (item.getVariantLabel() != null ? " " + item.getVariantLabel() : "")
                        + " x" + item.getQuantity())
                .map(name -> name.replace("#", " "))
                .collect(Collectors.joining("#"));
        return joined.isEmpty() ? "茶品" : truncate(joined, 200);
    }

    private static String truncate(String value, int max) {
        if (value == null) {
            return null;
        }
        return value.length() <= max ? value : value.substring(0, max);
    }

    private static String stripSlash(String url) {
        return url.endsWith("/") ? url.substring(0, url.length() - 1) : url;
    }
}
