package com.chrishsu.taiwanDivineCha.config;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.CacheControl;
import org.springframework.web.servlet.config.annotation.ResourceHandlerRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

import java.nio.file.Path;
import java.time.Duration;

/**
 * 公開提供上傳的檔案：GET /uploads/** → app.upload.dir (預設 ./uploads)。SecurityConfig 允許匿名讀取。
 * 檔名都是 UUID (內容不會變)，所以可放心讓瀏覽器長期快取。
 */
@Configuration
public class WebMvcConfig implements WebMvcConfigurer {

    private final String uploadLocation;

    public WebMvcConfig(@Value("${app.upload.dir:./uploads}") String uploadRoot) {
        String uri = Path.of(uploadRoot).toAbsolutePath().normalize().toUri().toString();
        this.uploadLocation = uri.endsWith("/") ? uri : uri + "/"; // 資源位置必須以 / 結尾
    }

    @Override
    public void addResourceHandlers(ResourceHandlerRegistry registry) {
        registry.addResourceHandler("/uploads/**")
                .addResourceLocations(uploadLocation)
                .setCacheControl(CacheControl.maxAge(Duration.ofDays(30)).cachePublic());
    }
}
