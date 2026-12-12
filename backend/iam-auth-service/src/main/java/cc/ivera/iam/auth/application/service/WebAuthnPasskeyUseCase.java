package cc.ivera.iam.auth.application.service;

import cc.ivera.iam.common.core.id.PositiveIdGenerator;
import cc.ivera.iam.auth.application.port.out.WebAuthnRepository;
import cc.ivera.iam.auth.domain.model.WebAuthnCeremonyType;
import cc.ivera.iam.auth.domain.model.WebAuthnChallenge;
import cc.ivera.iam.auth.domain.model.WebAuthnCredential;
import cc.ivera.iam.auth.domain.model.WebAuthnCredentialStatus;
import cc.ivera.iam.common.web.json.NumericLong;
import org.springframework.transaction.annotation.Transactional;

import java.security.SecureRandom;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;

public class WebAuthnPasskeyUseCase {

    private static final Duration CHALLENGE_TTL = Duration.ofMinutes(5);
    private static final String RP_NAME = "IAM Platform";
    private static final long TIMEOUT_MS = 300_000L;
    private static final List<Integer> PUB_KEY_CRED_PARAMS = List.of(-7, -257);

    private final WebAuthnRepository repository;
    private final PositiveIdGenerator idGenerator;
    private final Clock clock;
    private final WebAuthnRelyingPartyPolicy relyingPartyPolicy;
    private final WebAuthnAssertionVerifier assertionVerifier;

    public WebAuthnPasskeyUseCase(
            WebAuthnRepository repository,
            PositiveIdGenerator idGenerator,
            Clock clock) {
        this(repository, idGenerator, clock, new SecureRandom(),
                WebAuthnRelyingPartyPolicy.DEFAULT_ALLOWED_RP_IDS);
    }

    public WebAuthnPasskeyUseCase(
            WebAuthnRepository repository,
            PositiveIdGenerator idGenerator,
            Clock clock,
            SecureRandom secureRandom) {
        this(repository, idGenerator, clock, secureRandom,
                WebAuthnRelyingPartyPolicy.DEFAULT_ALLOWED_RP_IDS);
    }

    public WebAuthnPasskeyUseCase(
            WebAuthnRepository repository,
            PositiveIdGenerator idGenerator,
            Clock clock,
            Set<String> allowedRpIds) {
        this(repository, idGenerator, clock, new SecureRandom(), allowedRpIds);
    }

    public WebAuthnPasskeyUseCase(
            WebAuthnRepository repository,
            PositiveIdGenerator idGenerator,
            Clock clock,
            SecureRandom secureRandom,
            Set<String> allowedRpIds) {
        this.repository = Objects.requireNonNull(repository, "repository must not be null");
        this.idGenerator = Objects.requireNonNull(idGenerator, "idGenerator must not be null");
        this.clock = Objects.requireNonNull(clock, "clock must not be null");
        this.relyingPartyPolicy = new WebAuthnRelyingPartyPolicy(secureRandom, allowedRpIds);
        this.assertionVerifier = new WebAuthnAssertionVerifier();
    }

    public RegistrationOptions createRegistrationOptions(
            long tenantId,
            long userId,
            String username,
            String rpId) {
        if (username == null || username.isBlank()) {
            throw new IllegalArgumentException("username must not be blank");
        }
        String resolvedRpId = relyingPartyPolicy.resolveAllowedRpId(rpId);
        String challengeId = UUID.randomUUID().toString();
        String challengeB64 = relyingPartyPolicy.generateChallengeBase64Url();
        Instant now = clock.instant();
        Instant expiresAt = now.plus(CHALLENGE_TTL);

        WebAuthnChallenge challenge = new WebAuthnChallenge(
                challengeId,
                tenantId,
                userId,
                username.trim(),
                WebAuthnCeremonyType.REGISTRATION,
                challengeB64,
                resolvedRpId,
                "PENDING",
                expiresAt,
                now);
        repository.saveChallenge(challenge);

        return new RegistrationOptions(
                challengeId,
                challengeB64,
                resolvedRpId,
                RP_NAME,
                Long.toUnsignedString(userId),
                username.trim(),
                PUB_KEY_CRED_PARAMS,
                TIMEOUT_MS);
    }

    public WebAuthnCredential verifyRegistration(
            long tenantId,
            long userId,
            String challengeId,
            String credentialId,
            String publicKeyCose,
            long initialSignCount,
            String transports,
            String deviceName) {
        return verifyRegistration(
                tenantId,
                userId,
                challengeId,
                credentialId,
                publicKeyCose,
                initialSignCount,
                null,
                transports,
                deviceName);
    }

