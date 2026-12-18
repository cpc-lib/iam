package cc.ivera.iam.organization.interfaces.rest;

import cc.ivera.iam.common.web.ApiErrorResponses;
import cc.ivera.iam.common.web.ApiResponse;
import cc.ivera.iam.security.delegation.TrustedContextViolationException;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

import java.util.NoSuchElementException;

/**
 * Unified exception-to-envelope mapper for {@code iam-organization-service} (DEF-087).
 */
@RestControllerAdvice(basePackages = "cc.ivera.iam.organization.interfaces.rest")
@Order(Ordered.LOWEST_PRECEDENCE)
public class OrganizationExceptionHandler {

    @ExceptionHandler(TrustedContextViolationException.class)
    public ResponseEntity<ApiResponse<Void>> handleTrustedContext(TrustedContextViolationException ex) {
        return ApiErrorResponses.error(HttpStatus.FORBIDDEN, ex.errorCode());
    }

    @ExceptionHandler(IllegalArgumentException.class)
    public ResponseEntity<ApiResponse<Void>> handleIllegalArgument(IllegalArgumentException ex) {
        return ApiErrorResponses.error(HttpStatus.BAD_REQUEST, "IAM_INVALID_REQUEST");
    }

    @ExceptionHandler(NoSuchElementException.class)
    public ResponseEntity<ApiResponse<Void>> handleNotFound(NoSuchElementException ex) {
        return ApiErrorResponses.error(HttpStatus.NOT_FOUND, "IAM_NOT_FOUND");
    }

    @ExceptionHandler(IllegalStateException.class)
    public ResponseEntity<ApiResponse<Void>> handleIllegalState(IllegalStateException ex) {
        String msg = ex.getMessage() == null ? "" : ex.getMessage();
        String code = "IAM_CONFLICT";
        if (msg.contains("IAM_POSITION_IN_USE")) {
            code = "IAM_POSITION_IN_USE";
        } else if (msg.contains("IAM_ORG_HAS_MEMBERS")) {
            code = "IAM_ORG_HAS_MEMBERS";
        } else if (msg.contains("IAM_ORG_HAS_CHILDREN")) {
            code = "IAM_ORG_HAS_CHILDREN";
        } else if (msg.contains("IAM_ORG_VERSION_CONFLICT") || msg.contains("IAM_OPTIMISTIC_LOCK_ERROR")) {
            code = "IAM_OPTIMISTIC_LOCK_ERROR";
        } else if (msg.contains("IAM_IDENTITY_SERVICE_UNAVAILABLE")) {
            return ApiErrorResponses.error(HttpStatus.SERVICE_UNAVAILABLE, "IAM_IDENTITY_SERVICE_UNAVAILABLE", msg);
        }
        return ApiErrorResponses.error(HttpStatus.CONFLICT, code, msg.isBlank() ? null : msg);
    }
}
