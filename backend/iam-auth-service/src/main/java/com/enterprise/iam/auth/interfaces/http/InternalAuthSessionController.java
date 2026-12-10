package com.enterprise.iam.auth.interfaces.http;

import com.enterprise.iam.auth.application.service.SessionQueryUseCase;
import com.enterprise.iam.auth.interfaces.http.dto.ApiResponse;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;
import java.util.Objects;
import java.util.UUID;

/**
 * Internal session revocation endpoints invoked by {@code iam-identity-service}
 * when users are kicked/disabled/password-reset or tenants are disabled (DEF-004).
 */
@RestController
@RequestMapping("/internal/v1/auth/sessions")
@ConditionalOnProperty(prefix = "iam.auth.http", name = "enabled", havingValue = "true")
public class InternalAuthSessionController {

    private final SessionQueryUseCase sessionQueryUseCase;

    public InternalAuthSessionController(SessionQueryUseCase sessionQueryUseCase) {
        this.sessionQueryUseCase = Objects.requireNonNull(sessionQueryUseCase);
    }

    @PostMapping("/revoke-user")
    public ResponseEntity<ApiResponse<Map<String, Integer>>> revokeUserSessions(
            @Valid @RequestBody RevokeUserSessionsRequest request) {
        int revoked = sessionQueryUseCase.revokeUserSessions(
                request.tenantId(), request.userId(), request.reason());
        return ResponseEntity.ok(ApiResponse.ok(Map.of("revokedCount", revoked), UUID.randomUUID().toString()));
    }

    @PostMapping("/revoke-tenant")
    public ResponseEntity<ApiResponse<Map<String, Integer>>> revokeTenantSessions(
            @Valid @RequestBody RevokeTenantSessionsRequest request) {
        int revoked = sessionQueryUseCase.revokeTenantSessions(
                request.tenantId(), request.reason());
        return ResponseEntity.ok(ApiResponse.ok(Map.of("revokedCount", revoked), UUID.randomUUID().toString()));
    }

    @PostMapping("/reset-password-credential")
    public ResponseEntity<ApiResponse<Void>> resetPasswordCredential(
            @Valid @RequestBody ResetPasswordCredentialRequest request) {
        sessionQueryUseCase.upsertPasswordCredentialAndRevoke(
                request.tenantId(), request.userId(), request.passwordPhc());
        return ResponseEntity.ok(ApiResponse.ok(null, UUID.randomUUID().toString()));
    }

    public record RevokeUserSessionsRequest(@NotNull Long tenantId, @NotNull Long userId, String reason) {
    }

    public record RevokeTenantSessionsRequest(@NotNull Long tenantId, String reason) {
    }

    public record ResetPasswordCredentialRequest(
            @NotNull Long tenantId,
            @NotNull Long userId,
            @NotBlank String passwordPhc) {
    }
}
