package cc.ivera.iam.auth.application.service;

import cc.ivera.iam.audit.client.AuditEvent;
import cc.ivera.iam.audit.client.AuditEventRecorder;
import cc.ivera.iam.auth.application.port.out.ServiceApiKeyRepository;
import cc.ivera.iam.auth.domain.model.ServiceApiKey;
import cc.ivera.iam.common.core.id.PositiveIdGenerator;
import cc.ivera.iam.common.security.access.AccessTokenSigner;
import cc.ivera.iam.common.security.access.AccessTokenSigningRequest;
import cc.ivera.iam.common.security.access.SignedAccessToken;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.Clock;
import java.time.Instant;
import java.util.Base64;
import java.util.HexFormat;
import java.util.List;
import java.util.Objects;
import java.util.Optional;

/**
 * DEF-169 Phase 1: Machine-to-Machine Service Account API Key lifecycle.
 * Stores ONLY SHA-256 hashes; raw API keys are returned strictly once upon creation.
 */
public class ManageServiceApiKeyUseCase {

    private static final SecureRandom SECURE_RANDOM = new SecureRandom();

    private final ServiceApiKeyRepository repository;
    private final PositiveIdGenerator idGenerator;
    private final Clock clock;
    private final AuditEventRecorder auditEventRecorder;
    private final AccessTokenSigner accessTokenSigner;

    public ManageServiceApiKeyUseCase(
            ServiceApiKeyRepository repository,
            PositiveIdGenerator idGenerator,
            Clock clock) {
        this(repository, idGenerator, clock, null, null);
    }

    public ManageServiceApiKeyUseCase(
            ServiceApiKeyRepository repository,
            PositiveIdGenerator idGenerator,
            Clock clock,
            AuditEventRecorder auditEventRecorder) {
        this(repository, idGenerator, clock, auditEventRecorder, null);
    }

    public ManageServiceApiKeyUseCase(
            ServiceApiKeyRepository repository,
            PositiveIdGenerator idGenerator,
            Clock clock,
            AuditEventRecorder auditEventRecorder,
            AccessTokenSigner accessTokenSigner) {
        this.repository = Objects.requireNonNull(repository);
        this.idGenerator = Objects.requireNonNull(idGenerator);
        this.clock = Objects.requireNonNull(clock);
        this.auditEventRecorder = auditEventRecorder;
        this.accessTokenSigner = accessTokenSigner;
    }

    public CreatedApiKey create(
            long tenantId,
            long actorUserId,
            String keyName,
            List<String> scopes,
            Instant expiresAt) {
        if (tenantId <= 0 || actorUserId <= 0) {
            throw new IllegalArgumentException("tenantId and actorUserId must be positive");
        }
        if (keyName == null || keyName.isBlank()) {
            throw new IllegalArgumentException("keyName is required");
        }
        Instant now = clock.instant();
        if (expiresAt != null && !expiresAt.isAfter(now)) {
            throw new IllegalArgumentException("expiresAt must be in the future");
        }

        byte[] prefixBytes = new byte[4];
        byte[] secretBytes = new byte[24];
        SECURE_RANDOM.nextBytes(prefixBytes);
        SECURE_RANDOM.nextBytes(secretBytes);
        String keyPrefix = "iam_sk_" + tenantId + "_" + HexFormat.of().formatHex(prefixBytes);
        String rawKey = keyPrefix + "_" + Base64.getUrlEncoder().withoutPadding().encodeToString(secretBytes);
        String keyHash = sha256Hex(rawKey);
        String scopesJson = formatScopesJson(scopes);

        ServiceApiKey apiKey = new ServiceApiKey(
                idGenerator.nextId(),
                tenantId,
                keyName.trim(),
                keyPrefix,
                keyHash,
                scopesJson,
                ServiceApiKey.STATUS_ACTIVE,
                expiresAt,
                null,
                actorUserId,
                null,
                null,
                0L,
                now,
                now);
        repository.insert(apiKey);
        recordAudit(tenantId, actorUserId, "SERVICE_API_KEY_CREATE", apiKey.id(),
                java.util.Map.of("keyName", apiKey.keyName(), "keyPrefix", apiKey.keyPrefix()), now);
        return new CreatedApiKey(apiKey, rawKey);
    }

    public List<ServiceApiKey> list(long tenantId) {
        return repository.listByTenant(tenantId);
    }

    public ServiceApiKey revoke(long tenantId, long keyId, long actorUserId) {
        ServiceApiKey existing = repository.findById(tenantId, keyId)
                .orElseThrow(() -> new IllegalArgumentException("API key not found: " + keyId));
        if (ServiceApiKey.STATUS_REVOKED.equals(existing.status())) {
            return existing;
        }
        Instant now = clock.instant();
        boolean revoked = repository.revoke(tenantId, keyId, actorUserId, existing.version(), now);
        if (!revoked) {
            throw new IllegalStateException("API key revoke version conflict");
        }
        recordAudit(tenantId, actorUserId, "SERVICE_API_KEY_REVOKE", keyId,
                java.util.Map.of("keyPrefix", existing.keyPrefix()), now);
        return new ServiceApiKey(
                existing.id(), existing.tenantId(), existing.keyName(), existing.keyPrefix(),
                existing.keyHash(), existing.scopesJson(), ServiceApiKey.STATUS_REVOKED,
                existing.expiresAt(), existing.lastUsedAt(), existing.createdBy(),
                actorUserId, now, existing.version() + 1, existing.createdAt(), now);
    }

