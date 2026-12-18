package cc.ivera.iam.authorization.application.service;

import cc.ivera.iam.audit.client.AuditEvent;
import cc.ivera.iam.audit.client.AuditEventRecorder;
import cc.ivera.iam.authorization.application.port.out.AuthorizationPlanCache;
import cc.ivera.iam.authorization.application.port.out.FieldPolicyRepository;
import cc.ivera.iam.authorization.application.port.out.PermissionVersionRepository;

import java.time.Instant;
import java.util.Map;
import java.util.NoSuchElementException;
import java.util.Objects;

/**
 * Updates and soft-deletes field policies with domain invariant checks,
 * tenant permission version bump, decision cache eviction, and unified audit recording (DEF-178).
 */
public final class ManageFieldPolicyUseCase {

    private final FieldPolicyRepository fieldPolicyRepository;
    private final PermissionVersionRepository permissionVersionRepository;
    private final AuthorizationPlanCache planCache;
    private final AuditEventRecorder auditEventRecorder;

    public ManageFieldPolicyUseCase(
            FieldPolicyRepository fieldPolicyRepository,
            PermissionVersionRepository permissionVersionRepository,
            AuthorizationPlanCache planCache,
            AuditEventRecorder auditEventRecorder) {
        this.fieldPolicyRepository = Objects.requireNonNull(
                fieldPolicyRepository, "fieldPolicyRepository must not be null");
        this.permissionVersionRepository = permissionVersionRepository;
        this.planCache = planCache;
        this.auditEventRecorder = auditEventRecorder;
    }

    public Result update(
            long tenantId,
            long fieldPolicyId,
            boolean readable,
            boolean writable,
            boolean hidden,
            Long maskStrategyId,
            int priority,
            long actorId) {
        if (tenantId <= 0 || fieldPolicyId <= 0) {
            throw new IllegalArgumentException("tenantId and fieldPolicyId must be positive");
        }
        if (hidden && (readable || writable)) {
            throw new DomainInvariantException("hidden field policy must not be readable or writable");
        }
        boolean updated = fieldPolicyRepository.update(
                tenantId, fieldPolicyId, readable, writable, hidden, maskStrategyId, priority);
        if (!updated) {
            throw new NoSuchElementException("Field policy not found: " + fieldPolicyId);
        }
        long permissionVersion = bumpAndEvict(tenantId, "FIELD_POLICY_UPDATED:" + fieldPolicyId);
        recordAudit(tenantId, actorId, "FIELD_POLICY_UPDATED", fieldPolicyId,
                Map.of("readable", readable, "writable", writable, "hidden", hidden, "priority", priority));
        return new Result(fieldPolicyId, permissionVersion, "ACTIVE");
    }

    public Result delete(long tenantId, long fieldPolicyId, long actorId) {
        if (tenantId <= 0 || fieldPolicyId <= 0) {
            throw new IllegalArgumentException("tenantId and fieldPolicyId must be positive");
        }
        boolean deleted = fieldPolicyRepository.softDelete(tenantId, fieldPolicyId);
        if (!deleted) {
            throw new NoSuchElementException("Field policy not found: " + fieldPolicyId);
        }
        long permissionVersion = bumpAndEvict(tenantId, "FIELD_POLICY_DELETED:" + fieldPolicyId);
        recordAudit(tenantId, actorId, "FIELD_POLICY_DELETED", fieldPolicyId, Map.of("status", "DISABLED"));
        return new Result(fieldPolicyId, permissionVersion, "DISABLED");
    }

    private long bumpAndEvict(long tenantId, String reason) {
        long version = permissionVersionRepository != null
                ? permissionVersionRepository.incrementTenantPermissionVersion(tenantId, reason)
                : 0L;
        if (planCache != null) {
            planCache.evictTenant(tenantId);
        }
        return version;
    }

    private void recordAudit(long tenantId, long actorId, String action, long resourceId, Map<String, Object> detail) {
        if (auditEventRecorder == null) {
            return;
        }
        long resolvedActor = actorId > 0 ? actorId : 1L;
        auditEventRecorder.record(new AuditEvent(
                tenantId,
                resolvedActor,
                action,
                "field-policy",
                resourceId,
                detail,
                null,
                Instant.now()));
    }

    public record Result(long id, long permissionVersion, String status) {
    }
}
