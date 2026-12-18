package cc.ivera.iam.auth.infrastructure.persistence.row;

import java.time.Instant;

public record CredentialRow(
        long tenantId,
        long userId,
        String passwordPhc,
        String status,
        Instant lockUntil) {
}