    @Transactional(rollbackFor = Exception.class)
    public WebAuthnCredential verifyRegistration(
            long tenantId,
            long userId,
            String challengeId,
            String credentialId,
            String publicKeyCose,
            long initialSignCount,
            String aaguid,
            String transports,
            String deviceName) {
        if (challengeId == null || challengeId.isBlank()) {
            throw new IllegalArgumentException("challengeId must not be blank");
        }
        if (credentialId == null || credentialId.isBlank()) {
            throw new IllegalArgumentException("credentialId must not be blank");
        }
        if (publicKeyCose == null || publicKeyCose.isBlank()) {
            throw new IllegalArgumentException("publicKeyCose must not be blank");
        }
        // Fail-Closed (DEF-084): validate public key material is parseable before registration.
        assertionVerifier.assertSupportedPublicKey(publicKeyCose.trim());

        Instant now = clock.instant();
        WebAuthnChallenge challenge = repository.findPendingChallenge(tenantId, challengeId.trim())
                .orElseThrow(() -> new SecurityException("IAM_WEBAUTHN_CHALLENGE_INVALID: challenge not found or already consumed"));

        if (challenge.ceremonyType() != WebAuthnCeremonyType.REGISTRATION || !challenge.isPendingAndValidAt(now)) {
            throw new SecurityException("IAM_WEBAUTHN_CHALLENGE_EXPIRED: registration challenge expired or invalid");
        }
        if (challenge.userId() != null && challenge.userId() != userId) {
            throw new SecurityException("IAM_WEBAUTHN_USER_MISMATCH: challenge userId mismatch");
        }
        if (!repository.markChallengeConsumed(tenantId, challenge.challengeId(), now)) {
            throw new SecurityException("IAM_WEBAUTHN_CHALLENGE_CONSUMED: challenge already consumed");
        }
        if (repository.findCredentialByTenantAndCredentialId(tenantId, credentialId.trim()).isPresent()) {
            throw new IllegalStateException("IAM_WEBAUTHN_CREDENTIAL_EXISTS: credential already registered");
        }

        String resolvedDeviceName = (deviceName == null || deviceName.isBlank())
                ? "Passkey Authenticator"
                : deviceName.trim();
        WebAuthnCredential credential = new WebAuthnCredential(
                idGenerator.nextId(),
                tenantId,
                userId,
                credentialId.trim(),
                publicKeyCose.trim(),
                Math.max(0L, initialSignCount),
                aaguid == null || aaguid.isBlank() ? "00000000-0000-0000-0000-000000000000" : aaguid.trim(),
                transports == null || transports.isBlank() ? "internal,hybrid" : transports.trim(),
                resolvedDeviceName,
                WebAuthnCredentialStatus.ACTIVE,
                now,
                now);
        return repository.saveCredential(credential);
    }

    public AuthenticationOptions createAuthenticationOptions(
            long tenantId,
            String username,
            String rpId) {
        return createAuthenticationOptions(tenantId, null, username, rpId);
    }

    public AuthenticationOptions createAuthenticationOptions(
            long tenantId,
            Long userId,
            String username,
            String rpId) {
        String resolvedRpId = relyingPartyPolicy.resolveAllowedRpId(rpId);
        String challengeId = UUID.randomUUID().toString();
        String challengeB64 = relyingPartyPolicy.generateChallengeBase64Url();
        Instant now = clock.instant();
        Instant expiresAt = now.plus(CHALLENGE_TTL);

        WebAuthnChallenge challenge = new WebAuthnChallenge(
                challengeId,
                tenantId,
                userId,
                username == null || username.isBlank() ? null : username.trim(),
                WebAuthnCeremonyType.AUTHENTICATION,
                challengeB64,
                resolvedRpId,
                "PENDING",
                expiresAt,
                now);
        repository.saveChallenge(challenge);

        List<String> allowedCredentialIds = userId == null
                ? List.of()
                : repository.findCredentialsByUser(tenantId, userId).stream()
                        .filter(c -> c.status() == WebAuthnCredentialStatus.ACTIVE)
                        .map(WebAuthnCredential::credentialId)
                        .toList();

        return new AuthenticationOptions(
                challengeId,
                challengeB64,
                resolvedRpId,
                TIMEOUT_MS,
                "preferred",
                allowedCredentialIds);
    }

    public AuthenticationVerifyResult verifyAuthentication(
            long tenantId,
            String challengeId,
            String credentialId,
            long authenticatorSignCount,
            String clientDataJsonB64,
            String signatureB64) {
        return verifyAuthentication(
                tenantId,
                challengeId,
                credentialId,
                authenticatorSignCount,
                clientDataJsonB64,
                signatureB64,
                null);
    }

