package cc.ivera.iam.auth.interfaces.http;

import cc.ivera.iam.auth.application.service.ManageOidcAndFederationUseCase;
import cc.ivera.iam.auth.application.service.ManageServiceApiKeyUseCase;
import cc.ivera.iam.auth.domain.model.IdentityProviderConfig;
import cc.ivera.iam.auth.domain.model.OidcClient;
import cc.ivera.iam.common.web.ApiResponse;
import cc.ivera.iam.observability.trace.TraceContextConstants;
import cc.ivera.iam.security.delegation.TrustedContextViolationException;
import cc.ivera.iam.security.delegation.TrustedRequestContextResolver;
import cc.ivera.iam.security.permission.RequirePermission;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RestController;

import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * OIDC Provider (Authorization Code + PKCE S256), External IdP Federation, and SCIM 2.0
 * ServiceProviderConfig endpoints (DEF-169 Phase 2).
 */
@RestController
@ConditionalOnProperty(prefix = "iam.auth.http", name = "enabled", havingValue = "true")
public class OidcFederationController {

    private final ManageOidcAndFederationUseCase useCase;
    private final ManageServiceApiKeyUseCase apiKeyUseCase;

    public OidcFederationController(ManageOidcAndFederationUseCase useCase) {
        this(useCase, (ManageServiceApiKeyUseCase) null);
    }

    @org.springframework.beans.factory.annotation.Autowired
    public OidcFederationController(
            ManageOidcAndFederationUseCase useCase,
            org.springframework.beans.factory.ObjectProvider<ManageServiceApiKeyUseCase> apiKeyUseCaseProvider) {
        this(useCase, apiKeyUseCaseProvider == null ? null : apiKeyUseCaseProvider.getIfAvailable());
    }

    public OidcFederationController(
            ManageOidcAndFederationUseCase useCase,
            ManageServiceApiKeyUseCase apiKeyUseCase) {
        this.useCase = Objects.requireNonNull(useCase);
        this.apiKeyUseCase = apiKeyUseCase;
    }

    @GetMapping("/admin/v1/auth/oidc/clients")
    @RequirePermission(resource = "oidc-client", operation = "read")
    public ResponseEntity<ApiResponse<List<OidcClientResponse>>> listClients(
            @RequestHeader(value = "X-Tenant-Id", required = false) Long headerTenantId,
            HttpServletRequest httpRequest) {
        long tenantId = TrustedRequestContextResolver.resolveTenantId(httpRequest, headerTenantId);
        List<OidcClientResponse> items = useCase.listClients(tenantId).stream()
                .map(OidcClientResponse::from)
                .toList();
        return ResponseEntity.ok(ApiResponse.ok(items, TraceContextConstants.currentTraceId()));
    }

    @PostMapping("/admin/v1/auth/oidc/clients")
    @RequirePermission(resource = "oidc-client", operation = "manage")
    public ResponseEntity<ApiResponse<RegisteredOidcClientResponse>> registerClient(
            @RequestHeader(value = "X-Tenant-Id", required = false) Long headerTenantId,
            @RequestHeader(value = "X-User-Id", required = false) Long headerUserId,
            @Valid @RequestBody RegisterOidcClientRequest request,
            HttpServletRequest httpRequest) {
        long tenantId = TrustedRequestContextResolver.resolveTenantId(httpRequest, headerTenantId);
        long actorId = TrustedRequestContextResolver.resolveSubjectId(httpRequest, headerUserId);
        ManageOidcAndFederationUseCase.RegisteredOidcClient registered = useCase.registerClient(
                tenantId,
                request.clientId(),
                request.clientName(),
                Boolean.TRUE.equals(request.confidential()),
                request.redirectUris(),
                request.grantTypes(),
                request.scopes(),
                request.pkceRequired() == null || request.pkceRequired(),
                actorId);
        return ResponseEntity.status(HttpStatus.CREATED).body(ApiResponse.created(
                new RegisteredOidcClientResponse(
                        OidcClientResponse.from(registered.client()),
                        registered.plaintextSecret()),
                TraceContextConstants.currentTraceId()));
    }

