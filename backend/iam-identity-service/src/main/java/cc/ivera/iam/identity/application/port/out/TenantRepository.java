package cc.ivera.iam.identity.application.port.out;

import cc.ivera.iam.identity.domain.model.Tenant;
import cc.ivera.iam.identity.domain.model.TenantStatus;

import java.util.List;
import java.util.Optional;

public interface TenantRepository {

    Tenant save(Tenant tenant);

    Optional<Tenant> findById(long tenantId);

    Optional<Tenant> findByCode(String tenantCode);

    List<Tenant> findAll(String keyword, String status);

    void updateStatus(long tenantId, TenantStatus status, Long expectedVersion);

    void updateName(long tenantId, String tenantName, Long expectedVersion);

    /**
     * Whether the whole-tenant session revocation triggered by disabling is still outstanding.
     * It is persisted separately from the status so a failed iam-auth-service call can be
     * retried after the tenant is already DISABLED (DEF-155).
     */
    default boolean isSessionRevocationPending(long tenantId) {
        return false;
    }

    /** Marks the pending revocation as done; no-op when nothing was pending. */
    default void markSessionRevocationCompleted(long tenantId) {
    }

    /** Disabled tenants whose session revocation has not completed yet, oldest id first. */
    default List<Long> findPendingSessionRevocationTenantIds(int limit) {
        return List.of();
    }
}
