package com.chrishsu.taiwanDivineCha.web;

import com.chrishsu.taiwanDivineCha.exception.InvalidTokenException;
import com.chrishsu.taiwanDivineCha.exception.ResourceNotFoundException;
import com.chrishsu.taiwanDivineCha.exception.UserAlreadyExistsException;
import com.chrishsu.taiwanDivineCha.storage.ProductImageStorage;
import jakarta.persistence.LockTimeoutException;
import jakarta.persistence.PessimisticLockException;
import jakarta.servlet.http.HttpServletRequest;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.TypeMismatchException;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.dao.PessimisticLockingFailureException;
import org.springframework.dao.QueryTimeoutException;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.lang.NonNull;
import org.springframework.lang.Nullable;
import org.springframework.orm.ObjectOptimisticLockingFailureException;
import org.springframework.transaction.CannotCreateTransactionException;
import org.springframework.util.unit.DataSize;
import org.springframework.validation.FieldError;
import org.springframework.web.HttpMediaTypeNotSupportedException;
import org.springframework.web.HttpRequestMethodNotSupportedException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.MissingServletRequestParameterException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.context.request.ServletWebRequest;
import org.springframework.web.context.request.WebRequest;
import org.springframework.web.multipart.MaxUploadSizeExceededException;
import org.springframework.web.multipart.MultipartException;
import org.springframework.web.multipart.support.MissingServletRequestPartException;
import org.springframework.web.servlet.mvc.method.annotation.ResponseEntityExceptionHandler;
import org.springframework.web.servlet.resource.NoResourceFoundException;
import org.springframework.web.server.ResponseStatusException;

