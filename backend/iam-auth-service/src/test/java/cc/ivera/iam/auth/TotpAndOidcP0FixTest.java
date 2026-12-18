package cc.ivera.iam.auth;

import cc.ivera.iam.auth.application.command.LoginCommand;
import cc.ivera.iam.auth.application.model.IssuedLoginSession;
import cc.ivera.iam.auth.application.model.LoginResult;
import cc.ivera.iam.auth.application.model.SensitiveRefreshToken;
import cc.ivera.iam.auth.application.port.out.OidcFederationRepository;
import cc.ivera.iam.auth.application.port.out.UserTotpRepository;
import cc.ivera.iam.auth.application.service.AuthenticateLoginUseCase;
import cc.ivera.iam.auth.application.service.ManageOidcAndFederationUseCase;
import cc.ivera.iam.auth.application.service.ManageTotpMfaUseCase;
import cc.ivera.iam.auth.domain.model.CredentialSnapshot;
import cc.ivera.iam.auth.domain.model.IdentityType;
import cc.ivera.iam.auth.domain.model.OidcAuthorizationCode;
import cc.ivera.iam.auth.domain.model.OidcClient;
import cc.ivera.iam.auth.domain.model.PkceVerifier;
import cc.ivera.iam.auth.domain.model.ResolvedLoginIdentity;
import cc.ivera.iam.auth.domain.model.UserTotpFactor;
import cc.ivera.iam.auth.domain.service.TotpCodec;
import cc.ivera.iam.auth.domain.service.TotpSecretCipher;
import cc.ivera.iam.common.security.access.SignedAccessToken;
import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicLong;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class TotpAndOidcP0FixTest {

    @Test
    void def184TotpEncryptsAtRestBlocksActiveOverwriteAndEnforcesOnLogin() {
        Instant fixedNow = Instant.parse("2026-12-16T12:00:00Z");
        Clock clock = Clock.fixed(fixedNow, ZoneOffset.UTC);
        Map<String, UserTotpFactor> store = new ConcurrentHashMap<>();
        AtomicLong ids = new AtomicLong(500L);

        UserTotpRepository repo = new UserTotpRepository() {
            @Override
            public Optional<UserTotpFactor> findByUser(long tenantId, long userId) {
                return Optional.ofNullable(store.get(tenantId + ":" + userId));
            }

            @Override
            public void upsertPending(long id, long tenantId, long userId, String secretBase32, Instant now) {
                store.put(tenantId + ":" + userId, new UserTotpFactor(
                        id, tenantId, userId, secretBase32, UserTotpFactor.STATUS_PENDING,
                        -1L, now, null, 0L, now, now));
            }

            @Override
            public boolean activate(long tenantId, long userId, long verifiedStep, long expectedVersion, Instant now) {
                UserTotpFactor f = store.get(tenantId + ":" + userId);
                store.put(tenantId + ":" + userId, new UserTotpFactor(
                        f.id(), tenantId, userId, f.secretBase32(), UserTotpFactor.STATUS_ACTIVE,
                        verifiedStep, f.enrolledAt(), now, f.version() + 1, f.createdAt(), now));
                return true;
            }

            @Override
            public boolean updateVerifiedStep(long tenantId, long userId, long verifiedStep, long expectedVersion, Instant now) {
                UserTotpFactor f = store.get(tenantId + ":" + userId);
                store.put(tenantId + ":" + userId, new UserTotpFactor(
                        f.id(), tenantId, userId, f.secretBase32(), f.status(),
                        verifiedStep, f.enrolledAt(), f.verifiedAt(), f.version() + 1, f.createdAt(), now));
                return true;
            }

            @Override
            public boolean disable(long tenantId, long userId, long expectedVersion, Instant now) {
                return true;
            }
        };

        TotpSecretCipher cipher = new TotpSecretCipher("unit-test-totp-aes-256-gcm-secret");
        ManageTotpMfaUseCase totpUseCase = new ManageTotpMfaUseCase(repo, ids::incrementAndGet, clock, "IAM", cipher);

        var enrolled = totpUseCase.enroll(10L, 20L, "alice");
        String storedSecret = store.get("10:20").secretBase32();
        assertTrue(storedSecret.startsWith(TotpSecretCipher.PREFIX), "TOTP secret must be AES-GCM encrypted at rest");
        assertEquals(enrolled.secretBase32(), cipher.decrypt(storedSecret));

        String code0 = TotpCodec.generateCode(enrolled.secretBase32(), fixedNow.minusSeconds(30).getEpochSecond() / TotpCodec.PERIOD_SECONDS);
        totpUseCase.verifyAndEnable(10L, 20L, code0);

        // DEF-184: Re-enrolling while ACTIVE must fail closed
        IllegalStateException overwriteEx = assertThrows(
                IllegalStateException.class,
                () -> totpUseCase.enroll(10L, 20L, "alice"));
        assertTrue(overwriteEx.getMessage().contains("IAM_TOTP_ALREADY_ACTIVE"));

        // DEF-184: Login without TOTP code must return IAM_MFA_TOTP_REQUIRED
        AuthenticateLoginUseCase loginUseCase = new AuthenticateLoginUseCase(
                (tenantCode, type, id) -> Optional.of(new ResolvedLoginIdentity(10L, 20L, true)),
                new cc.ivera.iam.auth.application.port.out.CredentialRepository() {
                    @Override
                    public Optional<CredentialSnapshot> findByTenantAndUser(long tenantId, long userId) {
                        return Optional.of(new CredentialSnapshot(10L, 20L, "$argon2id$dummy", true, false, null));
                    }

                    @Override
                    public void performEnumerationResistantDummyLookup(String tenantCode) {
                    }
                },
                new cc.ivera.iam.auth.application.port.out.PasswordVerifier() {
                    @Override
                    public boolean verify(char[] rawPassword, String phc) {
                        return true;
                    }

                    @Override
                    public boolean verifyAgainstDummy(char[] rawPassword) {
                        return false;
                    }
                },
                (resolved, reqId) -> new IssuedLoginSession(
                        "jwt-token", 900L, new SensitiveRefreshToken("rt_0123456789abcdef0123456789abcdef0123456789ab".toCharArray()),
                        100L, resolved.userId(), resolved.tenantId(), 1L),
                attempt -> {
                },
                clock,
                totpUseCase);

        LoginResult withoutTotp = loginUseCase.authenticate(new LoginCommand(
                "acme", IdentityType.USERNAME, "alice", "Secret123!".toCharArray(), "req-12345678"));
        assertFalse(withoutTotp.authenticated());
        assertEquals(LoginResult.MFA_REQUIRED_CODE, withoutTotp.publicCode());

        String codeNow = TotpCodec.generateCode(enrolled.secretBase32(), fixedNow.getEpochSecond() / TotpCodec.PERIOD_SECONDS);
        LoginResult withTotp = loginUseCase.authenticate(new LoginCommand(
                "acme", IdentityType.USERNAME, "alice", "Secret123!".toCharArray(), "req-12345679", codeNow));
        assertTrue(withTotp.authenticated());
    }

    @Test
    void def183OidcTokenExchangeIssuesRealSignedJwtAndIdToken() {
        Instant now = Instant.parse("2026-12-16T12:00:00Z");
        Clock clock = Clock.fixed(now, ZoneOffset.UTC);
        AtomicLong ids = new AtomicLong(800L);
        Map<String, OidcClient> clients = new ConcurrentHashMap<>();
        Map<String, OidcAuthorizationCode> codes = new ConcurrentHashMap<>();

        OidcFederationRepository repo = new OidcFederationRepository() {
            @Override
            public void insertClient(OidcClient client) {
                clients.put(client.tenantId() + ":" + client.clientId(), client);
            }

            @Override
            public Optional<OidcClient> findClient(long tenantId, String clientId) {
                return Optional.ofNullable(clients.get(tenantId + ":" + clientId));
            }

            @Override
            public List<OidcClient> listClients(long tenantId) {
                return List.copyOf(clients.values());
            }

            @Override
            public boolean disableClient(long tenantId, String clientId, Instant updatedAt) {
                return true;
            }

            @Override
            public void insertAuthorizationCode(OidcAuthorizationCode code) {
                codes.put(code.codeHash(), code);
            }

            @Override
            public Optional<OidcAuthorizationCode> findAuthorizationCode(long tenantId, String codeHash) {
                return Optional.ofNullable(codes.get(codeHash));
            }

            @Override
            public boolean consumeAuthorizationCode(long tenantId, long id, Instant consumedAt) {
                return true;
            }

            @Override
            public void upsertIdentityProvider(cc.ivera.iam.auth.domain.model.IdentityProviderConfig config) {
            }

            @Override
            public Optional<cc.ivera.iam.auth.domain.model.IdentityProviderConfig> findIdentityProvider(long tenantId, String providerCode) {
                return Optional.empty();
            }

            @Override
            public List<cc.ivera.iam.auth.domain.model.IdentityProviderConfig> listIdentityProviders(long tenantId) {
                return List.of();
            }

            @Override
            public boolean disableIdentityProvider(long tenantId, String providerCode, Instant updatedAt) {
                return true;
            }
        };

        ManageOidcAndFederationUseCase useCase = new ManageOidcAndFederationUseCase(
                repo,
                ids::incrementAndGet,
                clock,
                req -> new SignedAccessToken(
                        "eyJhbGciOiJFUzI1NiJ9.eyJzdWIiOiIyMCJ9.c2lnbmF0dXJl",
                        now,
                        now.plusSeconds(300L)));

        var reg = useCase.registerClient(
                10L, "portal-app", "Portal", true,
                List.of("https://portal.example.com/cb"),
                List.of("authorization_code"),
                List.of("openid", "profile"),
                true, 1L);

        String verifier = "dBjftJeZ4CVP-mB92K27uhbUJU1p1r_wW1gFWFOEjXk";
        String challenge = PkceVerifier.computeS256Challenge(verifier);
        var issued = useCase.issueAuthorizationCode(
                10L, 20L, "portal-app", "https://portal.example.com/cb", "openid profile", challenge, "S256");

        var exchanged = useCase.exchangeAuthorizationCode(
                "portal-app", reg.plaintextSecret(), issued.code(), "https://portal.example.com/cb", verifier);

        assertNotNull(exchanged.accessToken());
        assertEquals("eyJhbGciOiJFUzI1NiJ9.eyJzdWIiOiIyMCJ9.c2lnbmF0dXJl", exchanged.accessToken());
        assertEquals("eyJhbGciOiJFUzI1NiJ9.eyJzdWIiOiIyMCJ9.c2lnbmF0dXJl", exchanged.idToken());
        assertEquals(300L, exchanged.expiresInSeconds());
    }
}
