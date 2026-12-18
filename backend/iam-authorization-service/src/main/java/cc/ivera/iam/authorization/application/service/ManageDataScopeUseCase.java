package cc.ivera.iam.authorization.application.service;

import cc.ivera.iam.audit.client.AuditEvent;
import cc.ivera.iam.audit.client.AuditEventRecorder;
import cc.ivera.iam.authorization.application.port.out.AuthorizationPlanCache;
import cc.ivera.iam.authorization.application.port.out.DataScopeRepository;
import cc.ivera.iam.authorization.application.port.out.PermissionVersionRepository;

import java.time.Instant;
import java.util.Map;
import java.util.NoSuchElementException;
import java.util.Objects;
import java.util.Set;

/**
 * Updates and soft-deletes data scopes with tenant permission version bump,
 * decision cache eviction, and unified audit recording (DEF-178).
 */
public final class ManageDataScopeUseCase {

    private static final Set<String> VALID_SCOPE_TYPES = Set.of(
            "ALL", "SELF", "TEAM", "TEAM_AND_CHILDREN", "SPECIFIED_TEAM", "SHARED", "CUSTOM_POLICY");

    private final DataScopeRepository dataScopeRepository;
    private final PermissionVersionRepository permissionVersionRepository;
    private final AuthorizationPlanCache planCache;
    private final AuditEventRecorder auditEventRecorder;

    public ManageDataScopeUseCase(
            DataScopeRepository dataScopeRepository,
            PermissionVersionRepository permissionVersionRepository,
            AuthorizationPlanCache planCache,
            AuditEventRecorder auditEventRecorder) {
        this.dataScopeRepository = Objects.requireNonNull(dataScopeRepository, "dataScopeRepository must not be null");
        this.permissionVersionRepository = permissionVersionRepository;
        this.planCache = planCache;
        this.auditEventRecorder = auditEventRecorder;
    }

    public Result update(
            long tenantId,
            long dataScopeId,
            String scopeName,
            String scopeType,
            Long customPolicyId,
            long actorId) {
        if (tenantId <= 0 || dataScopeId <= 0) {
            throw new IllegalArgumentException("tenantId and dataScopeId must be positive");
        }
        if (scopeName == null || scopeName.isBlank()) {
            throw new IllegalArgumentException("scopeName must not be blank");
        }
        if (scopeType == null || !VALID_SCOPE_TYPES.contains(scopeType)) {
            throw new IllegalArgumentException("Unsupported scopeType: " + scopeType);
        }
        Long resolvedCustomPolicyId = "CUSTOM_POLICY".equals(scopeType) ? customPolicyId : null;
        boolean updated = dataScopeRepository.update(
                tenantId, dataScopeId, scopeName.trim(), scopeType, resolvedCustomPolicyId);
        if (!updated) {
            throw new NoSuchElementException("Data scope not found: " + dataScopeId);
        }
        long permissionVersion = bumpAndEvict(tenantId, "DATA_SCOPE_UPDATED:" + dataScopeId);
        recordAudit(tenantId, actorId, "DATA_SCOPE_UPDATED", dataScopeId,
                Map.of("scopeName", scopeName.trim(), "scopeType", scopeType));
        return new Result(dataScopeId, permissionVersion, "ACTIVE");
    }

    public Result delete(long tenantId, long dataScopeId, long actorId) {
        if (tenantId <= 0 || dataScopeId <= 0) {
            throw new IllegalArgumentException("tenantId and dataScopeId must be positive");
        }
        boolean deleted = dataScopeRepository.softDelete(tenantId, dataScopeId);
        if (!deleted) {
            throw new NoSuchElementException("Data scope not found: " + dataScopeId);
        }
        long permissionVersion = bumpAndEvict(tenantId, "DATA_SCOPE_DELETED:" + dataScopeId);
        recordAudit(tenantId, actorId, "DATA_SCOPE_DELETED", dataScopeId, Map.of("status", "DISABLED"));
        return new Result(dataScopeId, permissionVersion, "DISABLED");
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
                "data-scope",
                resourceId,
                detail,
                null,
                Instant.now()));
    }

    public record Result(long id, long permissionVersion, String status) {
    }
}
