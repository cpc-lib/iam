package com.enterprise.iam.auth.interfaces.http;

import com.enterprise.iam.auth.application.service.SessionQueryUseCase;
import com.enterprise.iam.auth.domain.model.ActiveSession;
import com.enterprise.iam.auth.interfaces.http.dto.ApiResponse;
import com.enterprise.iam.auth.interfaces.http.dto.PageResponse;
import com.enterprise.iam.auth.interfaces.http.dto.RevokeSessionRequest;
import com.enterprise.iam.auth.interfaces.http.dto.SessionDto;
import com.enterprise.iam.security.delegation.TrustedContextViolationException;
import com.enterprise.iam.security.delegation.TrustedRequestContextResolver;
import com.enterprise.iam.security.permission.RequirePermission;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Objects;
import java.util.UUID;

@RestController
@RequestMapping("/admin/v1/sessions")
@ConditionalOnProperty(prefix = "iam.auth.http", name = "enabled", havingValue = "true")
public class AdminSessionController {

    private final SessionQueryUseCase sessionQueryUseCase;

    public AdminSessionController(SessionQueryUseCase sessionQueryUseCase) {
        this.sessionQueryUseCase = Objects.requireNonNull(sessionQueryUseCase);
    }

    @GetMapping
    @RequirePermission(resource = "session", operation = "read")
    public ResponseEntity<ApiResponse<PageResponse<SessionDto>>> listSessions(
            @RequestHeader(value = "X-Tenant-Id", required = false) Long headerTenantId,
            @RequestParam(value = "userId", required = false) Long userId,
            @RequestParam(value = "status", required = false) String status,
            @RequestParam(value = "page", defaultValue = "1") int page,
            @RequestParam(value = "pageSize", defaultValue = "20") int pageSize,
            HttpServletRequest httpRequest) {
        long tenantId = TrustedRequestContextResolver.resolveTenantId(httpRequest, headerTenantId);
        String traceId = UUID.randomUUID().toString();
        var result = sessionQueryUseCase.listSessions(tenantId, userId, status, page, pageSize);
        List<SessionDto> dtos = result.items().stream().map(this::toDto).toList();
        var pageResponse = new PageResponse<>(dtos, result.total(), result.page(), result.pageSize());
        return ResponseEntity.ok(ApiResponse.ok(pageResponse, traceId));
    }

    @PostMapping("/{sessionId}/revoke")
    @RequirePermission(resource = "session", operation = "revoke")
    public ResponseEntity<ApiResponse<Void>> revokeSession(
            @RequestHeader(value = "X-Tenant-Id", required = false) Long headerTenantId,
            @PathVariable long sessionId,
            @RequestBody(required = false) RevokeSessionRequest request,
            HttpServletRequest httpRequest) {
        long tenantId = TrustedRequestContextResolver.resolveTenantId(httpRequest, headerTenantId);
        String traceId = UUID.randomUUID().toString();
        String reason = (request != null) ? request.reason() : "ADMIN_MANUAL_REVOKE";
        sessionQueryUseCase.revokeSession(tenantId, sessionId, reason);
        return ResponseEntity.ok(ApiResponse.ok(null, traceId));
    }

    @ExceptionHandler(TrustedContextViolationException.class)
    public ResponseEntity<ApiResponse<Void>> handleTrustedContextViolation(
            TrustedContextViolationException exception) {
        return ResponseEntity.status(HttpStatus.FORBIDDEN)
                .body(ApiResponse.error(exception.errorCode(), UUID.randomUUID().toString()));
    }

    @ExceptionHandler(IllegalArgumentException.class)
    public ResponseEntity<ApiResponse<Void>> handleIllegalArgument(IllegalArgumentException exception) {
        return ResponseEntity.badRequest()
                .body(ApiResponse.error("IAM_INVALID_REQUEST", UUID.randomUUID().toString()));
    }

    private SessionDto toDto(ActiveSession s) {
        return new SessionDto(
                s.id(),
                s.tenantId(),
                s.sessionId(),
                s.userId(),
                s.status(),
                s.deviceType(),
                s.lastAccessAt(),
                s.idleExpireAt(),
                s.absoluteExpireAt(),
                s.lastStrongAuthAt(),
                s.revokedAt(),
                s.revokeReason(),
                s.sessionVersion(),
                s.createdAt(),
                s.updatedAt()
        );
    }
}
