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
        return ApiErrorResponses.error(HttpStatus.CONFLICT, "IAM_CONFLICT");
    }
}
