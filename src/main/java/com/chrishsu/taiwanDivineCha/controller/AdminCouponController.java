package com.chrishsu.taiwanDivineCha.controller;

import com.chrishsu.taiwanDivineCha.dto.admin.ActiveRequest;
import com.chrishsu.taiwanDivineCha.dto.admin.AdminCouponDto;
import com.chrishsu.taiwanDivineCha.dto.admin.AdminCouponRequest;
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

/** 後台優惠碼 (/api/admin/** 僅 ADMIN)。代碼建立後不可修改；修改不會重設已使用次數。 */
@RestController
@RequestMapping("/api/admin/coupons")
@RequiredArgsConstructor
public class AdminCouponController {

    private final AdminPromotionService service;

    @GetMapping
    public List<AdminCouponDto> list() {
        return service.listCoupons();
    }

    @GetMapping("/{id}")
    public AdminCouponDto get(@PathVariable Long id) {
        return service.getCoupon(id);
    }

    @PostMapping
    public ResponseEntity<AdminCouponDto> create(@Valid @RequestBody AdminCouponRequest request) {
        AdminCouponDto created = service.createCoupon(request);
        return ResponseEntity.created(URI.create("/api/admin/coupons/" + created.getId())).body(created);
    }

    @PutMapping("/{id}")
    public AdminCouponDto update(@PathVariable Long id, @Valid @RequestBody AdminCouponRequest request) {
        return service.updateCoupon(id, request);
    }

    @PatchMapping("/{id}/active")
    public AdminCouponDto setActive(@PathVariable Long id, @Valid @RequestBody ActiveRequest request) {
        return service.setCouponActive(id, request.getActive());
    }
}
