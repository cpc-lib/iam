package cc.ivera.iam.authorization.application.port.out;

import java.time.Instant;
import java.util.List;

public interface DataScopeRepository {

    long create(long tenantId, String scopeCode, String scopeName, String scopeType, Long customPolicyId);

    /** Read-only tenant listing for the administration console (DEF-178). */
    default List<DataScopeSummary> listByTenant(long tenantId) {
        return List.of();
    }

    /** Updates an active data scope within the tenant (DEF-178). */
    default boolean update(long tenantId, long id, String scopeName, String scopeType, Long customPolicyId) {
        return false;
    }

    /** Soft-deletes an active data scope within the tenant (DEF-178). */
    default boolean softDelete(long tenantId, long id) {
        return false;
    }

    record DataScopeSummary(
            long id,
            String scopeCode,
            String scopeName,
            String scopeType,
            Long customPolicyId,
            long version,
            Instant createdAt) {
    }
}
