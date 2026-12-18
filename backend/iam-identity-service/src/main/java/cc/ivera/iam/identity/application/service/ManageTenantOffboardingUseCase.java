package cc.ivera.iam.identity.application.service;

import cc.ivera.iam.audit.client.AuditEvent;
import cc.ivera.iam.audit.client.AuditEventRecorder;
import cc.ivera.iam.common.core.id.PositiveIdGenerator;
import cc.ivera.iam.identity.application.port.out.LoginProjectionOutboxPort;
import cc.ivera.iam.identity.application.port.out.TenantGovernanceConfigRepository;
import cc.ivera.iam.identity.application.port.out.TenantOffboardingRepository;
import cc.ivera.iam.identity.application.port.out.TenantProjectionCommand;
import cc.ivera.iam.identity.application.port.out.TenantRepository;
import cc.ivera.iam.identity.application.port.out.UserSessionRevocationPort;
import cc.ivera.iam.identity.domain.model.PlatformGovernanceException;
import cc.ivera.iam.identity.domain.model.TenantOffboardingJob;
import cc.ivera.iam.identity.domain.model.TenantStatus;

import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;

/**
 * DEF-172 ③: Tenant Offboarding State Machine:
 * {@code ACTIVE -> COOLING_DOWN (disabled + sessions revoked + compliance snapshot) -> ERASED | CANCELLED}.
 */
public class ManageTenantOffboardingUseCase {

    private final TenantOffboardingRepository offboardingRepository;
    private final TenantRepository tenantRepository;
    private final TenantGovernanceConfigRepository governanceConfigRepository;
    private final UserSessionRevocationPort sessionRevocationPort;
    private final LoginProjectionOutboxPort loginProjectionOutboxPort;
    private final PositiveIdGenerator idGenerator;
    private final long rootTenantId;
    private final Clock clock;
    private final AuditEventRecorder auditEventRecorder;

    public ManageTenantOffboardingUseCase(
            TenantOffboardingRepository offboardingRepository,
            TenantRepository tenantRepository,
            TenantGovernanceConfigRepository governanceConfigRepository,
            UserSessionRevocationPort sessionRevocationPort,
            LoginProjectionOutboxPort loginProjectionOutboxPort,
            PositiveIdGenerator idGenerator,
            long rootTenantId,
            Clock clock,
            AuditEventRecorder auditEventRecorder) {
        this.offboardingRepository = Objects.requireNonNull(offboardingRepository);
        this.tenantRepository = Objects.requireNonNull(tenantRepository);
        this.governanceConfigRepository = Objects.requireNonNull(governanceConfigRepository);
        this.sessionRevocationPort = sessionRevocationPort;
        this.loginProjectionOutboxPort = Objects.requireNonNull(loginProjectionOutboxPort);
        this.idGenerator = Objects.requireNonNull(idGenerator);
        this.rootTenantId = rootTenantId;
        this.clock = Objects.requireNonNull(clock);
        this.auditEventRecorder = Objects.requireNonNull(auditEventRecorder);
    }

    public Optional<TenantOffboardingJob> getLatest(long targetTenantId) {
        if (targetTenantId <= 0) {
            throw new IllegalArgumentException("targetTenantId must be positive");
        }
        return offboardingRepository.findLatestByTenantId(targetTenantId);
    }

    public TenantOffboardingJob initiate(InitiateOffboardingCommand command) {
        Objects.requireNonNull(command, "command must not be null");
        if (rootTenantId > 0 && command.targetTenantId() == rootTenantId) {
            throw PlatformGovernanceException.rootTenantProtected(
                    "Platform root tenant cannot be offboarded or erased");
        }
        if (command.reason() == null || command.reason().isBlank()) {
            throw new IllegalArgumentException("offboarding reason is required");
        }
        int coolingDays = command.coolingDays() == null ? 14 : command.coolingDays();
        if (coolingDays < 0 || coolingDays > 90) {
            throw new IllegalArgumentException("coolingDays must be between 0 and 90");
        }

        var tenant = tenantRepository.findById(command.targetTenantId())
                .orElseThrow(() -> PlatformGovernanceException.tenantNotFound(command.targetTenantId()));

        var existingOpt = offboardingRepository.findLatestByTenantId(command.targetTenantId());
        if (existingOpt.isPresent() && (existingOpt.get().isCoolingDown() || existingOpt.get().isErased())) {
            throw PlatformGovernanceException.offboardingAlreadyActive(command.targetTenantId());
        }

        Instant now = clock.instant();
        // Freeze tenant immediately & revoke active sessions
        if (tenant.status() != TenantStatus.DISABLED) {
            tenantRepository.updateStatus(tenant.id(), TenantStatus.DISABLED, tenant.version());
        }
        if (sessionRevocationPort != null) {
            sessionRevocationPort.revokeTenantSessions(tenant.id());
        }
        loginProjectionOutboxPort.appendTenantChanged(
                new TenantProjectionCommand(tenant.id(), tenant.tenantCode(), TenantStatus.DISABLED.name()),
                now);

        long activeUsers = governanceConfigRepository.countActiveUsers(tenant.id());
        long activeRoles = governanceConfigRepository.countActiveRoles(tenant.id());
        String snapshotJson = String.format(
                "{\"tenantId\":\"%d\",\"tenantCode\":\"%s\",\"tenantName\":\"%s\",\"activeUsers\":%d,\"activeRoles\":%d,\"exportedAt\":\"%s\"}",
                tenant.id(),
                escapeJson(tenant.tenantCode()),
                escapeJson(tenant.tenantName()),
                activeUsers,
                activeRoles,
                now);

        Instant coolingEndsAt = now.plus(coolingDays, ChronoUnit.DAYS);
        TenantOffboardingJob job = new TenantOffboardingJob(
                idGenerator.nextId(),
                tenant.id(),
                TenantOffboardingJob.STATUS_COOLING_DOWN,
                command.reason().trim(),
                coolingDays,
                coolingEndsAt,
                snapshotJson,
                command.actorUserId(),
                null,
                0L,
                now,
                now);
        offboardingRepository.insert(job);

        Map<String, Object> details = new LinkedHashMap<>();
        details.put("jobId", job.id());
        details.put("targetTenantId", tenant.id());
        details.put("coolingDays", coolingDays);
        details.put("coolingEndsAt", coolingEndsAt.toString());
        details.put("reason", job.reason());
        auditEventRecorder.record(new AuditEvent(
                command.actorTenantId(),
                command.actorUserId(),
                "INITIATE_OFFBOARDING",
                "TENANT_OFFBOARDING",
                tenant.id(),
                details,
                null,
                now));

        return job;
    }

