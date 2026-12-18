package cc.ivera.iam.auth.interfaces.http;

import cc.ivera.iam.auth.application.port.out.OrphanLoginSessionReconciler;
import cc.ivera.iam.auth.application.service.SessionQueryUseCase;
import cc.ivera.iam.common.web.ApiResponse;
import cc.ivera.iam.observability.trace.TraceContextConstants;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Autowired;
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
    private final OrphanLoginSessionReconciler orphanReconciler;

    public InternalAuthSessionController(SessionQueryUseCase sessionQueryUseCase) {
        this(sessionQueryUseCase, (OrphanLoginSessionReconciler) null);
    }

    @Autowired
    public InternalAuthSessionController(
            SessionQueryUseCase sessionQueryUseCase,
            ObjectProvider<OrphanLoginSessionReconciler> orphanReconcilerProvider) {
        this(sessionQueryUseCase, orphanReconcilerProvider == null ? null : orphanReconcilerProvider.getIfAvailable());
    }

    public InternalAuthSessionController(
            SessionQueryUseCase sessionQueryUseCase,
            OrphanLoginSessionReconciler orphanReconciler) {
        this.sessionQueryUseCase = Objects.requireNonNull(sessionQueryUseCase);
        this.orphanReconciler = orphanReconciler;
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
                request.tenantId(), request.userId(), request.passwordPhc(), Boolean.TRUE.equals(request.requireReset()));
        return ResponseEntity.ok(ApiResponse.ok(null, TraceContextConstants.currentTraceId()));
    }

    @PostMapping("/reconcile-orphans")
    public ResponseEntity<ApiResponse<Map<String, Integer>>> reconcileOrphanSessions() {
        int reconciled = orphanReconciler == null ? 0 : orphanReconciler.reconcileExpired();
        return ResponseEntity.ok(ApiResponse.ok(
                Map.of("processed", reconciled, "converged", reconciled),
                TraceContextConstants.currentTraceId()));
    }

    public record RevokeUserSessionsRequest(@NotNull Long tenantId, @NotNull Long userId, String reason) {
    }

    public record RevokeTenantSessionsRequest(@NotNull Long tenantId, String reason) {
    }

    public record ResetPasswordCredentialRequest(
            @NotNull Long tenantId,
            @NotNull Long userId,
            @NotBlank String passwordPhc,
            Boolean requireReset) {

        public ResetPasswordCredentialRequest(Long tenantId, Long userId, String passwordPhc) {
            this(tenantId, userId, passwordPhc, Boolean.FALSE);
        }
    }
}
