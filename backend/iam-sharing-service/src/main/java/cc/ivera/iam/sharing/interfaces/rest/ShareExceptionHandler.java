package cc.ivera.iam.sharing.interfaces.rest;

import cc.ivera.iam.observability.trace.TraceContextConstants;
import cc.ivera.iam.security.delegation.TrustedContextViolationException;
import cc.ivera.iam.sharing.application.exception.ShareDomainInvariantException;
import cc.ivera.iam.sharing.interfaces.rest.dto.ErrorResponse;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

/**
 * Maps share security/domain invariant and conflict failures to consistent HTTP status envelopes (DEF-087).
 */
@RestControllerAdvice(basePackages = "cc.ivera.iam.sharing.interfaces.rest")
@ConditionalOnProperty(prefix = "iam.sharing", name = "enabled", havingValue = "true")
@Order(Ordered.HIGHEST_PRECEDENCE)
public class ShareExceptionHandler {

    @ExceptionHandler(ShareDomainInvariantException.class)
    public ResponseEntity<ErrorResponse> handleInvariant(ShareDomainInvariantException ex) {
        return error(HttpStatus.UNPROCESSABLE_ENTITY, ShareDomainInvariantException.CODE, ex.getMessage());
    }

    @ExceptionHandler(TrustedContextViolationException.class)
    public ResponseEntity<ErrorResponse> handleTrustedContext(TrustedContextViolationException ex) {
        return error(HttpStatus.FORBIDDEN, ex.errorCode(), ex.getMessage());
    }

    @ExceptionHandler(IllegalArgumentException.class)
    public ResponseEntity<ErrorResponse> handleIllegalArgument(IllegalArgumentException ex) {
        return error(HttpStatus.BAD_REQUEST, "IAM_INVALID_REQUEST", ex.getMessage());
    }

    @ExceptionHandler(IllegalStateException.class)
    public ResponseEntity<ErrorResponse> handleIllegalState(IllegalStateException ex) {
        return error(HttpStatus.CONFLICT, "IAM_CONFLICT", ex.getMessage());
    }

    private static ResponseEntity<ErrorResponse> error(HttpStatus status, String code, String message) {
        return ResponseEntity.status(status)
                .body(ErrorResponse.error(code, message, TraceContextConstants.currentTraceId()));
    }
}
