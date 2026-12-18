package cc.ivera.iam.sharing.application.service;

import cc.ivera.iam.audit.client.AuditEvent;
import cc.ivera.iam.audit.client.AuditEventRecorder;
import cc.ivera.iam.common.core.id.PositiveIdGenerator;
import cc.ivera.iam.sharing.application.port.out.GuestShareLinkRepository;
import cc.ivera.iam.sharing.domain.model.GuestShareLink;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Lifecycle and public verification use case for controlled external guest share links (DEF-177 ② / DEF-196).
 */
public class ManageGuestShareLinkUseCase {

    private static final Duration DEFAULT_TTL = Duration.ofDays(7);
    private static final Duration MAX_TTL = Duration.ofDays(90);
    private static final int MAX_PASSCODE_FAILURES = 5;
    private static final Duration PASSCODE_LOCKOUT_DURATION = Duration.ofMinutes(15);

    private final GuestShareLinkRepository repository;
    private final PositiveIdGenerator idGenerator;
    private final Clock clock;
    private final AuditEventRecorder auditEventRecorder;
    private final ConcurrentHashMap<Long, PasscodeFailureState> passcodeFailures = new ConcurrentHashMap<>();

    public ManageGuestShareLinkUseCase(
            GuestShareLinkRepository repository,
            PositiveIdGenerator idGenerator,
            Clock clock,
            AuditEventRecorder auditEventRecorder) {
        this.repository = Objects.requireNonNull(repository);
        this.idGenerator = Objects.requireNonNull(idGenerator);
        this.clock = Objects.requireNonNull(clock);
        this.auditEventRecorder = auditEventRecorder;
    }

    public IssuedGuestShareLink create(
            long tenantId,
            long actorUserId,
            String resourceType,
            long resourceId,
            String resourceName,
            String passcode,
            Integer maxAccessCount,
            Boolean watermarkEnforced,
            Instant expiresAt) {
        Instant now = clock.instant();
        Instant effectiveExpiry = expiresAt != null ? expiresAt : now.plus(DEFAULT_TTL);
        if (!effectiveExpiry.isAfter(now)) {
            throw new IllegalArgumentException("expiresAt must be in the future");
        }
        if (effectiveExpiry.isAfter(now.plus(MAX_TTL))) {
            throw new IllegalArgumentException("expiresAt cannot exceed 90 days");
        }
        int effectiveMax = maxAccessCount == null ? 10 : maxAccessCount;
        boolean effectiveWatermark = watermarkEnforced == null || watermarkEnforced;
        String trimmedPasscode = passcode == null || passcode.isBlank() ? null : passcode.trim();
        if (trimmedPasscode != null && (trimmedPasscode.length() < 4 || trimmedPasscode.length() > 32)) {
            throw new IllegalArgumentException("passcode must be 4..32 chars");
        }

        String plaintextToken = GuestShareLink.generateToken(tenantId);
        String tokenHash = GuestShareLink.sha256Hex(plaintextToken);
        String passcodeHash = trimmedPasscode == null ? null : GuestShareLink.hashPasscodeSalted(trimmedPasscode);

        GuestShareLink link = new GuestShareLink(
                idGenerator.nextId(),
                tenantId,
                resourceType.trim(),
                resourceId,
                resourceName == null || resourceName.isBlank() ? null : resourceName.trim(),
                actorUserId,
                tokenHash,
                passcodeHash,
                effectiveMax,
                0,
                effectiveWatermark,
                GuestShareLink.STATUS_ACTIVE,
                effectiveExpiry,
                null,
                now,
                now);
        repository.insert(link);
        recordAudit(tenantId, actorUserId, "GUEST_SHARE_CREATE", resourceType, resourceId,
                "linkId=" + link.id() + ",maxAccess=" + effectiveMax + ",watermark=" + effectiveWatermark);
        return new IssuedGuestShareLink(link, plaintextToken);
    }

    public List<GuestShareLink> list(long tenantId, Integer limit) {
        int effectiveLimit = limit == null || limit <= 0 ? 100 : Math.min(limit, 200);
        return repository.listByTenant(tenantId, effectiveLimit);
    }

    public boolean revoke(long tenantId, long actorUserId, long linkId) {
        Instant now = clock.instant();
        boolean revoked = repository.revoke(tenantId, linkId, now);
        if (revoked) {
            recordAudit(tenantId, actorUserId, "GUEST_SHARE_REVOKE", "GUEST_SHARE_LINK", linkId, "revoked");
        }
        return revoked;
    }

