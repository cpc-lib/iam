package cc.ivera.iam.auth;

import cc.ivera.iam.auth.application.port.out.OidcFederationRepository;
import cc.ivera.iam.auth.application.service.ManageOidcAndFederationUseCase;
import cc.ivera.iam.auth.domain.model.IdentityProviderConfig;
import cc.ivera.iam.auth.domain.model.OidcAuthorizationCode;
import cc.ivera.iam.auth.domain.model.OidcClient;
import cc.ivera.iam.auth.domain.model.PkceVerifier;
import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicLong;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Round 12 regression tests for DEF-169 Phase 2 (OIDC Authorization Code + PKCE S256,
 * External IdP Federation, and replay protection).
 */
class Round12OidcPkceFederationScimTest {

    private final Instant baseTime = Instant.parse("2026-12-16T14:00:00Z");

    @Test
    void oidcAuthCodePkceS256FlowRejectsPlainAndReplays() {
        InMemoryOidcRepo repo = new InMemoryOidcRepo();
        AtomicLong seq = new AtomicLong(8000L);
        Clock clock = Clock.fixed(baseTime, ZoneOffset.UTC);
        ManageOidcAndFederationUseCase useCase = new ManageOidcAndFederationUseCase(
                repo, seq::incrementAndGet, clock);

        ManageOidcAndFederationUseCase.RegisteredOidcClient registered = useCase.registerClient(
                10002L,
                "crm-spa",
                "企业 CRM",
                true,
                List.of("https://crm.example.com/callback"),
                List.of("authorization_code"),
                List.of("openid", "profile"),
                true,
                1001L);
        assertNotNull(registered.plaintextSecret());

        String verifier = "dBjftJeZ4CVP-mB92K27uhbUJU1p1r_wW1gFWFOEjXk_1234567890";
        String challenge = PkceVerifier.computeS256Challenge(verifier);

        // Open redirect rejected
        assertThrows(ManageOidcAndFederationUseCase.OidcProtocolException.class, () ->
                useCase.issueAuthorizationCode(
                        10002L, 2001L, "crm-spa", "https://evil.example/cb", "openid", challenge, "S256"));

        // Plain PKCE rejected Fail-Closed
        assertThrows(ManageOidcAndFederationUseCase.OidcProtocolException.class, () ->
                useCase.issueAuthorizationCode(
                        10002L, 2001L, "crm-spa", "https://crm.example.com/callback", "openid", verifier, "plain"));

        // Valid S256 code issuance
        ManageOidcAndFederationUseCase.IssuedAuthorizationCode issued = useCase.issueAuthorizationCode(
                10002L, 2001L, "crm-spa", "https://crm.example.com/callback", "openid profile", challenge, "S256");
        assertTrue(issued.code().startsWith("ac_10002_"));

        // Wrong PKCE verifier rejected
        assertThrows(ManageOidcAndFederationUseCase.OidcProtocolException.class, () ->
                useCase.exchangeAuthorizationCode(
                        "crm-spa", registered.plaintextSecret(), issued.code(),
                        "https://crm.example.com/callback", "wrong-verifier-length-at-least-43-characters-long"));

        // Wrong client secret rejected
        assertThrows(ManageOidcAndFederationUseCase.OidcProtocolException.class, () ->
                useCase.exchangeAuthorizationCode(
                        "crm-spa", "wrong-secret", issued.code(),
                        "https://crm.example.com/callback", verifier));

        // Valid exchange succeeds once
        ManageOidcAndFederationUseCase.VerifiedTokenExchange token = useCase.exchangeAuthorizationCode(
                "crm-spa", registered.plaintextSecret(), issued.code(),
                "https://crm.example.com/callback", verifier);
        assertEquals(10002L, token.tenantId());
        assertEquals(2001L, token.subjectUserId());
        assertEquals("Bearer", token.tokenType());

        // Single-use code replay rejected
        assertThrows(ManageOidcAndFederationUseCase.OidcProtocolException.class, () ->
                useCase.exchangeAuthorizationCode(
                        "crm-spa", registered.plaintextSecret(), issued.code(),
                        "https://crm.example.com/callback", verifier));

        // External IdP federation upsert & disable
        IdentityProviderConfig idp = useCase.upsertIdentityProvider(
                10002L, "feishu-corp", "FEISHU", "飞书 SSO",
                "https://open.feishu.cn", "cli_xxx", "env:FEISHU_SECRET", null, true, true, 1001L);
        assertTrue(idp.enabled());
        assertTrue(idp.autoProvisionScim());
        assertTrue(useCase.disableIdentityProvider(10002L, "feishu-corp"));
    }