    public TenantOffboardingJob cancel(CancelOffboardingCommand command) {
        Objects.requireNonNull(command, "command must not be null");
        TenantOffboardingJob job = offboardingRepository.findLatestByTenantId(command.targetTenantId())
                .filter(TenantOffboardingJob::isCoolingDown)
                .orElseThrow(() -> PlatformGovernanceException.offboardingNotFound(command.targetTenantId()));
        Instant now = clock.instant();
        boolean updated = offboardingRepository.markCancelled(job.id(), job.tenantId(), job.version(), now);
        if (!updated) {
            throw new IllegalStateException("offboarding cancellation version conflict");
        }
        auditEventRecorder.record(new AuditEvent(
                command.actorTenantId(),
                command.actorUserId(),
                "CANCEL_OFFBOARDING",
                "TENANT_OFFBOARDING",
                job.tenantId(),
                Map.of("jobId", job.id(), "reason", command.reason() == null ? "" : command.reason().trim()),
                null,
                now));
        return new TenantOffboardingJob(
                job.id(), job.tenantId(), TenantOffboardingJob.STATUS_CANCELLED, job.reason(),
                job.coolingDays(), job.coolingEndsAt(), job.exportSnapshotJson(),
                job.requestedBy(), null, job.version() + 1, job.createdAt(), now);
    }

    public TenantOffboardingJob finalizeErasure(FinalizeErasureCommand command) {
        Objects.requireNonNull(command, "command must not be null");
        if (rootTenantId > 0 && command.targetTenantId() == rootTenantId) {
            throw PlatformGovernanceException.rootTenantProtected(
                    "Platform root tenant cannot be erased");
        }
        var tenant = tenantRepository.findById(command.targetTenantId())
                .orElseThrow(() -> PlatformGovernanceException.tenantNotFound(command.targetTenantId()));
        TenantOffboardingJob job = offboardingRepository.findLatestByTenantId(command.targetTenantId())
                .filter(TenantOffboardingJob::isCoolingDown)
                .orElseThrow(() -> PlatformGovernanceException.offboardingNotFound(command.targetTenantId()));

        Instant now = clock.instant();
        if (now.isBefore(job.coolingEndsAt())) {
            throw PlatformGovernanceException.offboardingCoolingActive(job.coolingEndsAt());
        }
        if (command.confirmTenantCode() == null || !command.confirmTenantCode().trim().equals(tenant.tenantCode())) {
            throw PlatformGovernanceException.offboardingConfirmMismatch(tenant.tenantCode());
        }

        offboardingRepository.softDeleteTenant(tenant.id(), now);
        // DEF-190: Cascade-disable local tenant users/roles and publish durable cross-service erasure outbox event.
        int cascadedCount = offboardingRepository.cascadeDisableTenantIdentityData(tenant.id(), now);
        offboardingRepository.publishTenantErasureEvent(tenant.id(), tenant.tenantCode(), job.id(), now);
        boolean erased = offboardingRepository.markErased(
                job.id(), job.tenantId(), command.actorUserId(), job.version(), now);
        if (!erased) {
            throw new IllegalStateException("offboarding erasure version conflict");
        }
        loginProjectionOutboxPort.appendTenantChanged(
                new TenantProjectionCommand(tenant.id(), tenant.tenantCode(), TenantStatus.DISABLED.name()),
                now);

        auditEventRecorder.record(new AuditEvent(
                command.actorTenantId(),
                command.actorUserId(),
                "FINALIZE_OFFBOARDING_ERASURE",
                "TENANT_OFFBOARDING",
                tenant.id(),
                Map.of("jobId", job.id(), "tenantCode", tenant.tenantCode(),
                        "cascadedLocalRecords", cascadedCount,
                        "erasureEventPublished", true,
                        "reason", command.reason() == null ? "" : command.reason().trim()),
                null,
                now));

        return new TenantOffboardingJob(
                job.id(), job.tenantId(), TenantOffboardingJob.STATUS_ERASED, job.reason(),
                job.coolingDays(), job.coolingEndsAt(), job.exportSnapshotJson(),
                job.requestedBy(), command.actorUserId(), job.version() + 1, job.createdAt(), now);
    }

    private static String escapeJson(String s) {
        if (s == null) return "";
        return s.replace("\\", "\\\\").replace("\"", "\\\"");
    }

    public record InitiateOffboardingCommand(
            long actorTenantId,
            long actorUserId,
            long targetTenantId,
            Integer coolingDays,
            String reason) {
    }

    public record CancelOffboardingCommand(
            long actorTenantId,
            long actorUserId,
            long targetTenantId,
            String reason) {
    }

    public record FinalizeErasureCommand(
            long actorTenantId,
            long actorUserId,
            long targetTenantId,
            String confirmTenantCode,
            String reason) {
    }
}
