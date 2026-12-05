package com.chrishsu.taiwanDivineCha.web;

import jakarta.persistence.LockTimeoutException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.dao.CannotAcquireLockException;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.redis.RedisConnectionFailureException;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.orm.ObjectOptimisticLockingFailureException;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.util.unit.DataSize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

import static org.hamcrest.Matchers.not;
import static org.hamcrest.Matchers.containsString;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * GlobalExceptionHandler 的對應表 (不啟動 Spring，用會丟出各種例外的測試 controller)：
 * 一律 ProblemDetail + 中文 detail/message；鎖競爭 → 409 + Retry-After (不是 500)；後端服務掛掉 → 503；
 * 未預期的錯誤 → 500 通用訊息且不洩漏內部訊息。
 */
class GlobalExceptionHandlerTest {

    @RestController
    static class ThrowingController {
        @GetMapping("/boom/{kind}")
        String boom(@PathVariable String kind) {
            throw switch (kind) {
                case "lock" -> new CannotAcquireLockException("Lock wait timeout exceeded; try restarting transaction");
                case "jpa-lock" -> new LockTimeoutException("lock timeout");
                case "stale" -> new ObjectOptimisticLockingFailureException("ProductVariant", 1L);
                case "integrity" -> new DataIntegrityViolationException("Duplicate entry 'secret@example.com'");
                case "redis" -> new RedisConnectionFailureException("Unable to connect to localhost:6379");
                case "status" -> new ResponseStatusException(HttpStatus.CONFLICT, "「凍頂烏龍（600g）」庫存不足");
                case "bare-status" -> new ResponseStatusException(HttpStatus.NOT_FOUND);
                case "illegal" -> new IllegalArgumentException("密碼需為 8–64 個字元");
                default -> new IllegalStateException("internal secret: jdbc:mysql://db/password=hunter2");
            };
        }

        @GetMapping("/needs-param")
        String needsParam(@RequestParam int page) {
            return "ok " + page;
        }
    }

    private MockMvc mockMvc;

    @BeforeEach
    void setUp() {
        mockMvc = MockMvcBuilders.standaloneSetup(new ThrowingController())
                .setControllerAdvice(new GlobalExceptionHandler(DataSize.ofMegabytes(5)))
                .build();
    }

    @Test
    void lockContentionIsARetryable409NotA500() throws Exception {
        for (String kind : new String[]{"lock", "jpa-lock"}) {
            mockMvc.perform(get("/boom/" + kind))
                    .andExpect(status().isConflict())
                    .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                    .andExpect(header().string(HttpHeaders.RETRY_AFTER, "1"))
                    .andExpect(jsonPath("$.type").value(Problems.LOCK_CONFLICT.toString()))
                    .andExpect(jsonPath("$.title").value("資料狀態衝突"))
                    .andExpect(jsonPath("$.detail", containsString("請稍後再試")))
                    .andExpect(jsonPath("$.message", containsString("請稍後再試")))
                    .andExpect(jsonPath("$.retryable").value(true))
                    .andExpect(jsonPath("$.instance").value("/boom/" + kind));
        }
    }

    @Test
    void conflictsAndOutagesHaveSpecificTypes() throws Exception {
        mockMvc.perform(get("/boom/stale"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.type").value(Problems.CONCURRENT_UPDATE.toString()));
        mockMvc.perform(get("/boom/integrity"))
                .andExpect(status().isConflict())
                .andExpect(content().string(not(containsString("secret@example.com")))); // 不回傳 SQL 訊息
        mockMvc.perform(get("/boom/redis"))
                .andExpect(status().isServiceUnavailable())
                .andExpect(header().exists(HttpHeaders.RETRY_AFTER))
                .andExpect(jsonPath("$.type").value(Problems.SERVICE_UNAVAILABLE.toString()))
                .andExpect(content().string(not(containsString("6379"))));
    }

    @Test
    void serviceMessagesBecomeTheDetail() throws Exception {
        mockMvc.perform(get("/boom/status"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.type").value("about:blank"))
                .andExpect(jsonPath("$.status").value(409))
                .andExpect(jsonPath("$.detail").value("「凍頂烏龍（600g）」庫存不足"))
                .andExpect(jsonPath("$.message").value("「凍頂烏龍（600g）」庫存不足"));
        mockMvc.perform(get("/boom/bare-status"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.message").value("找不到您要的資料。"));
        mockMvc.perform(get("/boom/illegal"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("密碼需為 8–64 個字元"));
    }

    @Test
    void unexpectedErrorsAre500WithoutInternals() throws Exception {
        mockMvc.perform(get("/boom/other"))
                .andExpect(status().isInternalServerError())
                .andExpect(jsonPath("$.title").value("系統錯誤"))
                .andExpect(jsonPath("$.message").value("系統發生錯誤，請稍後再試。"))
                .andExpect(content().string(not(containsString("hunter2"))))
                .andExpect(content().string(not(containsString("IllegalStateException"))));
    }

    @Test
    void springMvcErrorsAreTranslated() throws Exception {
        mockMvc.perform(get("/needs-param"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("缺少必要的參數「page」。"));
        mockMvc.perform(get("/needs-param").param("page", "abc"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("查詢條件「page」格式不正確。"));
        mockMvc.perform(delete("/needs-param"))
                .andExpect(status().isMethodNotAllowed())
                .andExpect(jsonPath("$.message").value("不支援此請求方法。"));
    }
}
