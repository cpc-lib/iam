package cc.ivera.iam.auth.application.service;

import cc.ivera.iam.auth.application.port.out.WebAuthnRepository;
import cc.ivera.iam.auth.domain.model.WebAuthnChallenge;
import cc.ivera.iam.auth.domain.model.WebAuthnCredential;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.MessageDigest;
import java.security.Signature;
import java.security.spec.ECGenParameterSpec;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Base64;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicLong;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Cryptographic assertion verification regression tests for {@link WebAuthnPasskeyUseCase} (DEF-084).
 */
class WebAuthnPasskeyUseCaseTest {

    private static final Instant NOW = Instant.parse("2026-12-10T12:00:00Z");

    private InMemoryWebAuthnRepository repository;
    private WebAuthnPasskeyUseCase useCase;
    private KeyPair ecKeyPair;
    private String publicKeyB64;

    @BeforeEach
    void setUp() throws Exception {
        repository = new InMemoryWebAuthnRepository();
        AtomicLong ids = new AtomicLong(1000L);
        useCase = new WebAuthnPasskeyUseCase(repository, ids::incrementAndGet, Clock.fixed(NOW, ZoneOffset.UTC));

        KeyPairGenerator keyGen = KeyPairGenerator.getInstance("EC");
        keyGen.initialize(new ECGenParameterSpec("secp256r1"));
        ecKeyPair = keyGen.generateKeyPair();
        publicKeyB64 = Base64.getUrlEncoder().withoutPadding().encodeToString(ecKeyPair.getPublic().getEncoded());
    }

    @Test
    void verifiesValidEcdsaAssertionWithAuthenticatorDataAndAdvancesSignCount() throws Exception {
        registerCredential("cred-1", 1L);

        WebAuthnPasskeyUseCase.AuthenticationOptions opts =
                useCase.createAuthenticationOptions(10001L, 100001L, "alice", "iam.example.com");

        String clientDataJson = "{\"type\":\"webauthn.get\",\"challenge\":\"" + opts.challenge()
                + "\",\"origin\":\"https://iam.example.com\"}";
        byte[] clientDataBytes = clientDataJson.getBytes(StandardCharsets.UTF_8);
        byte[] authData = buildAuthenticatorData("iam.example.com", (byte) 0x01, 2);
        byte[] signedPayload = concat(authData, sha256(clientDataBytes));
        byte[] signature = signEcdsa(signedPayload);

        WebAuthnPasskeyUseCase.AuthenticationVerifyResult result = useCase.verifyAuthentication(
                10001L,
                opts.challengeId(),
                "cred-1",
                2L,
                b64Url(clientDataBytes),
                b64Url(signature),
                b64Url(authData));

        assertThat(result.authenticated()).isTrue();
        assertThat(result.signCount()).isEqualTo(2L);
        assertThat(result.userId()).isEqualTo("100001");
    }

