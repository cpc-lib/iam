package cc.ivera.iam.audit.interfaces.rest;

import cc.ivera.iam.audit.domain.model.AuditArchiveNotConfiguredException;
import cc.ivera.iam.audit.domain.model.AuditArchiveWindowExceededException;
import cc.ivera.iam.audit.domain.model.AuditRetentionPolicyNotFoundException;
import cc.ivera.iam.audit.domain.model.DeadLetterNotFoundException;
import cc.ivera.iam.audit.domain.model.DeadLetterNotReplayableException;
import cc.ivera.iam.audit.domain.model.DeadLetterReplayUnavailableException;
import cc.ivera.iam.audit.domain.model.DeadLetterStateException;
import cc.ivera.iam.common.web.ApiErrorResponses;
import cc.ivera.iam.common.web.ApiResponse;
import cc.ivera.iam.security.delegation.TrustedContextViolationException;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

/**
 * Service-wide exception-to-envelope mapper for {@code iam-audit-service} (DEF-101).
 */
@RestControllerAdvice(basePackages = "cc.ivera.iam.audit.interfaces.rest")
@Order(Ordered.LOWEST_PRECEDENCE)
public class AuditExceptionHandler {

    @ExceptionHandler(TrustedContextViolationException.class)
    public ResponseEntity<ApiResponse<Void>> handleTrustedContextViolation(
            TrustedContextViolationException exception) {
        return ApiErrorResponses.error(HttpStatus.FORBIDDEN, exception.errorCode());
    }

    @ExceptionHandler(AuditArchiveNotConfiguredException.class)
    public ResponseEntity<ApiResponse<Void>> handleArchiveNotConfigured(
            AuditArchiveNotConfiguredException exception) {
        return ApiErrorResponses.error(HttpStatus.SERVICE_UNAVAILABLE, "IAM_AUDIT_ARCHIVE_NOT_CONFIGURED");
    }

    @ExceptionHandler(AuditArchiveWindowExceededException.class)
    public ResponseEntity<ApiResponse<Void>> handleArchiveWindowExceeded(
            AuditArchiveWindowExceededException exception) {
        return ApiErrorResponses.error(HttpStatus.BAD_REQUEST, "IAM_AUDIT_ARCHIVE_WINDOW_EXCEEDED");
    }

    @ExceptionHandler(IllegalArgumentException.class)
    public ResponseEntity<ApiResponse<Void>> handleIllegalArgument(IllegalArgumentException exception) {
        return ApiErrorResponses.error(HttpStatus.BAD_REQUEST, "IAM_INVALID_REQUEST");
    }

    @ExceptionHandler(DeadLetterNotFoundException.class)
    public ResponseEntity<ApiResponse<Void>> handleDeadLetterNotFound(DeadLetterNotFoundException exception) {
        return ApiErrorResponses.error(HttpStatus.NOT_FOUND, "IAM_DEAD_LETTER_NOT_FOUND");
    }

    @ExceptionHandler(AuditRetentionPolicyNotFoundException.class)
    public ResponseEntity<ApiResponse<Void>> handleRetentionPolicyNotFound(
            AuditRetentionPolicyNotFoundException exception) {
        return ApiErrorResponses.error(HttpStatus.NOT_FOUND, "IAM_AUDIT_RETENTION_NOT_FOUND");
    }

    @ExceptionHandler(DeadLetterStateException.class)
    public ResponseEntity<ApiResponse<Void>> handleDeadLetterConflict(DeadLetterStateException exception) {
        return ApiErrorResponses.error(HttpStatus.CONFLICT, "IAM_DEAD_LETTER_CONFLICT");
    }

    @ExceptionHandler(DeadLetterNotReplayableException.class)
    public ResponseEntity<ApiResponse<Void>> handleDeadLetterNotReplayable(
            DeadLetterNotReplayableException exception) {
        return ApiErrorResponses.error(HttpStatus.CONFLICT, "IAM_DEAD_LETTER_NOT_REPLAYABLE");
    }

    @ExceptionHandler(DeadLetterReplayUnavailableException.class)
    public ResponseEntity<ApiResponse<Void>> handleDeadLetterReplayUnavailable(
            DeadLetterReplayUnavailableException exception) {
        return ApiErrorResponses.error(HttpStatus.SERVICE_UNAVAILABLE, exception.getMessage());
    }

    @ExceptionHandler(IllegalStateException.class)
    public ResponseEntity<ApiResponse<Void>> handleIllegalState(IllegalStateException exception) {
        return ApiErrorResponses.error(HttpStatus.CONFLICT, "IAM_AUDIT_CONFLICT");
    }
}