    public Optional<ServiceApiKey> authenticate(long tenantId, String rawApiKey) {
        if (tenantId <= 0 || rawApiKey == null || rawApiKey.isBlank()) {
            return Optional.empty();
        }
        Instant now = clock.instant();
        String hash = sha256Hex(rawApiKey.trim());
        Optional<ServiceApiKey> matched = repository.findByHash(tenantId, hash)
                .filter(key -> key.isActiveAt(now));
        matched.ifPresent(key -> repository.touchLastUsed(tenantId, key.id(), now));
        return matched;
    }

    /**
     * DEF-186: Authenticates an {@code iam_sk_<tenantId>_...} Service Account API key and mints a
     * short-lived ES256 access token verifiable by {@code iam-gateway}.
     */
    public ExchangedApiKeyToken exchangeForToken(Long explicitTenantId, String rawApiKey) {
        if (rawApiKey == null || rawApiKey.isBlank()) {
            throw new SecurityException("IAM_API_KEY_INVALID: API key is required");
        }
        long tenantId = resolveTenantIdFromApiKey(explicitTenantId, rawApiKey.trim());
        ServiceApiKey matched = authenticate(tenantId, rawApiKey.trim())
                .orElseThrow(() -> new SecurityException("IAM_API_KEY_INVALID: API key is invalid, revoked, or expired"));
        if (accessTokenSigner == null) {
            throw new IllegalStateException("AccessTokenSigner is not configured");
        }
        Instant now = clock.instant();
        SignedAccessToken signed = accessTokenSigner.sign(new AccessTokenSigningRequest(
                tenantId, matched.createdBy() > 0 ? matched.createdBy() : matched.id(), idGenerator.nextId(), 1L, 1L));
        recordAudit(tenantId, matched.createdBy() > 0 ? matched.createdBy() : 1L,
                "SERVICE_API_KEY_AUTH", matched.id(),
                java.util.Map.of("keyPrefix", matched.keyPrefix(), "actorType", "SERVICE_ACCOUNT"), now);
        return new ExchangedApiKeyToken(
                signed.compact(),
                "Bearer",
                signed.expiresInSeconds(),
                tenantId,
                matched.id(),
                matched.scopesJson());
    }

    public static long resolveTenantIdFromApiKey(Long explicitTenantId, String rawApiKey) {
        if (rawApiKey.startsWith("iam_sk_")) {
            String rest = rawApiKey.substring("iam_sk_".length());
            int sep = rest.indexOf('_');
            if (sep > 0) {
                try {
                    long parsed = Long.parseLong(rest.substring(0, sep));
                    if (parsed > 0) {
                        if (explicitTenantId != null && explicitTenantId > 0 && explicitTenantId != parsed) {
                            throw new SecurityException("IAM_API_KEY_INVALID: tenant mismatch");
                        }
                        return parsed;
                    }
                } catch (NumberFormatException ignored) {
                    // legacy key format without embedded tenantId
                }
            }
        }
        if (explicitTenantId != null && explicitTenantId > 0) {
            return explicitTenantId;
        }
        throw new SecurityException("IAM_API_KEY_INVALID: unable to resolve tenantId from API key");
    }

    public record ExchangedApiKeyToken(
            String accessToken,
            String tokenType,
            long expiresIn,
            long tenantId,
            long keyId,
            String scopesJson) {
    }

    private void recordAudit(long tenantId, long actorId, String action, long resourceId,
                             java.util.Map<String, Object> detail, Instant now) {
        if (auditEventRecorder == null) {
            return;
        }
        auditEventRecorder.record(new AuditEvent(
                tenantId, actorId > 0 ? actorId : 1L, action, "SERVICE_API_KEY", resourceId, detail, null, now));
    }

    public static String sha256Hex(String raw) {
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            return HexFormat.of().formatHex(md.digest(raw.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 unavailable", e);
        }
    }

    private static String formatScopesJson(List<String> scopes) {
        if (scopes == null || scopes.isEmpty()) {
            return "[]";
        }
        StringBuilder sb = new StringBuilder("[");
        boolean first = true;
        for (String scope : scopes) {
            if (scope == null || scope.isBlank()) continue;
            if (!first) sb.append(',');
            first = false;
            sb.append('"').append(scope.trim().replace("\\", "\\\\").replace("\"", "\\\"")).append('"');
        }
        sb.append(']');
        return sb.toString();
    }

    public record CreatedApiKey(ServiceApiKey apiKey, String plaintextKey) {
    }
}