    @Test
    void rejectsTamperedSignatureOrForgedClientData() throws Exception {
        registerCredential("cred-2", 1L);

        WebAuthnPasskeyUseCase.AuthenticationOptions opts1 =
                useCase.createAuthenticationOptions(10001L, 100001L, "alice", "iam.example.com");
        String clientDataJson = "{\"type\":\"webauthn.get\",\"challenge\":\"" + opts1.challenge()
                + "\",\"origin\":\"https://iam.example.com\"}";
        byte[] authData = buildAuthenticatorData("iam.example.com", (byte) 0x01, 2);
        byte[] wrongSignature = signEcdsa("different-payload".getBytes(StandardCharsets.UTF_8));

        assertThatThrownBy(() -> useCase.verifyAuthentication(
                10001L,
                opts1.challengeId(),
                "cred-2",
                2L,
                b64Url(clientDataJson.getBytes(StandardCharsets.UTF_8)),
                b64Url(wrongSignature),
                b64Url(authData)))
                .isInstanceOf(SecurityException.class)
                .hasMessageContaining("IAM_WEBAUTHN_SIGNATURE_INVALID");

        // Wrong origin must be rejected even with valid signature
        WebAuthnPasskeyUseCase.AuthenticationOptions opts2 =
                useCase.createAuthenticationOptions(10001L, 100001L, "alice", "iam.example.com");
        String evilOriginJson = "{\"type\":\"webauthn.get\",\"challenge\":\"" + opts2.challenge()
                + "\",\"origin\":\"https://evil.attacker.test\"}";
        byte[] evilBytes = evilOriginJson.getBytes(StandardCharsets.UTF_8);
        assertThatThrownBy(() -> useCase.verifyAuthentication(
                10001L,
                opts2.challengeId(),
                "cred-2",
                2L,
                b64Url(evilBytes),
                b64Url(signEcdsa(evilBytes))))
                .isInstanceOf(SecurityException.class)
                .hasMessageContaining("IAM_WEBAUTHN_ORIGIN_INVALID");

        // Wrong challenge must be rejected
        WebAuthnPasskeyUseCase.AuthenticationOptions opts3 =
                useCase.createAuthenticationOptions(10001L, 100001L, "alice", "iam.example.com");
        String wrongChallengeJson = "{\"type\":\"webauthn.get\",\"challenge\":\"forged-challenge\","
                + "\"origin\":\"https://iam.example.com\"}";
        byte[] wrongChallengeBytes = wrongChallengeJson.getBytes(StandardCharsets.UTF_8);
        assertThatThrownBy(() -> useCase.verifyAuthentication(
                10001L,
                opts3.challengeId(),
                "cred-2",
                2L,
                b64Url(wrongChallengeBytes),
                b64Url(signEcdsa(wrongChallengeBytes))))
                .isInstanceOf(SecurityException.class)
                .hasMessageContaining("IAM_WEBAUTHN_CHALLENGE_MISMATCH");
    }

    @Test
    void rejectsMalformedPublicKeyAtRegistration() {
        WebAuthnPasskeyUseCase.RegistrationOptions regOpts =
                useCase.createRegistrationOptions(10001L, 100001L, "alice", "iam.example.com");

        assertThatThrownBy(() -> useCase.verifyRegistration(
                10001L, 100001L, regOpts.challengeId(), "cred-bad", "not-a-valid-key", 0L, "internal", "Laptop"))
                .isInstanceOf(SecurityException.class)
                .hasMessageContaining("IAM_WEBAUTHN_PUBLIC_KEY_INVALID");
    }

    @Test
    void rejectsDisallowedRpIdMissingAuthDataAndForgedSignCount() throws Exception {
        assertThatThrownBy(() -> useCase.createRegistrationOptions(10001L, 100001L, "alice", "evil.attacker.com"))
                .isInstanceOf(SecurityException.class)
                .hasMessageContaining("IAM_WEBAUTHN_RPID_NOT_ALLOWED");

        registerCredential("cred-3", 5L);

        // Missing authenticatorData must be rejected fail-closed
        WebAuthnPasskeyUseCase.AuthenticationOptions optsMissing =
                useCase.createAuthenticationOptions(10001L, 100001L, "alice", "iam.example.com");
        byte[] cdMissing = ("{\"type\":\"webauthn.get\",\"challenge\":\"" + optsMissing.challenge()
                + "\",\"origin\":\"https://iam.example.com\"}").getBytes(StandardCharsets.UTF_8);
        assertThatThrownBy(() -> useCase.verifyAuthentication(
                10001L, optsMissing.challengeId(), "cred-3", 10L, b64Url(cdMissing), b64Url(signEcdsa(cdMissing)), null))
                .isInstanceOf(SecurityException.class)
                .hasMessageContaining("IAM_WEBAUTHN_AUTH_DATA_REQUIRED");

        // JSON claims signCount=99, but signed authenticatorData has signCount=5 (<= stored 5) -> clone detected
        WebAuthnPasskeyUseCase.AuthenticationOptions optsClone =
                useCase.createAuthenticationOptions(10001L, 100001L, "alice", "iam.example.com");
        byte[] cdClone = ("{\"type\":\"webauthn.get\",\"challenge\":\"" + optsClone.challenge()
                + "\",\"origin\":\"https://iam.example.com\"}").getBytes(StandardCharsets.UTF_8);
        byte[] regressedAuthData = buildAuthenticatorData("iam.example.com", (byte) 0x01, 5);
        byte[] sigClone = signEcdsa(concat(regressedAuthData, sha256(cdClone)));
        assertThatThrownBy(() -> useCase.verifyAuthentication(
                10001L, optsClone.challengeId(), "cred-3", 99L, b64Url(cdClone), b64Url(sigClone), b64Url(regressedAuthData)))
                .isInstanceOf(SecurityException.class)
                .hasMessageContaining("IAM_WEBAUTHN_CLONE_DETECTED");
    }

