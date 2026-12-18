package cc.ivera.iam.identity.interfaces.http;

import cc.ivera.iam.common.web.ApiErrorResponses;
import cc.ivera.iam.common.web.ApiResponse;
import cc.ivera.iam.identity.domain.model.PlatformGovernanceException;
import cc.ivera.iam.identity.domain.model.UserAssignmentException;
import cc.ivera.iam.security.delegation.TrustedContextViolationException;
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
@RestControllerAdvice(basePackages = "cc.ivera.iam.identity.interfaces.http")
@Order(Ordered.LOWEST_PRECEDENCE)
public class IdentityExceptionHandler {

    @ExceptionHandler(PlatformGovernanceException.class)
    public ResponseEntity<ApiResponse<Void>> handlePlatformGovernanceException(
            PlatformGovernanceException exception) {
        HttpStatus status = HttpStatus.resolve(exception.httpStatus());
        return ApiErrorResponses.error(
                status == null ? HttpStatus.BAD_REQUEST : status,
                exception.errorCode(),
                exception.getMessage());
    }

    @ExceptionHandler(UserAssignmentException.class)
    public ResponseEntity<ApiResponse<Void>> handleUserAssignmentException(UserAssignmentException exception) {
        HttpStatus status = HttpStatus.resolve(exception.httpStatus());
        return ApiErrorResponses.error(
                status == null ? HttpStatus.BAD_REQUEST : status,
                exception.errorCode(),
                exception.getMessage());
    }

    @ExceptionHandler(TrustedContextViolationException.class)
    public ResponseEntity<ApiResponse<Void>> handleTrustedContextViolation(
            TrustedContextViolationException exception) {
        return ApiErrorResponses.error(HttpStatus.FORBIDDEN, exception.errorCode(), exception.getMessage());
    }

    @ExceptionHandler(IllegalArgumentException.class)
    public ResponseEntity<ApiResponse<Void>> handleIllegalArgument(IllegalArgumentException exception) {
        return ApiErrorResponses.error(HttpStatus.BAD_REQUEST, "IAM_INVALID_REQUEST", exception.getMessage());
    }

    @ExceptionHandler(IllegalStateException.class)
    public ResponseEntity<ApiResponse<Void>> handleIllegalState(IllegalStateException exception) {
        return ApiErrorResponses.error(HttpStatus.CONFLICT, "IAM_CONFLICT", exception.getMessage());
    }
}
