package cc.ivera.iam.authorization.application.service;

import cc.ivera.iam.audit.client.AuditEvent;
import cc.ivera.iam.audit.client.AuditEventRecorder;
import cc.ivera.iam.authorization.application.port.out.AbacPolicyRepository;
import cc.ivera.iam.authorization.application.port.out.AuthorizationPlanCache;
import cc.ivera.iam.authorization.application.port.out.PermissionVersionRepository;
import cc.ivera.iam.common.core.id.PositiveIdGenerator;
import cc.ivera.iam.authorization.domain.model.AbacPolicy;
import cc.ivera.iam.authorization.domain.model.GrantEffect;
import cc.ivera.iam.authorization.domain.service.ConditionDslEvaluator;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * V2.0 Application use case for managing ABAC policies and dry-run DSL evaluation.
 */
public class AbacPolicyUseCase {

    private final AbacPolicyRepository repository;
    private final PositiveIdGenerator idGenerator;
    private final Clock clock;
    private final PermissionVersionRepository permissionVersionRepository;
    private final AuthorizationPlanCache planCache;
    private final AuditEventRecorder auditEventRecorder;

    public AbacPolicyUseCase(
            AbacPolicyRepository repository,
            PositiveIdGenerator idGenerator,
            Clock clock,
            PermissionVersionRepository permissionVersionRepository,
            AuthorizationPlanCache planCache,
            AuditEventRecorder auditEventRecorder) {
        this.repository = Objects.requireNonNull(repository, "repository must not be null");
        this.idGenerator = Objects.requireNonNull(idGenerator, "idGenerator must not be null");
        this.clock = Objects.requireNonNull(clock, "clock must not be null");
        this.permissionVersionRepository = permissionVersionRepository;
        this.planCache = planCache;
        this.auditEventRecorder = Objects.requireNonNull(auditEventRecorder, "auditEventRecorder must not be null");
    }

    public List<AbacPolicy> listByTenant(long tenantId) {
        if (tenantId <= 0) {
            throw new IllegalArgumentException("tenantId must be positive");
        }
        return repository.findByTenant(tenantId);
    }

    @Transactional(rollbackFor = Exception.class)
    public AbacPolicy create(
            long tenantId,
            String policyCode,
            String policyName,
            String resourceType,
            String operation,
            GrantEffect effect,
            Integer priority,
            String conditionExpr,
            String description) {
        return create(tenantId, policyCode, policyName, resourceType, operation,
                effect, priority, conditionExpr, description, null);
    }

    @Transactional(rollbackFor = Exception.class)
    public AbacPolicy create(
            long tenantId,
            String policyCode,
            String policyName,
            String resourceType,
            String operation,
            GrantEffect effect,
            Integer priority,
            String conditionExpr,
            String description,
            Long operatorId) {
        ConditionDslEvaluator.ValidationResult validation = ConditionDslEvaluator.validate(conditionExpr);
        if (!validation.valid()) {
            throw new DomainInvariantException(
                    "Invalid ABAC condition DSL expression: " + validation.detail());
        }
        Instant now = clock.instant();
        AbacPolicy policy = new AbacPolicy(
                idGenerator.nextId(),
                tenantId,
                policyCode,
                policyName,
                resourceType,
                operation,
                effect,
                priority == null ? 100 : priority,
                conditionExpr,
                description,
                AbacPolicy.STATUS_ACTIVE,
                1L,
                now,
                now);
        AbacPolicy saved = repository.save(policy);
        if (operatorId != null) {
            auditEventRecorder.record(new AuditEvent(
                    tenantId,
                    operatorId,
                    "CREATE",
                    "ABAC_POLICY",
                    saved.id(),
                    null,
                    null,
                    null));
        }
        bumpPermissionVersion(tenantId, "ABAC_POLICY_CREATED");
        return saved;
    }

    @Transactional(rollbackFor = Exception.class)
    public AbacPolicy updateStatus(long tenantId, long id, String status) {
        return updateStatus(tenantId, id, status, null);
    }

    @Transactional(rollbackFor = Exception.class)
    public AbacPolicy updateStatus(long tenantId, long id, String status, Long operatorId) {
        if (tenantId <= 0 || id <= 0) {
            throw new IllegalArgumentException("tenantId and id must be positive");
        }
        String normalized = status == null ? "" : status.trim().toUpperCase();
        if (!AbacPolicy.STATUS_ACTIVE.equals(normalized) && !AbacPolicy.STATUS_DISABLED.equals(normalized)) {
            throw new IllegalArgumentException("status must be ACTIVE or DISABLED");
        }
        boolean updated = repository.updateStatus(tenantId, id, normalized);
        if (!updated) {
            throw new IllegalArgumentException("ABAC policy not found: " + id);
        }
        if (operatorId != null) {
            auditEventRecorder.record(new AuditEvent(
                    tenantId,
                    operatorId,
                    "UPDATE",
                    "ABAC_POLICY",
                    id,
                    null,
                    null,
                    null));
        }
        bumpPermissionVersion(tenantId, "ABAC_POLICY_STATUS_CHANGED");
        return repository.findById(tenantId, id)
                .orElseThrow(() -> new IllegalArgumentException("ABAC policy not found: " + id));
    }

    @Transactional(rollbackFor = Exception.class)
    public void delete(long tenantId, long id) {
        delete(tenantId, id, null);
    }

    @Transactional(rollbackFor = Exception.class)
    public void delete(long tenantId, long id, Long operatorId) {
        if (tenantId <= 0 || id <= 0) {
            throw new IllegalArgumentException("tenantId and id must be positive");
        }
        boolean deleted = repository.deleteById(tenantId, id);
        if (!deleted) {
            throw new IllegalArgumentException("ABAC policy not found: " + id);
        }
        if (operatorId != null) {
            auditEventRecorder.record(new AuditEvent(
                    tenantId,
                    operatorId,
                    "DELETE",
                    "ABAC_POLICY",
                    id,
                    null,
                    null,
                    null));
        }
        bumpPermissionVersion(tenantId, "ABAC_POLICY_DELETED");
    }

    public ConditionDslEvaluator.EvaluationResult evaluateDryRun(
            String conditionExpr, Map<String, Object> attributes) {
        return ConditionDslEvaluator.evaluateDetailed(conditionExpr, attributes);
    }

    private void bumpPermissionVersion(long tenantId, String reason) {
        if (permissionVersionRepository != null) {
            permissionVersionRepository.incrementTenantPermissionVersion(tenantId, reason);
        }
        if (planCache != null) {
            if (TransactionSynchronizationManager.isSynchronizationActive()) {
                TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                    @Override
                    public void afterCommit() {
                        planCache.evictTenant(tenantId);
                    }
                });
            } else {
                planCache.evictTenant(tenantId);
            }
        }
    }
}