    private void registerCredential(String credentialId, long initialSignCount) {
        WebAuthnPasskeyUseCase.RegistrationOptions regOpts =
                useCase.createRegistrationOptions(10001L, 100001L, "alice", "iam.example.com");
        useCase.verifyRegistration(
                10001L, 100001L, regOpts.challengeId(), credentialId, publicKeyB64, initialSignCount, "internal", "MacBook");
    }

    private byte[] signEcdsa(byte[] payload) throws Exception {
        Signature sig = Signature.getInstance("SHA256withECDSA");
        sig.initSign(ecKeyPair.getPrivate());
        sig.update(payload);
        return sig.sign();
    }

    private static byte[] buildAuthenticatorData(String rpId, byte flags, int signCount) throws Exception {
        byte[] rpIdHash = sha256(rpId.getBytes(StandardCharsets.UTF_8));
        byte[] authData = new byte[37];
        System.arraycopy(rpIdHash, 0, authData, 0, 32);
        authData[32] = flags;
        authData[33] = (byte) (signCount >>> 24);
        authData[34] = (byte) (signCount >>> 16);
        authData[35] = (byte) (signCount >>> 8);
        authData[36] = (byte) signCount;
        return authData;
    }

    private static byte[] sha256(byte[] input) throws Exception {
        return MessageDigest.getInstance("SHA-256").digest(input);
    }

    private static byte[] concat(byte[] a, byte[] b) {
        byte[] out = new byte[a.length + b.length];
        System.arraycopy(a, 0, out, 0, a.length);
        System.arraycopy(b, 0, out, a.length, b.length);
        return out;
    }

    private static String b64Url(byte[] bytes) {
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }

    private static final class InMemoryWebAuthnRepository implements WebAuthnRepository {
        private final Map<String, WebAuthnChallenge> challenges = new ConcurrentHashMap<>();
        private final Map<String, WebAuthnCredential> credentials = new ConcurrentHashMap<>();

        @Override
        public void saveChallenge(WebAuthnChallenge challenge) {
            challenges.put(challenge.tenantId() + ":" + challenge.challengeId(), challenge);
        }

        @Override
        public Optional<WebAuthnChallenge> findPendingChallenge(long tenantId, String challengeId) {
            return Optional.ofNullable(challenges.get(tenantId + ":" + challengeId));
        }

        @Override
        public boolean markChallengeConsumed(long tenantId, String challengeId, Instant consumedAt) {
            return challenges.remove(tenantId + ":" + challengeId) != null;
        }

        @Override
        public WebAuthnCredential saveCredential(WebAuthnCredential credential) {
            credentials.put(credential.tenantId() + ":" + credential.credentialId(), credential);
            return credential;
        }

        @Override
        public Optional<WebAuthnCredential> findCredentialByTenantAndCredentialId(long tenantId, String credentialId) {
            return Optional.ofNullable(credentials.get(tenantId + ":" + credentialId));
        }

        @Override
        public List<WebAuthnCredential> findCredentialsByUser(long tenantId, long userId) {
            return credentials.values().stream()
                    .filter(c -> c.tenantId() == tenantId && c.userId() == userId)
                    .toList();
        }

        @Override
        public boolean updateCredentialSignCount(long tenantId, long id, long signCount, Instant lastUsedAt) {
            credentials.replaceAll((k, v) -> v.id() == id
                    ? new WebAuthnCredential(v.id(), v.tenantId(), v.userId(), v.credentialId(), v.publicKeyCose(),
                            signCount, v.aaguid(), v.transports(), v.deviceName(), v.status(), v.createdAt(), lastUsedAt)
                    : v);
            return true;
        }

        @Override
        public boolean revokeCredential(long tenantId, long userId, long id) {
            return credentials.values().removeIf(c -> c.tenantId() == tenantId && c.userId() == userId && c.id() == id);
        }
    }
}