    @PostMapping("/admin/v1/auth/oidc/clients/{clientId}/disable")
    @RequirePermission(resource = "oidc-client", operation = "manage")
    public ResponseEntity<ApiResponse<DisableResultResponse>> disableClient(
            @RequestHeader(value = "X-Tenant-Id", required = false) Long headerTenantId,
            @PathVariable String clientId,
            HttpServletRequest httpRequest) {
        long tenantId = TrustedRequestContextResolver.resolveTenantId(httpRequest, headerTenantId);
        boolean disabled = useCase.disableClient(tenantId, clientId);
        return ResponseEntity.ok(ApiResponse.ok(
                new DisableResultResponse(clientId, disabled),
                TraceContextConstants.currentTraceId()));
    }

    @PostMapping("/api/v1/oauth2/authorize")
    public ResponseEntity<ApiResponse<AuthorizeResponse>> authorize(
            @RequestHeader(value = "X-Tenant-Id", required = false) Long headerTenantId,
            @RequestHeader(value = "X-User-Id", required = false) Long headerUserId,
            @Valid @RequestBody AuthorizeRequest request,
            HttpServletRequest httpRequest) {
        long tenantId = TrustedRequestContextResolver.resolveTenantId(httpRequest, headerTenantId);
        long userId = TrustedRequestContextResolver.resolveSubjectId(httpRequest, headerUserId);
        ManageOidcAndFederationUseCase.IssuedAuthorizationCode issued = useCase.issueAuthorizationCode(
                tenantId,
                userId,
                request.clientId(),
                request.redirectUri(),
                request.scope(),
                request.codeChallenge(),
                request.codeChallengeMethod());
        return ResponseEntity.ok(ApiResponse.ok(
                new AuthorizeResponse(issued.code(), issued.redirectUri(), issued.expiresAt()),
                TraceContextConstants.currentTraceId()));
    }

    @PostMapping("/api/v1/oauth2/token")
    public ResponseEntity<ApiResponse<TokenExchangeResponse>> exchangeToken(
            @Valid @RequestBody TokenExchangeRequest request) {
        ManageOidcAndFederationUseCase.VerifiedTokenExchange verified = useCase.exchangeAuthorizationCode(
                request.clientId(),
                request.clientSecret(),
                request.code(),
                request.redirectUri(),
                request.codeVerifier());
        return ResponseEntity.ok(ApiResponse.ok(
                new TokenExchangeResponse(
                        String.valueOf(verified.tenantId()),
                        String.valueOf(verified.subjectUserId()),
                        verified.clientId(),
                        verified.scope(),
                        verified.tokenType(),
                        verified.expiresInSeconds(),
                        verified.issuedAt(),
                        verified.accessToken(),
                        verified.idToken()),
                TraceContextConstants.currentTraceId()));
    }

    @GetMapping("/admin/v1/auth/identity-providers")
    @RequirePermission(resource = "idp", operation = "read")
    public ResponseEntity<ApiResponse<List<IdentityProviderResponse>>> listIdentityProviders(
            @RequestHeader(value = "X-Tenant-Id", required = false) Long headerTenantId,
            HttpServletRequest httpRequest) {
        long tenantId = TrustedRequestContextResolver.resolveTenantId(httpRequest, headerTenantId);
        List<IdentityProviderResponse> items = useCase.listIdentityProviders(tenantId).stream()
                .map(IdentityProviderResponse::from)
                .toList();
        return ResponseEntity.ok(ApiResponse.ok(items, TraceContextConstants.currentTraceId()));
    }

    @PutMapping("/admin/v1/auth/identity-providers/{providerCode}")
    @RequirePermission(resource = "idp", operation = "manage")
    public ResponseEntity<ApiResponse<IdentityProviderResponse>> upsertIdentityProvider(
            @RequestHeader(value = "X-Tenant-Id", required = false) Long headerTenantId,
            @RequestHeader(value = "X-User-Id", required = false) Long headerUserId,
            @PathVariable String providerCode,
            @Valid @RequestBody UpsertIdentityProviderRequest request,
            HttpServletRequest httpRequest) {
        long tenantId = TrustedRequestContextResolver.resolveTenantId(httpRequest, headerTenantId);
        long actorId = TrustedRequestContextResolver.resolveSubjectId(httpRequest, headerUserId);
        IdentityProviderConfig saved = useCase.upsertIdentityProvider(
                tenantId,
                providerCode,
                request.providerType(),
                request.displayName(),
                request.issuerUrl(),
                request.clientId(),
                request.clientSecretRef(),
                request.metadataUrl(),
                request.enabled(),
                Boolean.TRUE.equals(request.autoProvisionScim()),
                actorId);
        return ResponseEntity.ok(ApiResponse.ok(
                IdentityProviderResponse.from(saved),
                TraceContextConstants.currentTraceId()));
    }

