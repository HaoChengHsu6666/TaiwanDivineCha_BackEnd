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
    // 驗證失敗 / JSON 格式錯誤 → GlobalExceptionHandler 回 400 ProblemDetail (detail / message 為第一個欄位的中文訊息)

}
