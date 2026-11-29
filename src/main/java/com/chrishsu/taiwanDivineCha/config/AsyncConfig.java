package com.chrishsu.taiwanDivineCha.config;

import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableAsync;

/**
 * 啟用 @Async (使用 Spring Boot 自動設定的 applicationTaskExecutor)。
 * 目前用於訂單通知信：寄信在交易提交後於背景執行，SMTP 變慢或失敗都不影響 API 回應與資料。
 */
@Configuration
@EnableAsync
public class AsyncConfig {
}
