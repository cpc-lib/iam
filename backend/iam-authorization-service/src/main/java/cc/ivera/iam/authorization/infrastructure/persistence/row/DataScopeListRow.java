package cc.ivera.iam.authorization.infrastructure.persistence.row;

import java.time.Instant;

/** Read-model row for tenant data scope list queries (DEF-178). */
public record DataScopeListRow(
        Long id,
        String scopeCode,
        String scopeName,
        String scopeType,
        Long customPolicyId,
        Long version,
        Instant createdAt) {
}
