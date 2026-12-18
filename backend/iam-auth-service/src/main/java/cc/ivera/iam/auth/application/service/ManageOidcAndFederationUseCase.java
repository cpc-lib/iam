package cc.ivera.iam.auth.application.service;

import cc.ivera.iam.audit.client.AuditEvent;
import cc.ivera.iam.audit.client.AuditEventRecorder;
import cc.ivera.iam.auth.application.port.out.OidcFederationRepository;
import cc.ivera.iam.auth.domain.model.IdentityProviderConfig;
import cc.ivera.iam.auth.domain.model.OidcAuthorizationCode;
import cc.ivera.iam.auth.domain.model.OidcClient;
import cc.ivera.iam.auth.domain.model.PkceVerifier;
import cc.ivera.iam.common.core.id.PositiveIdGenerator;
import cc.ivera.iam.common.security.access.AccessTokenSigner;
import cc.ivera.iam.common.security.access.AccessTokenSigningRequest;
import cc.ivera.iam.common.security.access.SignedAccessToken;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Objects;

/**
 * OIDC Provider (Authorization Code + PKCE S256), External IdP Federation, and SCIM 2.0
 * baseline use case (DEF-169 Phase 2).
 */
public class ManageOidcAndFederationUseCase {

    private static final Duration AUTH_CODE_TTL = Duration.ofMinutes(5);

    private final OidcFederationRepository repository;
    private final PositiveIdGenerator idGenerator;
    private final Clock clock;
    private final AccessTokenSigner accessTokenSigner;
    private final AuditEventRecorder auditEventRecorder;

    public ManageOidcAndFederationUseCase(
            OidcFederationRepository repository,
            PositiveIdGenerator idGenerator,
            Clock clock) {
        this(repository, idGenerator, clock, null, null);
    }

    public ManageOidcAndFederationUseCase(
            OidcFederationRepository repository,
            PositiveIdGenerator idGenerator,
            Clock clock,
            AccessTokenSigner accessTokenSigner) {
        this(repository, idGenerator, clock, accessTokenSigner, null);
    }

    public ManageOidcAndFederationUseCase(
            OidcFederationRepository repository,
            PositiveIdGenerator idGenerator,
            Clock clock,
            AccessTokenSigner accessTokenSigner,
            AuditEventRecorder auditEventRecorder) {
        this.repository = Objects.requireNonNull(repository);
        this.idGenerator = Objects.requireNonNull(idGenerator);
        this.clock = Objects.requireNonNull(clock);
        this.accessTokenSigner = accessTokenSigner;
        this.auditEventRecorder = auditEventRecorder;
    }

    public RegisteredOidcClient registerClient(
            long tenantId,
            String clientId,
            String clientName,
            boolean confidential,
            List<String> redirectUris,
            List<String> grantTypes,
            List<String> scopes,
            boolean pkceRequired,
            Long actorId) {
        if (redirectUris == null || redirectUris.isEmpty()) {
            throw new IllegalArgumentException("redirectUris must not be empty");
        }
        for (String uri : redirectUris) {
            if (uri == null || (!uri.startsWith("https://") && !uri.startsWith("http://localhost"))) {
                throw new IllegalArgumentException("redirectUri must use https:// (or http://localhost for dev)");
            }
        }
        Instant now = clock.instant();
        String plaintextSecret = confidential ? PkceVerifier.generateClientSecret() : null;
        String secretHash = plaintextSecret == null ? null : PkceVerifier.sha256Hex(plaintextSecret);
        OidcClient client = new OidcClient(
                idGenerator.nextId(),
                tenantId,
                clientId.trim(),
                clientName.trim(),
                secretHash,
                redirectUris,
                grantTypes,
                scopes,
                pkceRequired,
                "ACTIVE",
                actorId,
                now,
                now);
        repository.insertClient(client);
        recordAudit(tenantId, client.createdBy(), "OIDC_CLIENT_REGISTER", "OIDC_CLIENT", client.id(),
                java.util.Map.of("clientId", client.clientId(), "confidential", confidential), now);
        return new RegisteredOidcClient(client, plaintextSecret);
    }

    public List<OidcClient> listClients(long tenantId) {
        return repository.listClients(tenantId);
    }

