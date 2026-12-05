package com.chrishsu.taiwanDivineCha.logistics;

import com.chrishsu.taiwanDivineCha.constant.DeliveryMethod;
import com.chrishsu.taiwanDivineCha.constant.OrderAction;
import com.chrishsu.taiwanDivineCha.constant.OrderStatus;
import com.chrishsu.taiwanDivineCha.model.Order;
import com.chrishsu.taiwanDivineCha.payment.ecpay.CheckMacValue;
import com.chrishsu.taiwanDivineCha.payment.ecpay.EcpayProperties;
import com.chrishsu.taiwanDivineCha.repository.OrderRepository;
import com.chrishsu.taiwanDivineCha.service.OrderActor;
import com.chrishsu.taiwanDivineCha.service.OrderStatusService;
import jakarta.persistence.EntityManager;
import jakarta.persistence.LockModeType;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 綠界超商物流狀態通知 (ServerReplyURL)。CheckMacValue 為 MD5。訂單以 MerchantTradeNo = 訂單編號對應。
 * <ul>
 *   <li>到店 (ARRIVED)：記錄 storeArrivedAt (狀態不變，前台提示取貨)。</li>
 *   <li>取貨 (PICKED_UP)：已出貨的超商訂單 → COMPLETE (取貨即付款，paidAt 一併設定)。</li>
 *   <li>退回 (RETURNED)：已出貨的超商訂單 → CANCEL (回補庫存、寄取消信)。</li>
 * </ul>
 * 冪等：先鎖訂單列，再以 (provider, logistics_id, rtn_code) 檢查是否處理過；重送直接回 1|OK。
 * 訂單狀態不符 (例如已被後台手動完成) 時只記錄事件，不改狀態。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class EcpayLogisticsService {

    public static final String PROVIDER = "ECPAY";
    private static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("yyyy/MM/dd HH:mm:ss");

    private final EcpayProperties ecpay;
    private final OrderRepository orderRepository;
    private final LogisticsEventRepository eventRepository;
    private final OrderStatusService orderStatusService;
    private final EntityManager entityManager;

    @Transactional
    public String handleNotify(Map<String, String> params) {
        if (!ecpay.isEnabled()) {
            return "0|Disabled";
        }
        if (!CheckMacValue.verifyMd5(params, ecpay.getHashKey(), ecpay.getHashIv())) {
            log.warn("ECPay logistics notify rejected: CheckMacValue mismatch");
            return "0|CheckMacValueError";
        }
        String orderNumber = params.getOrDefault("MerchantTradeNo", "");
        String logisticsId = params.get("AllPayLogisticsID");
        String rtnCode = params.get("RtnCode");
        if (logisticsId == null || logisticsId.isBlank() || rtnCode == null || rtnCode.isBlank()) {
            return "0|MissingFields";
        }
        Order order = orderRepository.findByOrderNumberForUpdate(orderNumber).orElse(null);
        if (order == null || order.getDeliveryMethod() != DeliveryMethod.STORE_PICKUP) {
            log.warn("ECPay logistics notify for unknown store-pickup order {}", orderNumber);
            return "0|UnknownOrder";
        }
        entityManager.refresh(order, LockModeType.PESSIMISTIC_WRITE); // 持久化內容裡可能是舊實體
        if (eventRepository.existsByProviderAndLogisticsIdAndRtnCode(PROVIDER, logisticsId, rtnCode)) {
            log.info("Logistics event {} {} for order {} already processed", logisticsId, rtnCode, orderNumber);
            return "1|OK";
        }
        LogisticsEventType type = LogisticsEventType.fromCode(rtnCode);
        LogisticsEvent event = new LogisticsEvent();
        event.setOrder(order);
        event.setProvider(PROVIDER);
        event.setLogisticsId(logisticsId.length() > 30 ? logisticsId.substring(0, 30) : logisticsId);
        event.setRtnCode(rtnCode.length() > 20 ? rtnCode.substring(0, 20) : rtnCode);
        event.setEventType(type);
        String msg = params.get("RtnMsg");
        event.setRtnMsg(msg != null && msg.length() > 200 ? msg.substring(0, 200) : msg);
        event.setReceivedAt(LocalDateTime.now());
        eventRepository.saveAndFlush(event);

        boolean shipped = order.getStatus() == OrderStatus.SHIPPED;
        switch (type) {
            case ARRIVED -> {
                if (shipped && order.getStoreArrivedAt() == null) {
                    order.setStoreArrivedAt(LocalDateTime.now());
                }
            }
            case PICKED_UP -> {
                if (shipped) {
                    orderStatusService.apply(orderNumber, OrderAction.COMPLETE, null, "超商取貨完成",
                            OrderActor.system());
                }
            }
            case RETURNED -> {
                if (shipped) {
                    orderStatusService.apply(orderNumber, OrderAction.CANCEL, null,
                            "逾期未至門市取貨，商品已退回", OrderActor.system());
                }
            }
            case OTHER -> { }
        }
        log.info("Logistics event {} ({}) for order {} in status {}", type, rtnCode, orderNumber,
                order.getStatus());
        return "1|OK";
    }

    /** 後台的「模擬物流通知」：產生已簽章的通知並走同一套處理 (只在 mock 模式)。 */
    @Transactional
    public String simulate(String orderNumber, LogisticsEventType type) {
        if (!ecpay.isMock()) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND);
        }
        if (type == LogisticsEventType.OTHER) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "請選擇物流事件。");
        }
        // 先鎖定再檢查，檢查結果在整個交易中有效
        Order order = orderRepository.findByOrderNumberForUpdate(orderNumber)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "找不到這筆訂單。"));
        entityManager.refresh(order, LockModeType.PESSIMISTIC_WRITE);
        if (order.getDeliveryMethod() != DeliveryMethod.STORE_PICKUP || order.getStatus() != OrderStatus.SHIPPED) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "只有已出貨的超商取貨訂單可以模擬物流通知。");
        }
        String reply = handleNotify(mockPayload(order, type));
        if (!reply.startsWith("1|")) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "模擬物流通知失敗：" + reply);
        }
        return reply;
    }

    Map<String, String> mockPayload(Order order, LogisticsEventType type) {
        Map<String, String> params = new LinkedHashMap<>();
        params.put("MerchantID", ecpay.getMerchantId());
        params.put("MerchantTradeNo", order.getOrderNumber());
        params.put("AllPayLogisticsID", order.getTrackingNumber() != null
                ? order.getTrackingNumber() : "MOCK" + order.getOrderNumber());
        params.put("RtnCode", LogisticsEventType.MOCK_CODES.get(type));
        params.put("RtnMsg", type.getLabel() + " (mock)");
        params.put("LogisticsType", "CVS");
        params.put("UpdateStatusDate", LocalDateTime.now(ZoneId.of("Asia/Taipei")).format(DATE));
        params.put(CheckMacValue.FIELD, CheckMacValue.md5(params, ecpay.getHashKey(), ecpay.getHashIv()));
        return params;
    }
}
