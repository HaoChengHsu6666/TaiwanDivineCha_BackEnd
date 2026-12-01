package com.chrishsu.taiwanDivineCha.controller;

import lombok.extern.slf4j.Slf4j;
import com.chrishsu.taiwanDivineCha.storage.ProductImageStorage;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.validation.FieldError;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import org.springframework.util.unit.DataSize;
import org.springframework.web.multipart.MaxUploadSizeExceededException;
import org.springframework.web.multipart.MultipartException;
import org.springframework.web.multipart.support.MissingServletRequestPartException;
import org.springframework.web.server.ResponseStatusException;

import java.util.HashMap;
import java.util.Map;

/**
 * 商品、購物車、訂單 (含後台) API 的錯誤回應：一律 {message} 中文訊息，驗證錯誤另含 errors 各欄位訊息；
 * 前端直接顯示 message。
 * (只套用在下列 controller；AuthController / ContactUsController 仍有各自的處理，全站統一屬於 roadmap P2。)
 */
@Slf4j
@RestControllerAdvice(assignableTypes = {
        ProductController.class, AdminProductController.class, CartController.class,
        OrderController.class, AdminOrderController.class, AdminUserController.class, StoreController.class})
public class ApiExceptionHandler {

    private final DataSize maxUploadSize;

    public ApiExceptionHandler(@Value("${spring.servlet.multipart.max-file-size:5MB}") DataSize maxUploadSize) {
        this.maxUploadSize = maxUploadSize;
    }

    /**
     * 上傳超過 multipart 上限 → 413。需搭配 spring.servlet.multipart.resolve-lazily=true：
     * 否則 multipart 在找到 controller 之前就解析，這個限定 controller 的 advice 接不到例外。
     */
    @ExceptionHandler(MaxUploadSizeExceededException.class)
    public ResponseEntity<Map<String, String>> handleMaxUploadSize(MaxUploadSizeExceededException ex) {
        return ResponseEntity.status(HttpStatus.PAYLOAD_TOO_LARGE)
                .body(Map.of("message", ProductImageStorage.tooLargeMessage(maxUploadSize)));
    }

    /** multipart 請求缺少 file 欄位。 */
    @ExceptionHandler(MissingServletRequestPartException.class)
    public ResponseEntity<Map<String, String>> handleMissingPart(MissingServletRequestPartException ex) {
        return ResponseEntity.badRequest().body(Map.of("message", "請選擇要上傳的圖片。"));
    }

    /** 其他 multipart 解析錯誤 (格式錯誤的上傳請求)。 */
    @ExceptionHandler(MultipartException.class)
    public ResponseEntity<Map<String, String>> handleMultipart(MultipartException ex) {
        return ResponseEntity.badRequest().body(Map.of("message", "上傳的檔案無法讀取，請重新上傳。"));
    }

    @ExceptionHandler(MethodArgumentNotValidException.class)
    public ResponseEntity<Map<String, Object>> handleValidation(MethodArgumentNotValidException ex) {
        Map<String, String> errors = new HashMap<>();
        for (FieldError error : ex.getBindingResult().getFieldErrors()) {
            errors.putIfAbsent(error.getField(), error.getDefaultMessage());
        }
        log.debug("Validation errors on fields {}", errors.keySet()); // 只記欄位名，不記使用者輸入
        String message = ex.getBindingResult().getAllErrors().isEmpty()
                ? "資料格式不正確。"
                : ex.getBindingResult().getAllErrors().get(0).getDefaultMessage();
        return ResponseEntity.badRequest().body(Map.of("message", message, "errors", errors));
    }

    /** JSON 格式錯誤或列舉值不認得 (例如寄貨方式不是 HOME_DELIVERY / STORE_PICKUP、分類不是 GREEN_TEA…)。 */
    @ExceptionHandler(HttpMessageNotReadableException.class)
    public ResponseEntity<Map<String, String>> handleUnreadable(HttpMessageNotReadableException ex) {
        return ResponseEntity.badRequest().body(Map.of("message", "資料格式不正確，請重新整理頁面後再試。"));
    }

    /** 查詢參數型別錯誤 (例如 status=foo、from 不是 yyyy-MM-dd)。 */
    @ExceptionHandler(MethodArgumentTypeMismatchException.class)
    public ResponseEntity<Map<String, String>> handleTypeMismatch(MethodArgumentTypeMismatchException ex) {
        return ResponseEntity.badRequest().body(Map.of("message", "查詢條件「" + ex.getName() + "」格式不正確。"));
    }

    @ExceptionHandler(ResponseStatusException.class)
    public ResponseEntity<Map<String, String>> handleStatus(ResponseStatusException ex) {
        String message = ex.getReason() != null ? ex.getReason() : "處理失敗，請稍後再試。";
        return ResponseEntity.status(ex.getStatusCode()).body(Map.of("message", message));
    }
}