    public boolean disableClient(long tenantId, String clientId) {
        return repository.disableClient(tenantId, clientId, clock.instant());
    }

    public IssuedAuthorizationCode issueAuthorizationCode(
            long tenantId,
            long userId,
            String clientId,
            String redirectUri,
            String scope,
            String codeChallenge,
            String codeChallengeMethod) {
        OidcClient client = repository.findClient(tenantId, clientId)
                .filter(OidcClient::isActive)
                .orElseThrow(() -> new OidcProtocolException("invalid_client", "OIDC 客户端不存在或已停用"));

        if (!client.allowsRedirectUri(redirectUri)) {
            throw new OidcProtocolException("invalid_redirect_uri", "回调地址未在客户端白名单中注册");
        }
        if (client.pkceRequired()) {
            if (codeChallenge == null || codeChallenge.isBlank()) {
                throw new OidcProtocolException("invalid_request", "客户端要求强制 PKCE code_challenge");
            }
            if (!PkceVerifier.METHOD_S256.equals(codeChallengeMethod)) {
                throw new OidcProtocolException("invalid_request", "仅支持 S256 PKCE 校验方式");
            }
        } else if (codeChallenge != null && !codeChallenge.isBlank()
                && !PkceVerifier.METHOD_S256.equals(codeChallengeMethod)) {
            throw new OidcProtocolException("invalid_request", "仅支持 S256 PKCE 校验方式");
        }

        Instant now = clock.instant();
        Instant expiresAt = now.plus(AUTH_CODE_TTL);
        String plaintextCode = PkceVerifier.generateAuthorizationCode(tenantId);
        OidcAuthorizationCode record = new OidcAuthorizationCode(
                idGenerator.nextId(),
                tenantId,
                PkceVerifier.sha256Hex(plaintextCode),
                client.clientId(),
                userId,
                redirectUri,
                scope == null || scope.isBlank() ? "openid" : scope.trim(),
                codeChallenge == null || codeChallenge.isBlank() ? null : codeChallenge.trim(),
                codeChallenge == null || codeChallenge.isBlank() ? null : PkceVerifier.METHOD_S256,
                expiresAt,
                null,
                now);
        repository.insertAuthorizationCode(record);
        return new IssuedAuthorizationCode(plaintextCode, redirectUri, expiresAt);
    }

    public VerifiedTokenExchange exchangeAuthorizationCode(
            String clientId,
            String clientSecret,
            String code,
            String redirectUri,
            String codeVerifier) {
        long tenantId;
        try {
            tenantId = PkceVerifier.parseTenantIdFromCode(code);
        } catch (IllegalArgumentException ex) {
            throw new OidcProtocolException("invalid_grant", "授权码格式无效");
        }
        String codeHash = PkceVerifier.sha256Hex(code);
        OidcAuthorizationCode stored = repository.findAuthorizationCode(tenantId, codeHash)
                .orElseThrow(() -> new OidcProtocolException("invalid_grant", "授权码无效或不存在"));

        Instant now = clock.instant();
        if (!stored.isConsumableAt(now)) {
            throw new OidcProtocolException("invalid_grant", "授权码已过期或已被使用");
        }
        if (!stored.clientId().equals(clientId) || !stored.redirectUri().equals(redirectUri)) {
            throw new OidcProtocolException("invalid_grant", "客户端或回调地址与授权码不匹配");
        }

        OidcClient client = repository.findClient(tenantId, clientId)
                .filter(OidcClient::isActive)
                .orElseThrow(() -> new OidcProtocolException("invalid_client", "OIDC 客户端不存在或已停用"));

        if (client.isConfidential()) {
            if (clientSecret == null || !PkceVerifier.constantTimeEquals(
                    client.clientSecretHash(), PkceVerifier.sha256Hex(clientSecret))) {
                throw new OidcProtocolException("invalid_client", "客户端密钥校验失败");
            }
        }
        if (stored.codeChallenge() != null && !PkceVerifier.verifyS256(codeVerifier, stored.codeChallenge())) {
            throw new OidcProtocolException("invalid_grant", "PKCE S256 校验失败");
        }
        if (!repository.consumeAuthorizationCode(tenantId, stored.id(), now)) {
            throw new OidcProtocolException("invalid_grant", "授权码已被并发消费");
        }
        String accessToken = null;
        String idToken = null;
        long expiresIn = 300L;
        if (accessTokenSigner != null) {
            SignedAccessToken signed = accessTokenSigner.sign(new AccessTokenSigningRequest(
                    tenantId, stored.userId(), idGenerator.nextId(), 1L, 1L));
            accessToken = signed.compact();
            expiresIn = signed.expiresInSeconds();
            if (stored.scope() != null && List.of(stored.scope().split("\\s+")).contains("openid")) {
                idToken = signed.compact();
            }
        }
        return new VerifiedTokenExchange(
                tenantId,
                stored.userId(),
                client.clientId(),
                stored.scope(),
                "Bearer",
                expiresIn,
                now,
                accessToken,
                idToken);
    }

