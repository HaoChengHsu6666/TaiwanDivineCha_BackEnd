package com.chrishsu.taiwanDivineCha.controller;

import com.chrishsu.taiwanDivineCha.dto.ApiResponse;
import com.chrishsu.taiwanDivineCha.dto.ContactUsRequest;
import com.chrishsu.taiwanDivineCha.service.ContactUsService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.validation.FieldError;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequiredArgsConstructor
public class ContactUsController {

    private final ContactUsService contactUsService;

    @PostMapping("/api/contactUs")
    public ResponseEntity<ApiResponse> createContactUs(@Valid @RequestBody ContactUsRequest request) {
        contactUsService.createContactUs(request);
        return ResponseEntity.status(HttpStatus.CREATED).body(new ApiResponse(true, "表單已成功提交"));
    }

    // 驗證失敗：回 400 與第一個欄位的中文錯誤訊息，格式與成功時相同 (ApiResponse)
    @ExceptionHandler(MethodArgumentNotValidException.class)
    public ResponseEntity<ApiResponse> handleValidation(MethodArgumentNotValidException ex) {
        String message = ex.getBindingResult().getFieldErrors().stream()
                .findFirst()
                .map(FieldError::getDefaultMessage)
                .orElse("表單資料不正確");
        return ResponseEntity.badRequest().body(new ApiResponse(false, message));
    }

    // JSON 格式錯誤 (例如日期或數字格式不符)
    @ExceptionHandler(HttpMessageNotReadableException.class)
    public ResponseEntity<ApiResponse> handleUnreadable(HttpMessageNotReadableException ex) {
        return ResponseEntity.badRequest().body(new ApiResponse(false, "表單資料格式不正確"));
    }
}
