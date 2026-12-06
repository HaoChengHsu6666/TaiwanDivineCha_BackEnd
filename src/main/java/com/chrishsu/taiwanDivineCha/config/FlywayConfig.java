package com.chrishsu.taiwanDivineCha.config;

import db.migration.LegacyIndexesBeforeV2Callback;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/** Flyway callback：Spring Boot 的 FlywayAutoConfiguration 會套用所有 Callback bean。 */
@Configuration
public class FlywayConfig {

    @Bean
    public LegacyIndexesBeforeV2Callback legacyIndexesBeforeV2Callback() {
        return new LegacyIndexesBeforeV2Callback();
    }
}
