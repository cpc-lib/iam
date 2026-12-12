package cc.ivera.iam.workflow.interfaces.http;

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
 * Unified exception-to-envelope mapper for {@code iam-workflow-service} (DEF-087).
 */
@RestControllerAdvice(basePackages = "cc.ivera.iam.workflow.interfaces.http")
@Order(Ordered.LOWEST_PRECEDENCE)
public class WorkflowExceptionHandler {

    @ExceptionHandler(TrustedContextViolationException.class)
    public ResponseEntity<ApiResponse<Void>> handleTrustedContext(TrustedContextViolationException ex) {
        return ApiErrorResponses.error(HttpStatus.FORBIDDEN, ex.errorCode(), ex.getMessage());
    }

    @ExceptionHandler(IllegalArgumentException.class)
    public ResponseEntity<ApiResponse<Void>> handleIllegalArgument(IllegalArgumentException ex) {
        return ApiErrorResponses.error(HttpStatus.BAD_REQUEST, "IAM_INVALID_REQUEST", ex.getMessage());
    }

    @ExceptionHandler(NoSuchElementException.class)
    public ResponseEntity<ApiResponse<Void>> handleNotFound(NoSuchElementException ex) {
        return ApiErrorResponses.error(HttpStatus.NOT_FOUND, "IAM_WORKFLOW_NOT_FOUND", ex.getMessage());
    }

    @ExceptionHandler(IllegalStateException.class)
    public ResponseEntity<ApiResponse<Void>> handleIllegalState(IllegalStateException ex) {
        return ApiErrorResponses.error(HttpStatus.CONFLICT, "IAM_WORKFLOW_CONFLICT", ex.getMessage());
    }
}
