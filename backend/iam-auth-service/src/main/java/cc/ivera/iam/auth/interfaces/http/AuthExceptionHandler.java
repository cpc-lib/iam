package cc.ivera.iam.auth.interfaces.http;

import cc.ivera.iam.auth.infrastructure.persistence.SessionIssuanceException;
import cc.ivera.iam.auth.infrastructure.persistence.SessionLimitExceededException;
import cc.ivera.iam.auth.infrastructure.persistence.PasswordChangeException;
import cc.ivera.iam.auth.domain.exception.PasswordChangeRejectedException;
import cc.ivera.iam.auth.domain.exception.PasswordPolicyViolationException;
import cc.ivera.iam.auth.interfaces.http.dto.AuthResponse;
import cc.ivera.iam.observability.trace.TraceContextConstants;
import cc.ivera.iam.security.delegation.TrustedContextViolationException;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.dao.DataAccessException;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

@RestControllerAdvice(basePackages = "cc.ivera.iam.auth.interfaces.http")
@Order(Ordered.LOWEST_PRECEDENCE)
public class AuthExceptionHandler {

    @ExceptionHandler(TrustedContextViolationException.class)
    ResponseEntity<AuthResponse<Void>> handleTrustedContextViolation(
            TrustedContextViolationException exception) {
        return error(HttpStatus.FORBIDDEN, exception.errorCode());
    }

    @ExceptionHandler(IllegalArgumentException.class)
    ResponseEntity<AuthResponse<Void>> handleIllegalArgument(IllegalArgumentException exception) {
        return error(HttpStatus.BAD_REQUEST, "IAM_INVALID_REQUEST");
    }

    @ExceptionHandler(SessionLimitExceededException.class)
    ResponseEntity<AuthResponse<Void>> handleSessionLimit(SessionLimitExceededException exception) {
        return error(HttpStatus.CONFLICT, "IAM_AUTH_SESSION_LIMIT_REACHED");
    }

    @ExceptionHandler(SessionIssuanceException.class)
    ResponseEntity<AuthResponse<Void>> handleSessionIssuance(SessionIssuanceException exception) {
        return error(HttpStatus.SERVICE_UNAVAILABLE, "IAM_AUTH_DEPENDENCY_UNAVAILABLE");
    }

    @ExceptionHandler(DataAccessException.class)
    ResponseEntity<AuthResponse<Void>> handleDataAccess(DataAccessException exception) {
        return error(HttpStatus.SERVICE_UNAVAILABLE, "IAM_AUTH_DEPENDENCY_UNAVAILABLE");
    }

    @ExceptionHandler(PasswordChangeRejectedException.class)
    ResponseEntity<AuthResponse<Void>> handlePasswordChangeRejected(
            PasswordChangeRejectedException exception) {
        return error(HttpStatus.UNAUTHORIZED, "IAM_AUTH_PASSWORD_CHANGE_REJECTED");
    }

    @ExceptionHandler(PasswordPolicyViolationException.class)
    ResponseEntity<AuthResponse<Void>> handlePasswordPolicyViolation(
            PasswordPolicyViolationException exception) {
        return error(HttpStatus.UNPROCESSABLE_ENTITY, "IAM_AUTH_PASSWORD_POLICY_VIOLATION");
    }

    @ExceptionHandler(PasswordChangeException.class)
    ResponseEntity<AuthResponse<Void>> handlePasswordChangeFailure(
            PasswordChangeException exception) {
        return error(HttpStatus.SERVICE_UNAVAILABLE, "IAM_AUTH_DEPENDENCY_UNAVAILABLE");
    }

    private static ResponseEntity<AuthResponse<Void>> error(HttpStatus status, String code) {
        String traceId = TraceContextConstants.currentTraceId();
        return ResponseEntity.status(status)
                .header(HttpHeaders.CACHE_CONTROL, "no-store")
                .header(HttpHeaders.PRAGMA, "no-cache")
                .body(new AuthResponse<>(false, code, null, traceId));
    }
}
