package com.chrishsu.taiwanDivineCha.controller;

import lombok.extern.slf4j.Slf4j;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.validation.FieldError;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import org.springframework.web.server.ResponseStatusException;

import java.util.HashMap;
import java.util.Map;

/**
 * 訂單相關 API (顧客端 OrderController 與後台 AdminOrderController) 的錯誤回應：一律 {message} 中文訊息，
 * 驗證錯誤另含 errors 各欄位訊息；前端直接顯示 message。
 * (只套用在這兩個 controller；全站統一的 @RestControllerAdvice 屬於 roadmap P2。)
 */
@Slf4j
@RestControllerAdvice(assignableTypes = {OrderController.class, AdminOrderController.class})
public class OrderApiExceptionHandler {

    @ExceptionHandler(MethodArgumentNotValidException.class)
    public ResponseEntity<Map<String, Object>> handleValidation(MethodArgumentNotValidException ex) {
        Map<String, String> errors = new HashMap<>();
        for (FieldError error : ex.getBindingResult().getFieldErrors()) {
            errors.putIfAbsent(error.getField(), error.getDefaultMessage());
        }
        log.debug("Order validation errors on fields {}", errors.keySet()); // 只記欄位名，不記使用者輸入
        String message = ex.getBindingResult().getAllErrors().isEmpty()
                ? "訂單資料格式不正確。"
                : ex.getBindingResult().getAllErrors().get(0).getDefaultMessage();
        return ResponseEntity.badRequest().body(Map.of("message", message, "errors", errors));
    }

    /** JSON 格式錯誤或列舉值不認得 (例如寄貨方式不是 HOME_DELIVERY / STORE_PICKUP)。 */
    @ExceptionHandler(HttpMessageNotReadableException.class)
    public ResponseEntity<Map<String, String>> handleUnreadable(HttpMessageNotReadableException ex) {
        return ResponseEntity.badRequest().body(Map.of("message", "訂單資料格式不正確，請重新整理頁面後再試。"));
    }

    /** 查詢參數型別錯誤 (例如 status=foo、from 不是 yyyy-MM-dd)。 */
    @ExceptionHandler(MethodArgumentTypeMismatchException.class)
    public ResponseEntity<Map<String, String>> handleTypeMismatch(MethodArgumentTypeMismatchException ex) {
        return ResponseEntity.badRequest().body(Map.of("message", "查詢條件「" + ex.getName() + "」格式不正確。"));
    }

    @ExceptionHandler(ResponseStatusException.class)
    public ResponseEntity<Map<String, String>> handleStatus(ResponseStatusException ex) {
        String message = ex.getReason() != null ? ex.getReason() : "訂單處理失敗，請稍後再試。";
        return ResponseEntity.status(ex.getStatusCode()).body(Map.of("message", message));
    }
}
