package cc.ivera.iam.identity.application.service;

import cc.ivera.iam.audit.client.AuditEvent;
import cc.ivera.iam.audit.client.AuditEventRecorder;
import cc.ivera.iam.common.core.id.PositiveIdGenerator;
import cc.ivera.iam.identity.application.port.out.IdentityProjectionCommand;
import cc.ivera.iam.identity.application.port.out.LoginProjectionOutboxPort;
import cc.ivera.iam.identity.application.port.out.TenantRepository;
import cc.ivera.iam.identity.application.port.out.UserInvitationRepository;
import cc.ivera.iam.identity.application.port.out.UserRepository;
import cc.ivera.iam.identity.domain.model.PlatformGovernanceException;
import cc.ivera.iam.identity.domain.model.TenantStatus;
import cc.ivera.iam.identity.domain.model.UserInvitation;
import cc.ivera.iam.identity.domain.model.UserStatus;
import org.springframework.transaction.annotation.Transactional;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Base64;
import java.util.HexFormat;
import java.util.Map;
import java.util.Objects;

/**
 * DEF-173 ④: Issues one-time hashed invitation tokens for {@code INVITED} users and
 * activates invited accounts upon password setup without exposing raw tokens in storage.
 */
public class ManageUserInvitationUseCase {

    private static final SecureRandom SECURE_RANDOM = new SecureRandom();
    private static final int DEFAULT_TTL_HOURS = 72;

    private final UserInvitationRepository invitationRepository;
    private final UserRepository userRepository;
    private final TenantRepository tenantRepository;
    private final LoginProjectionOutboxPort loginProjectionOutboxPort;
    private final PositiveIdGenerator idGenerator;
    private final Clock clock;
    private final AuditEventRecorder auditEventRecorder;

    public ManageUserInvitationUseCase(
            UserInvitationRepository invitationRepository,
            UserRepository userRepository,
            TenantRepository tenantRepository,
            LoginProjectionOutboxPort loginProjectionOutboxPort,
            PositiveIdGenerator idGenerator,
            Clock clock,
            AuditEventRecorder auditEventRecorder) {
        this.invitationRepository = Objects.requireNonNull(invitationRepository);
        this.userRepository = Objects.requireNonNull(userRepository);
        this.tenantRepository = Objects.requireNonNull(tenantRepository);
        this.loginProjectionOutboxPort = Objects.requireNonNull(loginProjectionOutboxPort);
        this.idGenerator = Objects.requireNonNull(idGenerator);
        this.clock = Objects.requireNonNull(clock);
        this.auditEventRecorder = Objects.requireNonNull(auditEventRecorder);
    }

    @Transactional(rollbackFor = Exception.class)
    public IssuedInvitation issue(long tenantId, long userId, long actorUserId, Integer ttlHours) {
        var user = userRepository.findById(tenantId, userId)
                .orElseThrow(() -> new IllegalArgumentException("用户不存在 (ID: " + userId + ")"));
        if (user.status() != UserStatus.INVITED) {
            throw PlatformGovernanceException.invitationInvalid(
                    "Only users in INVITED status can receive activation invitations");
        }
        int effectiveHours = (ttlHours == null || ttlHours <= 0) ? DEFAULT_TTL_HOURS : Math.min(ttlHours, 168);
        Instant now = clock.instant();
        Instant expiresAt = now.plus(effectiveHours, ChronoUnit.HOURS);

        invitationRepository.revokePendingByUser(tenantId, userId, now);

        byte[] rawBytes = new byte[32];
        SECURE_RANDOM.nextBytes(rawBytes);
        String rawToken = Base64.getUrlEncoder().withoutPadding().encodeToString(rawBytes);
        String tokenHash = sha256Hex(rawToken);

        UserInvitation invitation = new UserInvitation(
                idGenerator.nextId(),
                tenantId,
                userId,
                tokenHash,
                UserInvitation.STATUS_PENDING,
                expiresAt,
                null,
                actorUserId,
                0L,
                now,
                now);
        invitationRepository.insert(invitation);

        auditEventRecorder.record(new AuditEvent(
                tenantId,
                actorUserId,
                "ISSUE_INVITATION",
                "USER",
                userId,
                Map.of("invitationId", invitation.id(), "expiresAt", expiresAt.toString()),
                null,
                now));

        return new IssuedInvitation(invitation.id(), tenantId, userId, rawToken, expiresAt);
    }

