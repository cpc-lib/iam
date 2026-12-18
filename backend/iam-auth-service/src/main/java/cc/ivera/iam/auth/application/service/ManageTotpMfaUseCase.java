package cc.ivera.iam.auth.application.service;

import cc.ivera.iam.audit.client.AuditEvent;
import cc.ivera.iam.audit.client.AuditEventRecorder;
import cc.ivera.iam.auth.application.port.out.UserTotpRepository;
import cc.ivera.iam.auth.domain.model.UserTotpFactor;
import cc.ivera.iam.auth.domain.service.TotpCodec;
import cc.ivera.iam.auth.domain.service.TotpSecretCipher;
import cc.ivera.iam.common.core.id.PositiveIdGenerator;

import java.time.Clock;
import java.time.Instant;
import java.util.Objects;
import java.util.OptionalLong;

/**
 * DEF-169 Phase 1 / DEF-184: RFC 6238 TOTP Authenticator enrollment, activation,
 * login verification, anti-overwrite guard, AES-256-GCM encryption at rest, and revocation.
 */
public class ManageTotpMfaUseCase {

    private static final String DEFAULT_DEV_KEY = "dev-only-totp-aes256-key-change-in-prod";

    private final UserTotpRepository totpRepository;
    private final PositiveIdGenerator idGenerator;
    private final Clock clock;
    private final String issuer;
    private final TotpSecretCipher secretCipher;
    private final AuditEventRecorder auditEventRecorder;

    public ManageTotpMfaUseCase(
            UserTotpRepository totpRepository,
            PositiveIdGenerator idGenerator,
            Clock clock,
            String issuer) {
        this(totpRepository, idGenerator, clock, issuer, new TotpSecretCipher(DEFAULT_DEV_KEY), null);
    }

    public ManageTotpMfaUseCase(
            UserTotpRepository totpRepository,
            PositiveIdGenerator idGenerator,
            Clock clock,
            String issuer,
            TotpSecretCipher secretCipher) {
        this(totpRepository, idGenerator, clock, issuer, secretCipher, null);
    }

    public ManageTotpMfaUseCase(
            UserTotpRepository totpRepository,
            PositiveIdGenerator idGenerator,
            Clock clock,
            String issuer,
            TotpSecretCipher secretCipher,
            AuditEventRecorder auditEventRecorder) {
        this.totpRepository = Objects.requireNonNull(totpRepository);
        this.idGenerator = Objects.requireNonNull(idGenerator);
        this.clock = Objects.requireNonNull(clock);
        this.issuer = (issuer == null || issuer.isBlank()) ? "IAM-Platform" : issuer.trim();
        this.secretCipher = Objects.requireNonNull(secretCipher, "secretCipher must not be null");
        this.auditEventRecorder = auditEventRecorder;
    }

    public boolean isEnabled(long tenantId, long userId) {
        return totpRepository.findByUser(tenantId, userId)
                .filter(UserTotpFactor::isActive)
                .isPresent();
    }

    public TotpStatus getStatus(long tenantId, long userId) {
        return totpRepository.findByUser(tenantId, userId)
                .map(f -> new TotpStatus(f.isActive(), f.status(), f.enrolledAt(), f.verifiedAt()))
                .orElseGet(() -> new TotpStatus(false, "NOT_ENROLLED", null, null));
    }

    public TotpEnrollment enroll(long tenantId, long userId, String accountLabel) {
        if (tenantId <= 0 || userId <= 0) {
            throw new IllegalArgumentException("tenantId and userId must be positive");
        }
        // DEF-184: Never allow silently overwriting an already ACTIVE TOTP factor without disabling it first.
        if (totpRepository.findByUser(tenantId, userId).filter(UserTotpFactor::isActive).isPresent()) {
            throw new IllegalStateException("IAM_TOTP_ALREADY_ACTIVE: disable active TOTP factor before re-enrolling");
        }
        String secret = TotpCodec.generateSecretBase32();
        String encryptedSecret = secretCipher.encrypt(secret);
        Instant now = clock.instant();
        totpRepository.upsertPending(idGenerator.nextId(), tenantId, userId, encryptedSecret, now);
        recordAudit(tenantId, userId, "TOTP_ENROLL", now);
        String label = (accountLabel == null || accountLabel.isBlank())
                ? "user-" + userId
                : accountLabel.trim();
        String uri = TotpCodec.buildOtpAuthUri(issuer, label, secret);
        return new TotpEnrollment(secret, uri, issuer, TotpCodec.PERIOD_SECONDS);
    }