    @Transactional(rollbackFor = Exception.class)
    public VerifiedGuestAccess verifyAndConsume(String token, String passcode) {
        long tenantId = GuestShareLink.parseTenantIdFromToken(token);
        String tokenHash = GuestShareLink.sha256Hex(token);
        GuestShareLink link = repository.findByTokenHash(tenantId, tokenHash)
                .orElseThrow(() -> new GuestShareAccessException("IAM_GUEST_SHARE_INVALID", "分享链接无效或不存在"));

        Instant now = clock.instant();
        if (GuestShareLink.STATUS_REVOKED.equals(link.status()) || link.revokedAt() != null) {
            throw new GuestShareAccessException("IAM_GUEST_SHARE_REVOKED", "分享链接已被撤销");
        }
        if (!link.expiresAt().isAfter(now)) {
            throw new GuestShareAccessException("IAM_GUEST_SHARE_EXPIRED", "分享链接已过期");
        }
        if (link.accessCount() >= link.maxAccessCount()) {
            throw new GuestShareAccessException("IAM_GUEST_SHARE_EXHAUSTED", "分享链接访问次数已达上限");
        }
        if (link.requiresPasscode()) {
            PasscodeFailureState failureState = passcodeFailures.get(link.id());
            if (failureState != null && failureState.lockedUntil() != null && now.isBefore(failureState.lockedUntil())) {
                throw new GuestShareAccessException("IAM_GUEST_SHARE_LOCKED", "提取码连续错误次数过多，链接已临时锁定");
            }
            String supplied = passcode == null ? "" : passcode.trim();
            if (supplied.isEmpty() || !GuestShareLink.verifyPasscode(link.passcodeHash(), supplied)) {
                passcodeFailures.compute(link.id(), (k, prev) -> {
                    int count = (prev == null || (prev.lockedUntil() != null && !now.isBefore(prev.lockedUntil())))
                            ? 1
                            : prev.failures() + 1;
                    Instant lockedUntil = count >= MAX_PASSCODE_FAILURES
                            ? now.plus(PASSCODE_LOCKOUT_DURATION)
                            : null;
                    return new PasscodeFailureState(count, lockedUntil);
                });
                throw new GuestShareAccessException("IAM_GUEST_SHARE_PASSCODE_INVALID", "提取码错误");
            }
            passcodeFailures.remove(link.id());
        }
        boolean consumed = repository.incrementAccessCountIfEligible(tenantId, link.id(), now);
        if (!consumed) {
            throw new GuestShareAccessException("IAM_GUEST_SHARE_EXHAUSTED", "分享链接已失效或达到访问上限");
        }
        int newCount = link.accessCount() + 1;
        // DEF-196: AuditEvent requires positive actorId; attribute anonymous guest access under link creator + actorType tag.
        long auditActorId = link.createdBy() > 0 ? link.createdBy() : 1L;
        recordAudit(tenantId, auditActorId, "GUEST_SHARE_ACCESS", link.resourceType(), link.resourceId(),
                Map.of("linkId", String.valueOf(link.id()),
                        "accessCount", newCount,
                        "actorType", "ANONYMOUS_GUEST"));
        return new VerifiedGuestAccess(
                link.id(),
                link.tenantId(),
                link.resourceType(),
                link.resourceId(),
                link.resourceName(),
                link.watermarkEnforced(),
                Math.max(0, link.maxAccessCount() - newCount),
                link.expiresAt());
    }

    private void recordAudit(
            long tenantId,
            long actorId,
            String action,
            String resourceType,
            long resourceId,
            String detail) {
        recordAudit(tenantId, actorId, action, resourceType, resourceId,
                Map.of("detail", detail == null ? "" : detail));
    }

    private void recordAudit(
            long tenantId,
            long actorId,
            String action,
            String resourceType,
            long resourceId,
            Map<String, Object> detail) {
        if (auditEventRecorder == null) {
            return;
        }
        auditEventRecorder.record(new AuditEvent(
                tenantId,
                actorId,
                action,
                resourceType,
                resourceId,
                detail,
                null,
                clock.instant()));
    }

    private record PasscodeFailureState(int failures, Instant lockedUntil) {
    }

    public record IssuedGuestShareLink(GuestShareLink link, String shareToken) {
    }

    public record VerifiedGuestAccess(
            long linkId,
            long tenantId,
            String resourceType,
            long resourceId,
            String resourceName,
            boolean watermarkEnforced,
            int remainingAccessCount,
            Instant expiresAt) {
    }

    public static final class GuestShareAccessException extends RuntimeException {
        private final String errorCode;

        public GuestShareAccessException(String errorCode, String message) {
            super(message);
            this.errorCode = errorCode;
        }

        public String errorCode() {
            return errorCode;
        }
    }
}
