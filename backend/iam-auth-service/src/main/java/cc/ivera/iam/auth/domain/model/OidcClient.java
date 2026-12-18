package cc.ivera.iam.auth.domain.model;

import java.time.Instant;
import java.util.List;

/**
 * Registered OAuth2 / OIDC relying party client (DEF-169 Phase 2).
 */
public record OidcClient(
        long id,
        long tenantId,
        String clientId,
        String clientName,
        String clientSecretHash,
        List<String> redirectUris,
        List<String> grantTypes,
        List<String> scopes,
        boolean pkceRequired,
        String status,
        Long createdBy,
        Instant createdAt,
        Instant updatedAt) {

    public OidcClient {
        if (id <= 0 || tenantId <= 0) {
            throw new IllegalArgumentException("client id and tenantId must be positive");
        }
        if (clientId == null || clientId.isBlank() || clientId.length() > 96) {
            throw new IllegalArgumentException("clientId must be 1..96 chars");
        }
        if (clientName == null || clientName.isBlank() || clientName.length() > 128) {
            throw new IllegalArgumentException("clientName must be 1..128 chars");
        }
        if (redirectUris == null || redirectUris.isEmpty()) {
            throw new IllegalArgumentException("at least one redirectUri is required");
        }
        redirectUris = List.copyOf(redirectUris);
        grantTypes = grantTypes == null || grantTypes.isEmpty()
                ? List.of("authorization_code")
                : List.copyOf(grantTypes);
        scopes = scopes == null || scopes.isEmpty()
                ? List.of("openid", "profile", "email")
                : List.copyOf(scopes);
    }

    public boolean isActive() {
        return "ACTIVE".equals(status);
    }

    public boolean isConfidential() {
        return clientSecretHash != null && !clientSecretHash.isBlank();
    }

    public boolean allowsRedirectUri(String redirectUri) {
        return redirectUri != null && redirectUris.contains(redirectUri);
    }
}
