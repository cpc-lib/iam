package com.enterprise.iam.identity.interfaces.http;

import com.enterprise.iam.identity.interfaces.http.dto.ApiResponse;
import com.enterprise.iam.observability.trace.TraceContextConstants;
import com.enterprise.iam.security.delegation.TrustedContextViolationException;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

/**
 * Unified exception-to-envelope mapper for {@code iam-identity-service} controllers so
 * missing tenant context or validation errors consistently return 400/403/409 instead
 * of falling through to 500 (DEF-045).
 */
@RestControllerAdvice(basePackages = "com.enterprise.iam.identity.interfaces.http")
@Order(Ordered.LOWEST_PRECEDENCE)
public class IdentityExceptionHandler {

    @ExceptionHandler(TrustedContextViolationException.class)
    public ResponseEntity<ApiResponse<Void>> handleTrustedContextViolation(
            TrustedContextViolationException exception) {
        return ResponseEntity.status(HttpStatus.FORBIDDEN)
                .body(ApiResponse.error(exception.errorCode(), exception.getMessage(), TraceContextConstants.currentTraceId()));
    }

    @ExceptionHandler(IllegalArgumentException.class)
    public ResponseEntity<ApiResponse<Void>> handleIllegalArgument(IllegalArgumentException exception) {
        return ResponseEntity.badRequest()
                .body(ApiResponse.error("IAM_INVALID_REQUEST", exception.getMessage(), TraceContextConstants.currentTraceId()));
    }

    @ExceptionHandler(IllegalStateException.class)
    public ResponseEntity<ApiResponse<Void>> handleIllegalState(IllegalStateException exception) {
        return ResponseEntity.status(HttpStatus.CONFLICT)
                .body(ApiResponse.error("IAM_CONFLICT", exception.getMessage(), TraceContextConstants.currentTraceId()));
    }
}
