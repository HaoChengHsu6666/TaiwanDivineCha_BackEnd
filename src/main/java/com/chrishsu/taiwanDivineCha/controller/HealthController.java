package com.chrishsu.taiwanDivineCha.controller;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

/**
 * 健康檢查 (Render / Railway 的 health check path)：公開、不查資料庫，只回報程序已啟動並能處理請求。
 * 應用程式在 MySQL / Redis 設定錯誤時根本無法啟動完成，所以能回應就代表啟動成功。
 */
@RestController
@RequestMapping("/api/health")
public class HealthController {

  private static final Map<String, String> UP = Map.of("status", "UP");

  @GetMapping
  public Map<String, String> health() {
    return UP;
  }
}
