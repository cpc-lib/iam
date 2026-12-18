package cc.ivera.iam.identity.application.service;

import cc.ivera.iam.audit.client.AuditEvent;
import cc.ivera.iam.audit.client.AuditEventRecorder;
import cc.ivera.iam.identity.application.port.out.TenantGovernanceConfigRepository;
import cc.ivera.iam.identity.application.port.out.TenantMenuEntitlementRepository;
import cc.ivera.iam.identity.domain.model.PlatformGovernanceException;
import cc.ivera.iam.identity.domain.model.TenantPolicy;
import cc.ivera.iam.identity.domain.model.TenantQuota;

import java.time.Clock;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;

/**
 * DEF-172: Platform & tenant governance configuration use case for security baselines and hard quotas.
 */
public class ManageTenantGovernanceConfigUseCase {

    private final TenantGovernanceConfigRepository configRepository;
    private final TenantMenuEntitlementRepository entitlementRepository;
    private final Clock clock;
    private final AuditEventRecorder auditEventRecorder;

    public ManageTenantGovernanceConfigUseCase(
            TenantGovernanceConfigRepository configRepository,
            TenantMenuEntitlementRepository entitlementRepository,
            Clock clock,
            AuditEventRecorder auditEventRecorder) {
        this.configRepository = Objects.requireNonNull(configRepository);
        this.entitlementRepository = Objects.requireNonNull(entitlementRepository);
        this.clock = Objects.requireNonNull(clock);
        this.auditEventRecorder = Objects.requireNonNull(auditEventRecorder);
    }

    public GovernanceConfigView get(long tenantId) {
        var meta = entitlementRepository.findTenantMeta(tenantId)
                .orElseThrow(() -> PlatformGovernanceException.tenantNotFound(tenantId));
        Instant now = clock.instant();
        TenantPolicy policy = configRepository.findPolicy(tenantId)
                .orElseGet(() -> TenantPolicy.defaultFor(tenantId, now));
        TenantQuota quota = configRepository.findQuota(tenantId)
                .orElseGet(() -> TenantQuota.defaultFor(tenantId, now));
        long usedUsers = configRepository.countActiveUsers(tenantId);
        long usedRoles = configRepository.countActiveRoles(tenantId);
        return new GovernanceConfigView(
                meta.tenantId(),
                meta.tenantCode(),
                meta.tenantName(),
                policy,
                quota,
                usedUsers,
                usedRoles);
    }

    public GovernanceConfigView update(UpdateGovernanceConfigCommand command) {
        Objects.requireNonNull(command, "command must not be null");
        entitlementRepository.findTenantMeta(command.targetTenantId())
                .orElseThrow(() -> PlatformGovernanceException.tenantNotFound(command.targetTenantId()));
        Instant now = clock.instant();

        TenantPolicy currentPolicy = configRepository.findPolicy(command.targetTenantId())
                .orElseGet(() -> TenantPolicy.defaultFor(command.targetTenantId(), now));
        TenantQuota currentQuota = configRepository.findQuota(command.targetTenantId())
                .orElseGet(() -> TenantQuota.defaultFor(command.targetTenantId(), now));

        TenantPolicy updatedPolicy = new TenantPolicy(
                command.targetTenantId(),
                command.minPasswordLength() == null ? currentPolicy.minPasswordLength() : command.minPasswordLength(),
                command.requirePasswordComplexity() == null
                        ? currentPolicy.requirePasswordComplexity() : command.requirePasswordComplexity(),
                command.maxLoginFailures() == null ? currentPolicy.maxLoginFailures() : command.maxLoginFailures(),
                command.lockoutMinutes() == null ? currentPolicy.lockoutMinutes() : command.lockoutMinutes(),
                command.sessionTtlMinutes() == null ? currentPolicy.sessionTtlMinutes() : command.sessionTtlMinutes(),
                command.mfaRequired() == null ? currentPolicy.mfaRequired() : command.mfaRequired(),
                normalizeBlank(command.allowedIpCidrs()),
                normalizeBlank(command.brandName()),
                normalizeBlank(command.brandLogoUrl()),
                currentPolicy.version() + 1,
                currentPolicy.createdAt(),
                now);

        TenantQuota updatedQuota = new TenantQuota(
                command.targetTenantId(),
                command.maxUsers() == null ? currentQuota.maxUsers() : command.maxUsers(),
                command.maxRoles() == null ? currentQuota.maxRoles() : command.maxRoles(),
                command.maxStorageBytes() == null ? currentQuota.maxStorageBytes() : command.maxStorageBytes(),
                command.rateLimitRps() == null ? currentQuota.rateLimitRps() : command.rateLimitRps(),
                currentQuota.version() + 1,
                currentQuota.createdAt(),
                now);

        configRepository.upsertPolicy(updatedPolicy);
        configRepository.upsertQuota(updatedQuota);

        Map<String, Object> details = new LinkedHashMap<>();
        details.put("targetTenantId", command.targetTenantId());
        details.put("minPasswordLength", updatedPolicy.minPasswordLength());
        details.put("mfaRequired", updatedPolicy.mfaRequired());
        details.put("maxUsers", updatedQuota.maxUsers());
        details.put("maxRoles", updatedQuota.maxRoles());
        details.put("maxStorageBytes", updatedQuota.maxStorageBytes());
        details.put("rateLimitRps", updatedQuota.rateLimitRps());

        auditEventRecorder.record(new AuditEvent(
                command.actorTenantId(),
                command.actorUserId(),
                "UPDATE_GOVERNANCE_CONFIG",
                "TENANT_POLICY_QUOTA",
                command.targetTenantId(),
                details,
                null,
                now));

        return get(command.targetTenantId());
    }

    private static String normalizeBlank(String s) {
        if (s == null || s.isBlank()) {
            return null;
        }
        return s.trim();
    }

    public record UpdateGovernanceConfigCommand(
            long actorTenantId,
            long actorUserId,
            long targetTenantId,
            Integer minPasswordLength,
            Boolean requirePasswordComplexity,
            Integer maxLoginFailures,
            Integer lockoutMinutes,
            Integer sessionTtlMinutes,
            Boolean mfaRequired,
            String allowedIpCidrs,
            String brandName,
            String brandLogoUrl,
            Integer maxUsers,
            Integer maxRoles,
            Long maxStorageBytes,
            Integer rateLimitRps) {
    }

    public record GovernanceConfigView(
            long tenantId,
            String tenantCode,
            String tenantName,
            TenantPolicy policy,
            TenantQuota quota,
            long usedUsers,
            long usedRoles) {
    }
}