import java.net.URI;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 全站唯一的錯誤處理：所有 controller 的例外都轉成 RFC 9457 ProblemDetail (格式見 {@link Problems})，
 * detail / message 一律是可以直接顯示的中文。
 * <p>
 * 服務層請丟 {@code ResponseStatusException(status, "中文訊息")}；訊息會原樣成為 detail。
 * 鎖等待逾時 / 死結 (例如結帳同時扣同一個規格) → 409 + Retry-After，不會變成 500；
 * 資料庫 / Redis 連不上 → 503。其他未預期的例外 → 500 通用訊息，詳細內容只寫進 log (不回給用戶端)。
 * <p>
 * Spring Security 擋下的 401 / 403 不經過這裡，由 SecurityConfig 的 entry point / access denied handler
 * 用 {@link Problems#write} 寫出同樣的格式。
 */
@Slf4j
@RestControllerAdvice
public class GlobalExceptionHandler extends ResponseEntityExceptionHandler {

    private final DataSize maxUploadSize;

    public GlobalExceptionHandler(@Value("${spring.servlet.multipart.max-file-size:5MB}") DataSize maxUploadSize) {
        this.maxUploadSize = maxUploadSize;
    }

    // ---------- Spring MVC 標準例外 (由父類別分派) 統一補上中文 ----------

    @Override
    protected ResponseEntity<Object> handleExceptionInternal(@NonNull Exception ex, @Nullable Object body,
                                                             @NonNull HttpHeaders headers, @NonNull HttpStatusCode status,
                                                             @NonNull WebRequest request) {
        ProblemDetail problem = body instanceof ProblemDetail pd ? pd : ProblemDetail.forStatus(status);
        Problems.decorate(problem, status, detailFor(ex, status));
        if (problem.getInstance() == null && request instanceof ServletWebRequest servlet) {
            problem.setInstance(URI.create(servlet.getRequest().getRequestURI()));
        }
        if (ex instanceof MethodArgumentNotValidException invalid) {
            problem.setType(Problems.VALIDATION);
            problem.setProperty("errors", fieldErrors(invalid));
        }
        return super.handleExceptionInternal(ex, problem, headers, status, request);
    }

    private String detailFor(Exception ex, HttpStatusCode status) {
        if (ex instanceof ResponseStatusException rse && rse.getReason() != null) {
            return rse.getReason(); // 服務層的中文訊息
        }
        if (ex instanceof MethodArgumentNotValidException invalid) {
            log.debug("Validation errors on fields {}", fieldErrors(invalid).keySet()); // 只記欄位名，不記使用者輸入
            return invalid.getBindingResult().getAllErrors().isEmpty()
                    ? "資料格式不正確。"
                    : invalid.getBindingResult().getAllErrors().get(0).getDefaultMessage();
        }
        if (ex instanceof HttpMessageNotReadableException) {
            return "資料格式不正確，請重新整理頁面後再試。"; // JSON 壞掉或列舉值不認得
        }
        if (ex instanceof TypeMismatchException mismatch) {
            String name = mismatch.getPropertyName() != null ? mismatch.getPropertyName() : "參數";
            return "查詢條件「" + name + "」格式不正確。";
        }
        if (ex instanceof MissingServletRequestParameterException missing) {
            return "缺少必要的參數「" + missing.getParameterName() + "」。";
        }
        if (ex instanceof MissingServletRequestPartException) {
            return "請選擇要上傳的圖片。";
        }
        if (ex instanceof MaxUploadSizeExceededException) {
            return ProductImageStorage.tooLargeMessage(maxUploadSize);
        }
        if (ex instanceof NoResourceFoundException) {
            return "找不到此路徑。";
        }
        if (ex instanceof HttpRequestMethodNotSupportedException) {
            return "不支援此請求方法。";
        }
        if (ex instanceof HttpMediaTypeNotSupportedException) {
            return "不支援此資料格式。";
        }
        return Problems.defaultDetail(status);
    }

    private static Map<String, String> fieldErrors(MethodArgumentNotValidException ex) {
        Map<String, String> errors = new LinkedHashMap<>();
        ex.getBindingResult().getAllErrors().forEach(error -> {
            String field = error instanceof FieldError fieldError ? fieldError.getField() : error.getObjectName();
            errors.putIfAbsent(field, error.getDefaultMessage());
        });
        return errors;
    }

    // ---------- 其他例外 ----------

    /** 其他 multipart 解析錯誤 (格式錯誤的上傳請求)；超過大小由父類別處理為 413。 */
    @ExceptionHandler(MultipartException.class)
    public ProblemDetail handleMultipart(MultipartException ex, HttpServletRequest request) {
        return problem(HttpStatus.BAD_REQUEST, null, "上傳的檔案無法讀取，請重新上傳。", request);
    }

    /** 後台同時修改同一筆資料：@Version 樂觀鎖在寫入時擋下後送出的那一筆。 */
    @ExceptionHandler(ObjectOptimisticLockingFailureException.class)
    public ProblemDetail handleOptimisticLock(ObjectOptimisticLockingFailureException ex, HttpServletRequest request) {
        return problem(HttpStatus.CONFLICT, Problems.CONCURRENT_UPDATE, "此資料已被其他人修改，請重新整理後再試。", request);
    }

    /**
     * 等不到資料列鎖 (鎖等待逾時、死結被資料庫選為犧牲者、查詢逾時)：多半是很多人同時結帳同一個商品。
     * 交易已整筆回滾，可以直接重試 → 409 + Retry-After，絕不回 500。
     */
    @ExceptionHandler({PessimisticLockingFailureException.class, LockTimeoutException.class,
            PessimisticLockException.class, QueryTimeoutException.class})
    public ResponseEntity<ProblemDetail> handleLockContention(Exception ex, HttpServletRequest request) {
        log.warn("Lock contention on {} {} ({})", request.getMethod(), request.getRequestURI(), ex.getClass().getSimpleName());
        ProblemDetail problem = problem(HttpStatus.CONFLICT, Problems.LOCK_CONFLICT,
                "目前購買的人較多，系統忙碌中，請稍後再試一次。", request);
        problem.setProperty("retryable", true);
        return ResponseEntity.status(HttpStatus.CONFLICT).header(HttpHeaders.RETRY_AFTER, "1").body(problem);
    }

    /** 唯一鍵 / 外鍵 / CHECK 衝突 (例如同時新增相同料號、庫存不可小於 0)。 */
    @ExceptionHandler(DataIntegrityViolationException.class)
    public ProblemDetail handleIntegrity(DataIntegrityViolationException ex, HttpServletRequest request) {
        log.warn("Data integrity violation on {} {} ({})", request.getMethod(), request.getRequestURI(),
                ex.getMostSpecificCause().getClass().getSimpleName()); // 不記 SQL 訊息 (可能含使用者資料)
        return problem(HttpStatus.CONFLICT, null, "資料與現有內容衝突，請重新整理後再試。", request);
    }

    /** 資料庫或 Redis 暫時連不上。 */
    @ExceptionHandler({DataAccessResourceFailureException.class, CannotCreateTransactionException.class})
    public ResponseEntity<ProblemDetail> handleUnavailable(Exception ex, HttpServletRequest request) {
        log.error("Backing service unavailable on {} {} ({})", request.getMethod(), request.getRequestURI(),
                ex.getClass().getSimpleName());
        return ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE).header(HttpHeaders.RETRY_AFTER, "5")
                .body(problem(HttpStatus.SERVICE_UNAVAILABLE, Problems.SERVICE_UNAVAILABLE,
                        "服務暫時無法使用，請稍後再試。", request));
    }

    @ExceptionHandler(UserAlreadyExistsException.class)
    public ProblemDetail handleUserExists(UserAlreadyExistsException ex, HttpServletRequest request) {
        log.info("Registration rejected: email already verified");
        return problem(HttpStatus.CONFLICT, null, "此電子郵件已完成註冊，請直接登入；忘記密碼請使用「忘記密碼」。", request);
    }

    /** 驗證 / 重設密碼連結無效或過期 (訊息已是中文)。 */
    @ExceptionHandler(InvalidTokenException.class)
    public ProblemDetail handleInvalidToken(InvalidTokenException ex, HttpServletRequest request) {
        log.info("Token rejected: {}", ex.getMessage());
        return problem(HttpStatus.BAD_REQUEST, null, ex.getMessage(), request);
    }

    @ExceptionHandler(ResourceNotFoundException.class)
    public ProblemDetail handleNotFound(ResourceNotFoundException ex, HttpServletRequest request) {
        return problem(HttpStatus.NOT_FOUND, null, Problems.defaultDetail(HttpStatus.NOT_FOUND), request);
    }

    /** 服務層的參數檢查 (例如密碼規則 PasswordPolicy.MESSAGE)。訊息須為可顯示的中文。 */
    @ExceptionHandler(IllegalArgumentException.class)
    public ProblemDetail handleIllegalArgument(IllegalArgumentException ex, HttpServletRequest request) {
        log.info("Request rejected on {} {}: {}", request.getMethod(), request.getRequestURI(), ex.getMessage());
        return problem(HttpStatus.BAD_REQUEST, null, ex.getMessage(), request);
    }

    /** 未預期的錯誤：完整堆疊只進 log，用戶端只看到通用訊息。 */
    @ExceptionHandler(Exception.class)
    public ProblemDetail handleUnexpected(Exception ex, HttpServletRequest request) {
        log.error("Unhandled error on {} {}", request.getMethod(), request.getRequestURI(), ex);
        return problem(HttpStatus.INTERNAL_SERVER_ERROR, null, Problems.defaultDetail(HttpStatus.INTERNAL_SERVER_ERROR), request);
    }

    private static ProblemDetail problem(HttpStatus status, URI type, String detail, HttpServletRequest request) {
        ProblemDetail problem = Problems.of(status, detail);
        if (type != null) {
            problem.setType(type);
        }
        problem.setInstance(URI.create(request.getRequestURI()));
        return problem;
    }
}
