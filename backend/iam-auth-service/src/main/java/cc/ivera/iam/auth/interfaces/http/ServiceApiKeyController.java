package cc.ivera.iam.auth.interfaces.http;

import cc.ivera.iam.auth.application.service.ManageServiceApiKeyUseCase;
import cc.ivera.iam.auth.domain.model.ServiceApiKey;
import cc.ivera.iam.common.web.ApiResponse;
import cc.ivera.iam.common.web.json.NumericLong;
import cc.ivera.iam.security.delegation.TrustedRequestContextResolver;
import cc.ivera.iam.security.permission.RequirePermission;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.time.Instant;
import java.util.List;
import java.util.Objects;
import java.util.UUID;

/**
 * DEF-169 Phase 1: Machine-to-Machine Service Account API Key management endpoints.
 */
@RestController
@RequestMapping("/admin/v1/auth/api-keys")
@ConditionalOnProperty(prefix = "iam.auth.http", name = "enabled", havingValue = "true")
public class ServiceApiKeyController {

    private final ManageServiceApiKeyUseCase apiKeyUseCase;

    public ServiceApiKeyController(ManageServiceApiKeyUseCase apiKeyUseCase) {
        this.apiKeyUseCase = Objects.requireNonNull(apiKeyUseCase);
    }

    @GetMapping
    @RequirePermission(resource = "api-key", operation = "read")
    public ResponseEntity<ApiResponse<List<ApiKeyDto>>> list(
            @RequestHeader(value = "X-Tenant-Id", required = false) Long headerTenantId,
            HttpServletRequest request) {
        long tenantId = TrustedRequestContextResolver.resolveTenantId(request, headerTenantId);
        List<ApiKeyDto> list = apiKeyUseCase.list(tenantId).stream()
                .map(ApiKeyDto::from)
                .toList();
        return ResponseEntity.ok(ApiResponse.ok(list, UUID.randomUUID().toString()));
    }

    @PostMapping
    @RequirePermission(resource = "api-key", operation = "create")
    public ResponseEntity<ApiResponse<CreatedApiKeyDto>> create(
            @RequestHeader(value = "X-Tenant-Id", required = false) Long headerTenantId,
            @RequestHeader(value = "X-User-Id", required = false) Long headerUserId,
            @Valid @RequestBody CreateApiKeyRequest body,
            HttpServletRequest request) {
        long tenantId = TrustedRequestContextResolver.resolveTenantId(request, headerTenantId);
        long actorId = TrustedRequestContextResolver.resolveSubjectId(request, headerUserId);
        var created = apiKeyUseCase.create(tenantId, actorId, body.keyName(), body.scopes(), body.expiresAt());
        return ResponseEntity.status(HttpStatus.CREATED).body(ApiResponse.ok(
                new CreatedApiKeyDto(ApiKeyDto.from(created.apiKey()), created.plaintextKey()),
                UUID.randomUUID().toString()));
    }

    @PostMapping("/{keyId}/revoke")
    @RequirePermission(resource = "api-key", operation = "revoke")
    public ResponseEntity<ApiResponse<ApiKeyDto>> revoke(
            @PathVariable long keyId,
            @RequestHeader(value = "X-Tenant-Id", required = false) Long headerTenantId,
            @RequestHeader(value = "X-User-Id", required = false) Long headerUserId,
            HttpServletRequest request) {
        long tenantId = TrustedRequestContextResolver.resolveTenantId(request, headerTenantId);
        long actorId = TrustedRequestContextResolver.resolveSubjectId(request, headerUserId);
        var revoked = apiKeyUseCase.revoke(tenantId, keyId, actorId);
        return ResponseEntity.ok(ApiResponse.ok(ApiKeyDto.from(revoked), UUID.randomUUID().toString()));
    }

    public record CreateApiKeyRequest(
            @NotBlank @Size(max = 128) String keyName,
            List<String> scopes,
            Instant expiresAt) {
    }

    public record ApiKeyDto(
            String id,
            String tenantId,
            String keyName,
            String keyPrefix,
            String scopesJson,
            String status,
            Instant expiresAt,
            Instant lastUsedAt,
            String createdBy,
            String revokedBy,
            Instant revokedAt,
            @NumericLong long version,
            Instant createdAt) {
        static ApiKeyDto from(ServiceApiKey k) {
            return new ApiKeyDto(
                    String.valueOf(k.id()),
                    String.valueOf(k.tenantId()),
                    k.keyName(),
                    k.keyPrefix(),
                    k.scopesJson(),
                    k.status(),
                    k.expiresAt(),
                    k.lastUsedAt(),
                    String.valueOf(k.createdBy()),
                    k.revokedBy() == null ? null : String.valueOf(k.revokedBy()),
                    k.revokedAt(),
                    k.version(),
                    k.createdAt());
        }
    }

    public record CreatedApiKeyDto(ApiKeyDto apiKey, String plaintextKey) {
    }
}