    @Transactional(rollbackFor = Exception.class)
    public AuthenticationVerifyResult verifyAuthentication(
            long tenantId,
            String challengeId,
            String credentialId,
            long authenticatorSignCount,
            String clientDataJsonB64,
            String signatureB64,
            String authenticatorDataB64) {
        if (challengeId == null || challengeId.isBlank()) {
            throw new IllegalArgumentException("challengeId must not be blank");
        }
        if (credentialId == null || credentialId.isBlank()) {
            throw new IllegalArgumentException("credentialId must not be blank");
        }
        if (clientDataJsonB64 == null || clientDataJsonB64.isBlank()
                || signatureB64 == null || signatureB64.isBlank()) {
            throw new SecurityException("IAM_WEBAUTHN_ASSERTION_INVALID: missing assertion payload");
        }
        Instant now = clock.instant();
        WebAuthnChallenge challenge = repository.findPendingChallenge(tenantId, challengeId.trim())
                .orElseThrow(() -> new SecurityException("IAM_WEBAUTHN_CHALLENGE_INVALID: challenge not found or already consumed"));

        if (challenge.ceremonyType() != WebAuthnCeremonyType.AUTHENTICATION || !challenge.isPendingAndValidAt(now)) {
            throw new SecurityException("IAM_WEBAUTHN_CHALLENGE_EXPIRED: authentication challenge expired or invalid");
        }
        if (!repository.markChallengeConsumed(tenantId, challenge.challengeId(), now)) {
            throw new SecurityException("IAM_WEBAUTHN_CHALLENGE_CONSUMED: challenge already consumed");
        }

        WebAuthnCredential credential = repository.findCredentialByTenantAndCredentialId(tenantId, credentialId.trim())
                .orElseThrow(() -> new SecurityException("IAM_WEBAUTHN_CREDENTIAL_NOT_FOUND: passkey credential not registered"));
        if (credential.status() != WebAuthnCredentialStatus.ACTIVE) {
            throw new SecurityException("IAM_WEBAUTHN_CREDENTIAL_REVOKED: passkey credential is revoked");
        }
        if (challenge.userId() != null && !challenge.userId().equals(credential.userId())) {
            throw new SecurityException("IAM_WEBAUTHN_USER_MISMATCH: challenge userId does not match credential owner");
        }

        // DEF-084 / DEF-118: Verify clientDataJSON, mandatory authenticatorData (rpIdHash, UP, signed signCount), and signature.
        WebAuthnAssertionVerifier.VerifiedAssertion assertion = assertionVerifier.verifyAssertion(
                credential.publicKeyCose(),
                clientDataJsonB64.trim(),
                signatureB64.trim(),
                authenticatorDataB64,
                challenge.challengeB64(),
                challenge.rpId());

        long verifiedSignCount = assertion.signCount();
        if (credential.signCount() > 0 && verifiedSignCount <= credential.signCount()) {
            throw new SecurityException("IAM_WEBAUTHN_CLONE_DETECTED: authenticator signCount regression detected");
        }

        long nextSignCount = Math.max(credential.signCount(), verifiedSignCount);
        if (!repository.updateCredentialSignCount(tenantId, credential.id(), nextSignCount, now)) {
            throw new SecurityException("IAM_WEBAUTHN_CLONE_DETECTED: concurrent signCount regression detected");
        }

        return new AuthenticationVerifyResult(
                true,
                Long.toUnsignedString(credential.tenantId()),
                Long.toUnsignedString(credential.userId()),
                credential.credentialId(),
                credential.deviceName(),
                nextSignCount,
                now);
    }

    public List<WebAuthnCredential> listCredentials(long tenantId, long userId) {
        return repository.findCredentialsByUser(tenantId, userId);
    }

    public void revokeCredential(long tenantId, long userId, long id) {
        boolean updated = repository.revokeCredential(tenantId, userId, id);
        if (!updated) {
            throw new IllegalArgumentException("Passkey credential not found or already revoked");
        }
    }

    public record RegistrationOptions(
            String challengeId,
            String challenge,
            String rpId,
            String rpName,
            String userId,
            String username,
            List<Integer> pubKeyCredParams,
            @NumericLong long timeout) {
    }

    public record AuthenticationOptions(
            String challengeId,
            String challenge,
            String rpId,
            @NumericLong long timeout,
            String userVerification,
            List<String> allowCredentials) {
    }

    public record AuthenticationVerifyResult(
            boolean authenticated,
            String tenantId,
            String userId,
            String credentialId,
            String deviceName,
            @NumericLong long signCount,
            Instant authenticatedAt) {
    }
}
