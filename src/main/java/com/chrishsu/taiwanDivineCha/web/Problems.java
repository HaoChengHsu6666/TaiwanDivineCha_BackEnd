package com.chrishsu.taiwanDivineCha.web;

import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.http.HttpStatus;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.MediaType;
import org.springframework.http.ProblemDetail;

import java.io.IOException;
import java.net.URI;
import java.util.Map;

/**
 * 全站錯誤回應格式：RFC 9457 ProblemDetail (application/problem+json)。
 * <ul>
 *   <li>title：狀態的中文標題；detail：給使用者看的中文訊息；instance：請求路徑</li>
 *   <li>message：與 detail 相同 (前端沿用 {message} 讀取)；驗證錯誤另有 errors {欄位: 訊息}</li>
 *   <li>type：特定錯誤有自己的 URI (下列常數)，其餘為 about:blank</li>
 * </ul>
 */
public final class Problems {

    private static final String BASE = "https://taiwandivinecha.example/problems/";
    public static final URI VALIDATION = URI.create(BASE + "validation");
    public static final URI CONCURRENT_UPDATE = URI.create(BASE + "concurrent-update");
    public static final URI LOCK_CONFLICT = URI.create(BASE + "lock-conflict");
    public static final URI SERVICE_UNAVAILABLE = URI.create(BASE + "service-unavailable");
    public static final URI UNAUTHORIZED = URI.create(BASE + "unauthorized");
    public static final URI FORBIDDEN = URI.create(BASE + "forbidden");

    private Problems() {
    }

    public static ProblemDetail of(HttpStatusCode status, String detail) {
        ProblemDetail problem = ProblemDetail.forStatus(status);
        decorate(problem, status, detail);
        return problem;
    }

    /** 補上中文標題、detail 與 message (保留既有的 type / instance / 其他屬性)。 */
    public static void decorate(ProblemDetail problem, HttpStatusCode status, String detail) {
        problem.setTitle(titleFor(status));
        problem.setDetail(detail);
        problem.setProperty("message", detail);
    }

    public static String titleFor(HttpStatusCode status) {
        return switch (status.value()) {
            case 400 -> "請求資料有誤";
            case 401 -> "尚未登入";
            case 403 -> "權限不足";
            case 404 -> "找不到資源";
            case 405 -> "不支援的請求方法";
            case 409 -> "資料狀態衝突";
            case 413 -> "檔案太大";
            case 415 -> "不支援的資料格式";
            case 429 -> "請求過於頻繁";
            case 503 -> "服務暫時無法使用";
            default -> status.is5xxServerError() ? "系統錯誤" : "請求失敗";
        };
    }

    /** 各狀態的預設中文訊息 (沒有更具體的訊息時使用)。 */
    public static String defaultDetail(HttpStatusCode status) {
        return switch (status.value()) {
            case 400 -> "資料格式不正確，請檢查後再試。";
            case 401 -> "請先登入。";
            case 403 -> "您沒有權限執行此操作。";
            case 404 -> "找不到您要的資料。";
            case 405 -> "不支援此請求方法。";
            case 409 -> "資料已被變更，請重新整理後再試。";
            case 413 -> "上傳的內容太大。";
            case 415 -> "不支援此資料格式。";
            case 429 -> "操作太頻繁，請稍後再試。";
            case 503 -> "服務暫時無法使用，請稍後再試。";
            default -> status.is5xxServerError() ? "系統發生錯誤，請稍後再試。" : "處理失敗，請稍後再試。";
        };
    }

    /** 在 Spring MVC 之外 (Security 的 401 / 403、限流 filter) 直接寫出 ProblemDetail。 */
    public static void write(HttpServletRequest request, HttpServletResponse response, ObjectMapper objectMapper,
                             HttpStatus status, URI type, String detail) throws IOException {
        write(request, response, objectMapper, status, type, detail, Map.of());
    }

    public static void write(HttpServletRequest request, HttpServletResponse response, ObjectMapper objectMapper,
                             HttpStatus status, URI type, String detail, Map<String, Object> properties)
            throws IOException {
        ProblemDetail problem = of(status, detail);
        properties.forEach(problem::setProperty);
        problem.setType(type);
        problem.setInstance(URI.create(request.getRequestURI()));
        response.setStatus(status.value());
        response.setContentType(MediaType.APPLICATION_PROBLEM_JSON_VALUE);
        response.setCharacterEncoding("UTF-8");
        objectMapper.writeValue(response.getOutputStream(), problem);
    }
}