    @PostMapping("/admin/v1/auth/identity-providers/{providerCode}/disable")
    @RequirePermission(resource = "idp", operation = "manage")
    public ResponseEntity<ApiResponse<DisableResultResponse>> disableIdentityProvider(
            @RequestHeader(value = "X-Tenant-Id", required = false) Long headerTenantId,
            @PathVariable String providerCode,
            HttpServletRequest httpRequest) {
        long tenantId = TrustedRequestContextResolver.resolveTenantId(httpRequest, headerTenantId);
        boolean disabled = useCase.disableIdentityProvider(tenantId, providerCode);
        return ResponseEntity.ok(ApiResponse.ok(
                new DisableResultResponse(providerCode, disabled),
                TraceContextConstants.currentTraceId()));
    }

    /**
     * RFC 7643 SCIM 2.0 ServiceProviderConfig discovery document (DEF-169 Phase 2).
     */
    /** DEF-186: Public rate-limited Service Account API Key to ES256 JWT exchange endpoint. */
    @PostMapping("/api/v1/auth/api-keys/exchange")
    public ResponseEntity<ApiResponse<ApiKeyExchangeResponse>> exchangeApiKey(
            @Valid @RequestBody ApiKeyExchangeRequest request) {
        if (apiKeyUseCase == null) {
            return ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE)
                    .body(ApiResponse.error("IAM_API_KEY_EXCHANGE_UNAVAILABLE", TraceContextConstants.currentTraceId()));
        }
        try {
            var token = apiKeyUseCase.exchangeForToken(request.tenantId(), request.apiKey());
            return ResponseEntity.ok(ApiResponse.ok(
                    new ApiKeyExchangeResponse(
                            token.accessToken(),
                            token.tokenType(),
                            token.expiresIn(),
                            String.valueOf(token.tenantId()),
                            String.valueOf(token.keyId()),
                            token.scopesJson()),
                    TraceContextConstants.currentTraceId()));
        } catch (SecurityException ex) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED)
                    .body(ApiResponse.error("IAM_API_KEY_INVALID", TraceContextConstants.currentTraceId()));
        }
    }

    /** DEF-191: Public discovery of enabled external Identity Providers for SSO login initiation. */
    @GetMapping("/api/v1/auth/federation/providers")
    public ResponseEntity<ApiResponse<List<PublicIdpSummary>>> listPublicIdentityProviders(
            @org.springframework.web.bind.annotation.RequestParam long tenantId) {
        if (tenantId <= 0) {
            throw new IllegalArgumentException("tenantId must be positive");
        }
        List<PublicIdpSummary> enabled = useCase.listIdentityProviders(tenantId).stream()
                .filter(IdentityProviderConfig::enabled)
                .map(p -> new PublicIdpSummary(
                        p.providerCode(),
                        p.providerType(),
                        p.displayName(),
                        p.issuerUrl(),
                        p.clientId()))
                .toList();
        return ResponseEntity.ok(ApiResponse.ok(enabled, TraceContextConstants.currentTraceId()));
    }

    @GetMapping("/scim/v2/ServiceProviderConfig")
    public ResponseEntity<Map<String, Object>> scimServiceProviderConfig() {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("schemas", List.of("urn:ietf:params:scim:schemas:core:2.0:ServiceProviderConfig"));
        body.put("patch", Map.of("supported", false));
        body.put("bulk", Map.of("supported", false, "maxOperations", 0, "maxPayloadSize", 0));
        body.put("filter", Map.of("supported", true, "maxResults", 200));
        body.put("changePassword", Map.of("supported", false));
        body.put("sort", Map.of("supported", false));
        body.put("etag", Map.of("supported", false));
        body.put("authenticationSchemes", List.of(Map.of(
                "type", "oauthbearertoken",
                "name", "OAuth Bearer Token",
                "description", "Authentication scheme using the OAuth Bearer Token Standard")));
        return ResponseEntity.ok(body);
    }

    @ExceptionHandler(ManageOidcAndFederationUseCase.OidcProtocolException.class)
    public ResponseEntity<ApiResponse<Void>> handleOidcError(
            ManageOidcAndFederationUseCase.OidcProtocolException ex) {
        return ResponseEntity.status(HttpStatus.BAD_REQUEST)
                .body(ApiResponse.error("IAM_OIDC_" + ex.oauthError().toUpperCase(),
                        ex.getMessage(), TraceContextConstants.currentTraceId()));
    }

    @ExceptionHandler(TrustedContextViolationException.class)
    public ResponseEntity<ApiResponse<Void>> handleTrustedContextViolation(TrustedContextViolationException ex) {
        return ResponseEntity.status(HttpStatus.FORBIDDEN)
                .body(ApiResponse.error(ex.errorCode(), ex.getMessage(), TraceContextConstants.currentTraceId()));
    }

    @ExceptionHandler(IllegalArgumentException.class)
    public ResponseEntity<ApiResponse<Void>> handleIllegalArgument(IllegalArgumentException ex) {
        return ResponseEntity.badRequest()
                .body(ApiResponse.error("IAM_INVALID_REQUEST", ex.getMessage(), TraceContextConstants.currentTraceId()));
    }

    public record RegisterOidcClientRequest(
            @NotBlank String clientId,
            @NotBlank String clientName,
            Boolean confidential,
            @NotEmpty List<String> redirectUris,
            List<String> grantTypes,
            List<String> scopes,
            Boolean pkceRequired) {
    }

    public record AuthorizeRequest(
            @NotBlank String clientId,
            @NotBlank String redirectUri,
            String scope,
            String codeChallenge,
            String codeChallengeMethod) {
    }

    public record TokenExchangeRequest(
            @NotBlank String clientId,
            String clientSecret,
            @NotBlank String code,
            @NotBlank String redirectUri,
            String codeVerifier) {
    }

    public record UpsertIdentityProviderRequest(
            @NotBlank String providerType,
            @NotBlank String displayName,
            String issuerUrl,
            String clientId,
            String clientSecretRef,
            String metadataUrl,
            boolean enabled,
            Boolean autoProvisionScim) {
    }

    public record ApiKeyExchangeRequest(
            Long tenantId,
            @NotBlank String apiKey) {
    }

    public record ApiKeyExchangeResponse(
            String accessToken,
            String tokenType,
            long expiresIn,
            String tenantId,
            String keyId,
            String scopesJson) {
    }

    public record PublicIdpSummary(
            String providerCode,
            String providerType,
            String displayName,
            String issuerUrl,
            String clientId) {
    }

    public record DisableResultResponse(String code, boolean disabled) {
    }

    public record AuthorizeResponse(String code, String redirectUri, Instant expiresAt) {
    }

    public record TokenExchangeResponse(
            String tenantId,
            String sub,
            String clientId,
            String scope,
            String tokenType,
            long expiresIn,
            Instant issuedAt,
            String accessToken,
            String idToken) {
    }

    public record OidcClientResponse(
            String id,
            String tenantId,
            String clientId,
            String clientName,
            boolean confidential,
            List<String> redirectUris,
            List<String> grantTypes,
            List<String> scopes,
            boolean pkceRequired,
            String status,
            Instant createdAt) {

        static OidcClientResponse from(OidcClient c) {
            return new OidcClientResponse(
                    String.valueOf(c.id()),
                    String.valueOf(c.tenantId()),
                    c.clientId(),
                    c.clientName(),
                    c.isConfidential(),
                    c.redirectUris(),
                    c.grantTypes(),
                    c.scopes(),
                    c.pkceRequired(),
                    c.status(),
                    c.createdAt());
        }
    }

    public record RegisteredOidcClientResponse(
            OidcClientResponse client,
            String clientSecret) {
    }

    public record IdentityProviderResponse(
            String id,
            String tenantId,
            String providerCode,
            String providerType,
            String displayName,
            String issuerUrl,
            String clientId,
            String clientSecretRef,
            String metadataUrl,
            boolean enabled,
            boolean autoProvisionScim,
            Instant updatedAt) {

        static IdentityProviderResponse from(IdentityProviderConfig p) {
            return new IdentityProviderResponse(
                    String.valueOf(p.id()),
                    String.valueOf(p.tenantId()),
                    p.providerCode(),
                    p.providerType(),
                    p.displayName(),
                    p.issuerUrl(),
                    p.clientId(),
                    p.clientSecretRef(),
                    p.metadataUrl(),
                    p.enabled(),
                    p.autoProvisionScim(),
                    p.updatedAt());
        }
    }
}
