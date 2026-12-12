package cc.ivera.iam.common.web;

import cc.ivera.iam.observability.trace.TraceContextConstants;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;

/**
 * 统一错误响应装配工具：集中解析当前请求 traceId 并组装 {@link ApiResponse} 错误信封，
 * 使各服务 {@code *ExceptionHandler} 只保留自身专属的「异常 → (HTTP 状态, 错误码)」映射。
 */
public final class ApiErrorResponses {

    private ApiErrorResponses() {
    }

    /** 组装不含 {@code message} 字段的错误信封（JSON 中 {@code message} 缺省不出现）。 */
    public static <T> ResponseEntity<ApiResponse<T>> error(HttpStatus status, String code) {
        return ResponseEntity.status(status)
                .body(ApiResponse.error(code, TraceContextConstants.currentTraceId()));
    }

    /** 组装携带 {@code message} 字段的错误信封。 */
    public static <T> ResponseEntity<ApiResponse<T>> error(HttpStatus status, String code, String message) {
        return ResponseEntity.status(status)
                .body(ApiResponse.error(code, message, TraceContextConstants.currentTraceId()));
    }
}
