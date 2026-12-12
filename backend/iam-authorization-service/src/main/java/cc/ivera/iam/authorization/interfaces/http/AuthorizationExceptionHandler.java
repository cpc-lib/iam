package cc.ivera.iam.authorization.interfaces.http;

import cc.ivera.iam.authorization.application.service.DomainInvariantException;
import cc.ivera.iam.common.web.ApiErrorResponses;
import cc.ivera.iam.common.web.ApiResponse;
import cc.ivera.iam.security.delegation.TrustedContextViolationException;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

@RestControllerAdvice(basePackages = "cc.ivera.iam.authorization.interfaces.http")
@Order(Ordered.LOWEST_PRECEDENCE)
public class AuthorizationExceptionHandler {

    @ExceptionHandler(DomainInvariantException.class)
    public ResponseEntity<ApiResponse<Object>> handleDomainInvariant(DomainInvariantException ex) {
        return ApiErrorResponses.error(HttpStatus.UNPROCESSABLE_ENTITY, "IAM_AUTHZ_INVARIANT_VIOLATION");
    }

    @ExceptionHandler(TrustedContextViolationException.class)
    public ResponseEntity<ApiResponse<Void>> handleTrustedContextViolation(TrustedContextViolationException ex) {
        return ApiErrorResponses.error(HttpStatus.FORBIDDEN, ex.errorCode());
    }

    @ExceptionHandler(IllegalArgumentException.class)
    public ResponseEntity<ApiResponse<Void>> handleIllegalArgument(IllegalArgumentException ex) {
        return ApiErrorResponses.error(HttpStatus.BAD_REQUEST, "IAM_INVALID_REQUEST");
    }

    @ExceptionHandler(IllegalStateException.class)
    public ResponseEntity<ApiResponse<Void>> handleIllegalState(IllegalStateException ex) {
        return ApiErrorResponses.error(HttpStatus.CONFLICT, "IAM_CONFLICT");
    }
}
