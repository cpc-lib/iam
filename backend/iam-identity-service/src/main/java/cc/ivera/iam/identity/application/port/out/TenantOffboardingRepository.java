package cc.ivera.iam.identity.application.port.out;

import cc.ivera.iam.identity.domain.model.TenantOffboardingJob;

import java.time.Instant;
import java.util.Optional;

public interface TenantOffboardingRepository {

    Optional<TenantOffboardingJob> findLatestByTenantId(long tenantId);

    void insert(TenantOffboardingJob job);

    boolean markCancelled(long jobId, long tenantId, long expectedVersion, Instant now);

    boolean markErased(long jobId, long tenantId, long erasedBy, long expectedVersion, Instant now);

    boolean softDeleteTenant(long tenantId, Instant now);

    /** DEF-190: Cascade-disable local tenant users & roles upon erasure finalization. */
    default int cascadeDisableTenantIdentityData(long tenantId, Instant now) {
        return 0;
    }

    /** DEF-190: Publish durable outbox erasure event so downstream services purge tenant data & objects. */
    default void publishTenantErasureEvent(long tenantId, String tenantCode, long jobId, Instant now) {
    }
}