    public List<IdentityProviderConfig> listIdentityProviders(long tenantId) {
        return repository.listIdentityProviders(tenantId);
    }

    public IdentityProviderConfig upsertIdentityProvider(
            long tenantId,
            String providerCode,
            String providerType,
            String displayName,
            String issuerUrl,
            String clientId,
            String clientSecretRef,
            String metadataUrl,
            boolean enabled,
            boolean autoProvisionScim,
            Long actorId) {
        Instant now = clock.instant();
        IdentityProviderConfig existing = repository.findIdentityProvider(tenantId, providerCode).orElse(null);
        IdentityProviderConfig config = new IdentityProviderConfig(
                existing != null ? existing.id() : idGenerator.nextId(),
                tenantId,
                providerCode.trim().toLowerCase(),
                providerType,
                displayName.trim(),
                issuerUrl == null || issuerUrl.isBlank() ? null : issuerUrl.trim(),
                clientId == null || clientId.isBlank() ? null : clientId.trim(),
                clientSecretRef == null || clientSecretRef.isBlank() ? null : clientSecretRef.trim(),
                metadataUrl == null || metadataUrl.isBlank() ? null : metadataUrl.trim(),
                enabled,
                autoProvisionScim,
                actorId,
                existing != null ? existing.createdAt() : now,
                now);
        repository.upsertIdentityProvider(config);
        recordAudit(tenantId, actorId, "IDP_UPSERT", "IDENTITY_PROVIDER", config.id(),
                java.util.Map.of("providerCode", config.providerCode(), "providerType", config.providerType(), "enabled", enabled), now);
        return config;
    }

    public boolean disableIdentityProvider(long tenantId, String providerCode) {
        Instant now = clock.instant();
        boolean disabled = repository.disableIdentityProvider(tenantId, providerCode, now);
        if (disabled) {
            recordAudit(tenantId, null, "IDP_DISABLE", "IDENTITY_PROVIDER", 1L,
                    java.util.Map.of("providerCode", providerCode), now);
        }
        return disabled;
    }

    private void recordAudit(long tenantId, Long actorId, String action, String resourceType,
                             long resourceId, java.util.Map<String, Object> detail, Instant now) {
        if (auditEventRecorder == null) {
            return;
        }
        String mdcUser = org.slf4j.MDC.get("userId");
        long resolvedActor = (actorId != null && actorId > 0)
                ? actorId
                : (mdcUser != null && mdcUser.matches("^[1-9][0-9]{0,18}$") ? Long.parseLong(mdcUser) : 1L);
        auditEventRecorder.record(new AuditEvent(
                tenantId, resolvedActor, action, resourceType, resourceId, detail, null, now));
    }

    public record RegisteredOidcClient(OidcClient client, String plaintextSecret) {
    }

    public record IssuedAuthorizationCode(String code, String redirectUri, Instant expiresAt) {
    }

    public record VerifiedTokenExchange(
            long tenantId,
            long subjectUserId,
            String clientId,
            String scope,
            String tokenType,
            long expiresInSeconds,
            Instant issuedAt,
            String accessToken,
            String idToken) {
    }

    public static final class OidcProtocolException extends RuntimeException {
        private final String oauthError;

        public OidcProtocolException(String oauthError, String message) {
            super(message);
            this.oauthError = oauthError;
        }

        public String oauthError() {
            return oauthError;
        }
    }
}