    @Transactional(rollbackFor = Exception.class)
    public ActivationResult activate(String tenantCode, String rawToken, String newPassword) {
        if (tenantCode == null || tenantCode.isBlank()) {
            throw PlatformGovernanceException.invitationInvalid("tenantCode is required");
        }
        if (rawToken == null || rawToken.isBlank()) {
            throw PlatformGovernanceException.invitationInvalid("invitation token is required");
        }
        if (newPassword == null || newPassword.length() < 8 || newPassword.length() > 128) {
            throw PlatformGovernanceException.invitationInvalid("newPassword length must be between 8 and 128");
        }

        var tenant = tenantRepository.findByCode(tenantCode.trim())
                .orElseThrow(() -> PlatformGovernanceException.invitationInvalid("Invalid tenant or invitation token"));
        if (tenant.status() != TenantStatus.ACTIVE) {
            throw PlatformGovernanceException.invitationInvalid("Tenant is not active");
        }

        String tokenHash = sha256Hex(rawToken.trim());
        UserInvitation invitation = invitationRepository.findByTokenHash(tenant.id(), tokenHash)
                .orElseThrow(() -> PlatformGovernanceException.invitationInvalid("Invalid or already used invitation token"));
        if (!invitation.isPending()) {
            throw PlatformGovernanceException.invitationInvalid("Invitation token is no longer active");
        }

        Instant now = clock.instant();
        if (now.isAfter(invitation.expiresAt())) {
            throw PlatformGovernanceException.invitationExpired();
        }

        var user = userRepository.findById(tenant.id(), invitation.userId())
                .orElseThrow(() -> PlatformGovernanceException.invitationInvalid("Invited user no longer exists"));
        if (user.status() != UserStatus.INVITED) {
            throw PlatformGovernanceException.invitationInvalid("User account is already activated or disabled");
        }

        boolean accepted = invitationRepository.markAccepted(
                tenant.id(), invitation.id(), invitation.version(), now);
        if (!accepted) {
            throw PlatformGovernanceException.invitationInvalid("Invitation token was concurrently consumed");
        }

        userRepository.initUserPassword(tenant.id(), user.id(), newPassword);
        userRepository.updateStatus(tenant.id(), user.id(), UserStatus.ACTIVE, user.version());

        for (var identity : userRepository.findIdentitiesByUser(tenant.id(), user.id())) {
            loginProjectionOutboxPort.appendIdentityChanged(new IdentityProjectionCommand(
                    identity.id(),
                    identity.tenantId(),
                    identity.userId(),
                    tenant.tenantCode(),
                    identity.identityType(),
                    identity.identityKey(),
                    UserStatus.ACTIVE.name(),
                    tenant.status().name(),
                    identity.status(),
                    false), now);
        }

        auditEventRecorder.record(new AuditEvent(
                tenant.id(),
                user.id(),
                "ACTIVATE_INVITATION",
                "USER",
                user.id(),
                Map.of("invitationId", invitation.id()),
                null,
                now));

        return new ActivationResult(tenant.id(), tenant.tenantCode(), user.id(), UserStatus.ACTIVE.name());
    }

    public static String sha256Hex(String raw) {
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            return HexFormat.of().formatHex(md.digest(raw.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 unavailable", e);
        }
    }

    public record IssuedInvitation(
            long invitationId,
            long tenantId,
            long userId,
            String activationToken,
            Instant expiresAt) {
    }

    public record ActivationResult(
            long tenantId,
            String tenantCode,
            long userId,
            String status) {
    }
}
