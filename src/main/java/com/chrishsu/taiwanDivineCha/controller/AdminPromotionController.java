package com.chrishsu.taiwanDivineCha.controller;

import com.chrishsu.taiwanDivineCha.dto.admin.ActiveRequest;
import com.chrishsu.taiwanDivineCha.dto.admin.AdminPromotionDto;
import com.chrishsu.taiwanDivineCha.dto.admin.AdminPromotionRequest;
import com.chrishsu.taiwanDivineCha.service.AdminPromotionService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.net.URI;
import java.util.List;

/** 後台自動促銷 (/api/admin/** 僅 ADMIN)。寫入後前台計價的促銷快取在交易提交後自動更新。 */
@RestController
@RequestMapping("/api/admin/promotions")
@RequiredArgsConstructor
public class AdminPromotionController {

    private final AdminPromotionService service;

    /** 全部促銷 (含停用、未開始、已結束)，優先序高的在前。 */
    @GetMapping
    public List<AdminPromotionDto> list() {
        return service.listPromotions();
    }

    @GetMapping("/{id}")
    public AdminPromotionDto get(@PathVariable Long id) {
        return service.getPromotion(id);
    }

    @PostMapping
    public ResponseEntity<AdminPromotionDto> create(@Valid @RequestBody AdminPromotionRequest request) {
        AdminPromotionDto created = service.createPromotion(request);
        return ResponseEntity.created(URI.create("/api/admin/promotions/" + created.getId())).body(created);
    }

    @PutMapping("/{id}")
    public AdminPromotionDto update(@PathVariable Long id, @Valid @RequestBody AdminPromotionRequest request) {
        return service.updatePromotion(id, request);
    }

    @PatchMapping("/{id}/active")
    public AdminPromotionDto setActive(@PathVariable Long id, @Valid @RequestBody ActiveRequest request) {
        return service.setPromotionActive(id, request.getActive());
    }
}
