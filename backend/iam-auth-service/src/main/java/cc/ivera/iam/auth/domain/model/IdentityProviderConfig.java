package cc.ivera.iam.auth.domain.model;

import java.time.Instant;
import java.util.Set;

/**
 * External Identity Provider (IdP) federation configuration (OIDC / SAML2 / WeWork / DingTalk / Feishu / LDAP)
 * (DEF-169 Phase 2).
 */
public record IdentityProviderConfig(
        long id,
        long tenantId,
        String providerCode,
        String providerType,
        String displayName,
        String issuerUrl,
        String clientId,
        String clientSecretRef,
        String metadataUrl,
        boolean enabled,
        boolean autoProvisionScim,
        Long createdBy,
        Instant createdAt,
        Instant updatedAt) {

    public static final Set<String> VALID_TYPES =
            Set.of("OIDC", "SAML2", "WEWORK", "DINGTALK", "FEISHU", "LDAP");

    public IdentityProviderConfig {
        if (id <= 0 || tenantId <= 0) {
            throw new IllegalArgumentException("provider id and tenantId must be positive");
        }
        if (providerCode == null || !providerCode.matches("^[a-z0-9][a-z0-9_-]{1,63}$")) {
            throw new IllegalArgumentException("providerCode must match ^[a-z0-9][a-z0-9_-]{1,63}$");
        }
        providerType = normalizeType(providerType);
        if (displayName == null || displayName.isBlank() || displayName.length() > 128) {
            throw new IllegalArgumentException("displayName must be 1..128 chars");
        }
    }

    public static String normalizeType(String raw) {
        if (raw == null || raw.isBlank()) {
            throw new IllegalArgumentException("providerType is required");
        }
        String normalized = raw.trim().toUpperCase();
        if (!VALID_TYPES.contains(normalized)) {
            throw new IllegalArgumentException("unsupported providerType: " + raw);
        }
        return normalized;
    }
}
