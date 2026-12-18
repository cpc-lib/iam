package cc.ivera.iam.auth.infrastructure.persistence.row;

import java.time.Instant;

public record OidcClientRow(
        long id,
        long tenantId,
        String clientId,
        String clientName,
        String clientSecretHash,
        String redirectUrisJson,
        String grantTypesJson,
        String scopesJson,
        boolean pkceRequired,
        String status,
        Long createdBy,
        Instant createdAt,
        Instant updatedAt) {
}