    public TotpStatus verifyAndEnable(long tenantId, long userId, String code) {
        UserTotpFactor factor = totpRepository.findByUser(tenantId, userId)
                .orElseThrow(() -> new IllegalStateException("TOTP enrollment not found; enroll first"));
        Instant now = clock.instant();
        String plainSecret = secretCipher.decrypt(factor.secretBase32());
        OptionalLong matchedStep = TotpCodec.verifyCode(
                plainSecret, code, now, factor.lastVerifiedStep());
        if (matchedStep.isEmpty()) {
            throw new IllegalArgumentException("TOTP verification code is invalid or expired");
        }
        boolean activated = totpRepository.activate(
                tenantId, userId, matchedStep.getAsLong(), factor.version(), now);
        if (!activated) {
            throw new IllegalStateException("TOTP activation version conflict");
        }
        recordAudit(tenantId, userId, "TOTP_ENABLE", now);
        return new TotpStatus(true, UserTotpFactor.STATUS_ACTIVE, factor.enrolledAt(), now);
    }

    public TotpStatus disable(long tenantId, long userId, String code) {
        UserTotpFactor factor = totpRepository.findByUser(tenantId, userId)
                .filter(UserTotpFactor::isActive)
                .orElseThrow(() -> new IllegalStateException("TOTP MFA is not currently active"));
        Instant now = clock.instant();
        String plainSecret = secretCipher.decrypt(factor.secretBase32());
        OptionalLong matchedStep = TotpCodec.verifyCode(
                plainSecret, code, now, factor.lastVerifiedStep());
        if (matchedStep.isEmpty()) {
            throw new IllegalArgumentException("Current TOTP verification code is invalid");
        }
        boolean disabled = totpRepository.disable(tenantId, userId, factor.version(), now);
        if (!disabled) {
            throw new IllegalStateException("TOTP disable version conflict");
        }
        recordAudit(tenantId, userId, "TOTP_DISABLE", now);
        return new TotpStatus(false, UserTotpFactor.STATUS_DISABLED, factor.enrolledAt(), factor.verifiedAt());
    }

    public boolean verifyActiveCode(long tenantId, long userId, String code) {
        var factorOpt = totpRepository.findByUser(tenantId, userId).filter(UserTotpFactor::isActive);
        if (factorOpt.isEmpty()) {
            return false;
        }
        UserTotpFactor factor = factorOpt.get();
        Instant now = clock.instant();
        String plainSecret = secretCipher.decrypt(factor.secretBase32());
        OptionalLong matchedStep = TotpCodec.verifyCode(
                plainSecret, code, now, factor.lastVerifiedStep());
        if (matchedStep.isEmpty()) {
            return false;
        }
        return totpRepository.updateVerifiedStep(
                tenantId, userId, matchedStep.getAsLong(), factor.version(), now);
    }

    private void recordAudit(long tenantId, long userId, String action, Instant now) {
        if (auditEventRecorder == null) {
            return;
        }
        auditEventRecorder.record(new AuditEvent(
                tenantId, userId, action, "TOTP_MFA", userId, java.util.Map.of("action", action), null, now));
    }

    public record TotpStatus(boolean enabled, String status, Instant enrolledAt, Instant verifiedAt) {
    }

    public record TotpEnrollment(String secretBase32, String otpauthUri, String issuer, long periodSeconds) {
    }
}
