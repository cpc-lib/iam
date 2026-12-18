package cc.ivera.iam.auth.infrastructure.persistence.row;

import java.time.Instant;

public record IdentityProviderRow(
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
}
