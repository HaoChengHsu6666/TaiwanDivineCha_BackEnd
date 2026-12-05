package com.chrishsu.taiwanDivineCha.logistics;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.*;

import java.util.Map;

/**
 * 物流回呼。POST /api/logistics/ecpay/notify 為公開 (綠界 server-to-server，回純文字 1|OK)；
 * POST /api/admin/orders/{n}/logistics-simulations 為後台 (ADMIN) 的模擬工具，只在 mock 模式可用。
 */
@Slf4j
@RestController
@RequiredArgsConstructor
public class LogisticsController {

    private final EcpayLogisticsService logisticsService;

    public record SimulateRequest(@NotNull(message = "請選擇物流事件") LogisticsEventType event) {
    }

    @PostMapping(value = "/api/logistics/ecpay/notify", consumes = MediaType.APPLICATION_FORM_URLENCODED_VALUE,
            produces = MediaType.TEXT_PLAIN_VALUE)
    public String notify(@RequestParam Map<String, String> params) {
        try {
            return logisticsService.handleNotify(params);
        } catch (RuntimeException e) {
            log.error("ECPay logistics notify failed for order {}", params.get("MerchantTradeNo"), e);
            return "0|Error";
        }
    }

    @PostMapping("/api/admin/orders/{orderNumber}/logistics-simulations")
    public Map<String, String> simulate(@PathVariable String orderNumber, @Valid @RequestBody SimulateRequest request) {
        return Map.of("result", logisticsService.simulate(orderNumber, request.event()));
    }
}