    private static final class InMemoryOidcRepo implements OidcFederationRepository {
        private final Map<String, OidcClient> clients = new HashMap<>();
        private final Map<String, OidcAuthorizationCode> codes = new HashMap<>();
        private final Map<String, IdentityProviderConfig> providers = new HashMap<>();

        @Override
        public void insertClient(OidcClient client) {
            clients.put(client.tenantId() + ":" + client.clientId(), client);
        }

        @Override
        public List<OidcClient> listClients(long tenantId) {
            return clients.values().stream().filter(c -> c.tenantId() == tenantId).toList();
        }

        @Override
        public Optional<OidcClient> findClient(long tenantId, String clientId) {
            return Optional.ofNullable(clients.get(tenantId + ":" + clientId));
        }

        @Override
        public boolean disableClient(long tenantId, String clientId, Instant updatedAt) {
            OidcClient c = clients.get(tenantId + ":" + clientId);
            if (c == null || !c.isActive()) {
                return false;
            }
            clients.put(tenantId + ":" + clientId, new OidcClient(
                    c.id(), c.tenantId(), c.clientId(), c.clientName(), c.clientSecretHash(),
                    c.redirectUris(), c.grantTypes(), c.scopes(), c.pkceRequired(),
                    "DISABLED", c.createdBy(), c.createdAt(), updatedAt));
            return true;
        }

        @Override
        public void insertAuthorizationCode(OidcAuthorizationCode code) {
            codes.put(code.tenantId() + ":" + code.codeHash(), code);
        }

        @Override
        public Optional<OidcAuthorizationCode> findAuthorizationCode(long tenantId, String codeHash) {
            return Optional.ofNullable(codes.get(tenantId + ":" + codeHash));
        }

        @Override
        public boolean consumeAuthorizationCode(long tenantId, long codeId, Instant consumedAt) {
            for (Map.Entry<String, OidcAuthorizationCode> e : codes.entrySet()) {
                OidcAuthorizationCode c = e.getValue();
                if (c.tenantId() == tenantId && c.id() == codeId && c.consumedAt() == null) {
                    e.setValue(new OidcAuthorizationCode(
                            c.id(), c.tenantId(), c.codeHash(), c.clientId(), c.userId(),
                            c.redirectUri(), c.scope(), c.codeChallenge(), c.codeChallengeMethod(),
                            c.expiresAt(), consumedAt, c.createdAt()));
                    return true;
                }
            }
            return false;
        }

        @Override
        public List<IdentityProviderConfig> listIdentityProviders(long tenantId) {
            return providers.values().stream().filter(p -> p.tenantId() == tenantId).toList();
        }

        @Override
        public Optional<IdentityProviderConfig> findIdentityProvider(long tenantId, String providerCode) {
            return Optional.ofNullable(providers.get(tenantId + ":" + providerCode));
        }

        @Override
        public void upsertIdentityProvider(IdentityProviderConfig config) {
            providers.put(config.tenantId() + ":" + config.providerCode(), config);
        }

        @Override
        public boolean disableIdentityProvider(long tenantId, String providerCode, Instant updatedAt) {
            IdentityProviderConfig p = providers.get(tenantId + ":" + providerCode);
            if (p == null) {
                return false;
            }
            providers.put(tenantId + ":" + providerCode, new IdentityProviderConfig(
                    p.id(), p.tenantId(), p.providerCode(), p.providerType(), p.displayName(),
                    p.issuerUrl(), p.clientId(), p.clientSecretRef(), p.metadataUrl(),
                    false, p.autoProvisionScim(), p.createdBy(), p.createdAt(), updatedAt));
            return true;
        }
    }
}
