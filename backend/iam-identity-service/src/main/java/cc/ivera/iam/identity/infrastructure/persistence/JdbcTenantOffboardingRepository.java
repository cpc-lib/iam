package cc.ivera.iam.identity.infrastructure.persistence;

import cc.ivera.iam.common.core.id.PositiveIdGenerator;
import cc.ivera.iam.identity.application.port.out.TenantOffboardingRepository;
import cc.ivera.iam.identity.domain.model.TenantOffboardingJob;
import cc.ivera.iam.identity.infrastructure.persistence.mapper.PlatformGovernanceMapper;
import cc.ivera.iam.identity.infrastructure.persistence.row.TenantOffboardingJobRow;
import cc.ivera.iam.outbox.OutboxWriter;
import cc.ivera.iam.outbox.model.OutboxEventToAppend;

import java.time.Instant;
import java.util.Objects;
import java.util.Optional;

public final class JdbcTenantOffboardingRepository implements TenantOffboardingRepository {

    public static final String TENANT_ERASURE_EVENT_TYPE = "tenant.erasure.requested";

    private final PlatformGovernanceMapper mapper;
    private final OutboxWriter outboxWriter;
    private final PositiveIdGenerator idGenerator;

    public JdbcTenantOffboardingRepository(PlatformGovernanceMapper mapper) {
        this(mapper, null, null);
    }

    public JdbcTenantOffboardingRepository(
            PlatformGovernanceMapper mapper,
            OutboxWriter outboxWriter,
            PositiveIdGenerator idGenerator) {
        this.mapper = Objects.requireNonNull(mapper);
        this.outboxWriter = outboxWriter;
        this.idGenerator = idGenerator;
    }

    @Override
    public Optional<TenantOffboardingJob> findLatestByTenantId(long tenantId) {
        return Optional.ofNullable(mapper.selectLatestOffboardingJob(tenantId))
                .map(JdbcTenantOffboardingRepository::toDomain);
    }

    @Override
    public void insert(TenantOffboardingJob job) {
        int inserted = mapper.insertOffboardingJob(
                job.id(),
                job.tenantId(),
                job.status(),
                job.reason(),
                job.coolingDays(),
                job.coolingEndsAt(),
                job.exportSnapshotJson(),
                job.requestedBy(),
                job.createdAt());
        if (inserted != 1) {
            throw new IllegalStateException("offboarding job insert did not affect one row");
        }
    }

    @Override
    public boolean markCancelled(long jobId, long tenantId, long expectedVersion, Instant now) {
        return mapper.markOffboardingCancelled(jobId, tenantId, expectedVersion, now) == 1;
    }

    @Override
    public boolean markErased(long jobId, long tenantId, long erasedBy, long expectedVersion, Instant now) {
        return mapper.markOffboardingErased(jobId, tenantId, erasedBy, expectedVersion, now) == 1;
    }

    @Override
    public boolean softDeleteTenant(long tenantId, Instant now) {
        return mapper.softDeleteTenantForErasure(tenantId, now) == 1;
    }

    @Override
    public int cascadeDisableTenantIdentityData(long tenantId, Instant now) {
        int users = mapper.cascadeDisableUsersForErasure(tenantId, now);
        int roles = mapper.cascadeDisableRolesForErasure(tenantId, now);
        return users + roles;
    }

    @Override
    public void publishTenantErasureEvent(long tenantId, String tenantCode, long jobId, Instant now) {
        if (outboxWriter == null || idGenerator == null) {
            return;
        }
        long eventId = idGenerator.nextId();
        String safeCode = tenantCode == null ? "" : tenantCode.replace("\"", "");
        String payload = "{\"tenantId\":\"" + tenantId + "\",\"tenantCode\":\"" + safeCode
                + "\",\"jobId\":\"" + jobId + "\",\"requestedAt\":\"" + now + "\"}";
        outboxWriter.append(new OutboxEventToAppend(
                eventId,
                eventId,
                tenantId,
                "TENANT_OFFBOARDING",
                jobId,
                1,
                TENANT_ERASURE_EVENT_TYPE,
                1,
                payload,
                now));
    }

    private static TenantOffboardingJob toDomain(TenantOffboardingJobRow r) {
        return new TenantOffboardingJob(
                r.id(),
                r.tenantId(),
                r.status(),
                r.reason(),
                r.coolingDays(),
                r.coolingEndsAt(),
                r.exportSnapshotJson(),
                r.requestedBy(),
                r.erasedBy(),
                r.version(),
                r.createdAt(),
                r.updatedAt());
    }
}
