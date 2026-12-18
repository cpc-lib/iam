package cc.ivera.iam.authorization.application.port.out;

import java.util.List;

public interface FieldPolicyRepository {

    long create(long tenantId, long resourceId, long operationId, long fieldId,
                boolean readable, boolean writable, boolean hidden,
                Long maskStrategyId, int priority);

    /** Read-only tenant listing for the administration console (DEF-178). */
    default List<FieldPolicySummary> listByTenant(long tenantId) {
        return List.of();
    }

    /** Updates an active field policy within the tenant (DEF-178). */
    default boolean update(long tenantId, long id, boolean readable, boolean writable, boolean hidden,
                           Long maskStrategyId, int priority) {
        return false;
    }

    /** Soft-deletes (disables) an active field policy within the tenant (DEF-178). */
    default boolean softDelete(long tenantId, long id) {
        return false;
    }

    record FieldPolicySummary(
            long id,
            long resourceId,
            String resourceCode,
            long operationId,
            String operationCode,
            long fieldId,
            String fieldCode,
            boolean readable,
            boolean writable,
            boolean hidden,
            Long maskStrategyId,
            int priority,
            long version) {
    }
}
