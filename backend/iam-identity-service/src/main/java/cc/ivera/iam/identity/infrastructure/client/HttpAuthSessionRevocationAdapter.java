package cc.ivera.iam.identity.infrastructure.client;

import cc.ivera.iam.common.web.client.InternalRestClientFactory;
import cc.ivera.iam.identity.application.port.out.UserSessionRevocationPort;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.MediaType;
import org.springframework.web.client.RestClient;

import java.util.Map;

/**
 * HTTP client adapter invoking {@code iam-auth-service} internal session revocation endpoints
 * instead of cross-database SQL writes to {@code iam_auth.*} (DEF-004).
 */
public final class HttpAuthSessionRevocationAdapter implements UserSessionRevocationPort {

    private static final Logger log = LoggerFactory.getLogger(HttpAuthSessionRevocationAdapter.class);

    private final RestClient restClient;

    public HttpAuthSessionRevocationAdapter(String authBaseUrl) {
        this.restClient = InternalRestClientFactory.create(authBaseUrl);
    }

    @Override
    public void kickUserSessions(long tenantId, long userId) {
        try {
            restClient.post()
                    .uri("/internal/v1/auth/sessions/revoke-user")
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(Map.of("tenantId", tenantId, "userId", userId, "reason", "IDENTITY_USER_REVOKED"))
                    .retrieve()
                    .toBodilessEntity();
        } catch (Exception ex) {
            log.error("Failed to revoke user sessions via iam-auth-service: tenantId={}, userId={}",
                    tenantId, userId, ex);
            throw new IllegalStateException("IAM_AUTH_SERVICE_UNAVAILABLE: unable to revoke user sessions", ex);
        }
    }

    @Override
    public void revokeTenantSessions(long tenantId) {
        try {
            restClient.post()
                    .uri("/internal/v1/auth/sessions/revoke-tenant")
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(Map.of("tenantId", tenantId, "reason", "IDENTITY_TENANT_DISABLED"))
                    .retrieve()
                    .toBodilessEntity();
        } catch (Exception ex) {
            log.error("Failed to revoke tenant sessions via iam-auth-service: tenantId={}", tenantId, ex);
            throw new IllegalStateException("IAM_AUTH_SERVICE_UNAVAILABLE: unable to revoke tenant sessions", ex);
        }
    }

    @Override
    public void resetPasswordCredential(long tenantId, long userId, String passwordPhc) {
        resetPasswordCredential(tenantId, userId, passwordPhc, false);
    }

    @Override
    public void resetPasswordCredential(
            long tenantId, long userId, String passwordPhc, boolean requireReset) {
        try {
            restClient.post()
                    .uri("/internal/v1/auth/sessions/reset-password-credential")
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(Map.of(
                            "tenantId", tenantId,
                            "userId", userId,
                            "passwordPhc", passwordPhc,
                            "requireReset", requireReset))
                    .retrieve()
                    .toBodilessEntity();
        } catch (Exception ex) {
            log.error("Failed to reset password credential via iam-auth-service: tenantId={}, userId={}",
                    tenantId, userId, ex);
            throw new IllegalStateException("IAM_AUTH_SERVICE_UNAVAILABLE: unable to reset password credential", ex);
        }
    }
}
