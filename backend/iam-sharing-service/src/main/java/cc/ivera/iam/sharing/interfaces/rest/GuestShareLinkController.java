package cc.ivera.iam.sharing.interfaces.rest;

import cc.ivera.iam.common.web.ApiResponse;
import cc.ivera.iam.observability.trace.TraceContextConstants;
import cc.ivera.iam.security.delegation.TrustedContextViolationException;
import cc.ivera.iam.security.delegation.TrustedRequestContextResolver;
import cc.ivera.iam.security.permission.RequirePermission;
import cc.ivera.iam.sharing.application.service.ManageGuestShareLinkUseCase;
import cc.ivera.iam.sharing.domain.model.GuestShareLink;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Positive;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.Instant;
import java.util.List;
import java.util.Objects;

/**
 * Controlled external guest share link management & public verification endpoints (DEF-177 ②).
 */
@RestController
@ConditionalOnProperty(prefix = "iam.sharing", name = "enabled", havingValue = "true")
public class GuestShareLinkController {

    private final ManageGuestShareLinkUseCase useCase;

    public GuestShareLinkController(ManageGuestShareLinkUseCase useCase) {
        this.useCase = Objects.requireNonNull(useCase);
    }

    @PostMapping("/api/v1/shares/guest-links")
    @RequirePermission(resource = "share", operation = "create")
    public ResponseEntity<ApiResponse<CreatedGuestShareLinkResponse>> create(
            @RequestHeader(value = "X-Tenant-Id", required = false) Long headerTenantId,
            @RequestHeader(value = "X-User-Id", required = false) Long headerUserId,
            @Valid @RequestBody CreateGuestShareLinkRequest request,
            HttpServletRequest httpRequest) {
        long tenantId = TrustedRequestContextResolver.resolveTenantId(httpRequest, headerTenantId);
        long actorId = TrustedRequestContextResolver.resolveSubjectId(httpRequest, headerUserId);
        ManageGuestShareLinkUseCase.IssuedGuestShareLink issued = useCase.create(
                tenantId,
                actorId,
                request.resourceType(),
                request.resourceId(),
                request.resourceName(),
                request.passcode(),
                request.maxAccessCount(),
                request.watermarkEnforced(),
                request.expiresAt());
        return ResponseEntity.status(HttpStatus.CREATED).body(ApiResponse.created(
                new CreatedGuestShareLinkResponse(
                        GuestShareLinkResponse.from(issued.link()),
                        issued.shareToken()),
                TraceContextConstants.currentTraceId()));
    }

    @GetMapping("/api/v1/shares/guest-links")
    @RequirePermission(resource = "share", operation = "read")
    public ResponseEntity<ApiResponse<List<GuestShareLinkResponse>>> list(
            @RequestHeader(value = "X-Tenant-Id", required = false) Long headerTenantId,
            @RequestParam(value = "limit", required = false, defaultValue = "100") Integer limit,
            HttpServletRequest httpRequest) {
        long tenantId = TrustedRequestContextResolver.resolveTenantId(httpRequest, headerTenantId);
        List<GuestShareLinkResponse> items = useCase.list(tenantId, limit).stream()
                .map(GuestShareLinkResponse::from)
                .toList();
        return ResponseEntity.ok(ApiResponse.ok(items, TraceContextConstants.currentTraceId()));
    }

    @PostMapping("/api/v1/shares/guest-links/{linkId}/revoke")
    @RequirePermission(resource = "share", operation = "revoke")
    public ResponseEntity<ApiResponse<RevokeGuestShareResponse>> revoke(
            @RequestHeader(value = "X-Tenant-Id", required = false) Long headerTenantId,
            @RequestHeader(value = "X-User-Id", required = false) Long headerUserId,
            @PathVariable long linkId,
            HttpServletRequest httpRequest) {
        long tenantId = TrustedRequestContextResolver.resolveTenantId(httpRequest, headerTenantId);
        long actorId = TrustedRequestContextResolver.resolveSubjectId(httpRequest, headerUserId);
        boolean revoked = useCase.revoke(tenantId, actorId, linkId);
        return ResponseEntity.ok(ApiResponse.ok(
                new RevokeGuestShareResponse(String.valueOf(linkId), revoked),
                TraceContextConstants.currentTraceId()));
    }

    /**
     * Public rate-limited verification endpoint for external guests (excluded from delegation).
     * Token embeds tenantId for shard routing while full SHA-256 hash + optional passcode verify authenticity.
     */
    @PostMapping("/api/v1/public/guest-shares/verify")
    public ResponseEntity<ApiResponse<VerifiedGuestAccessResponse>> verifyPublic(
            @Valid @RequestBody VerifyGuestShareRequest request) {
        ManageGuestShareLinkUseCase.VerifiedGuestAccess verified =
                useCase.verifyAndConsume(request.token(), request.passcode());
        return ResponseEntity.ok(ApiResponse.ok(
                new VerifiedGuestAccessResponse(
                        String.valueOf(verified.linkId()),
                        String.valueOf(verified.tenantId()),
                        verified.resourceType(),
                        String.valueOf(verified.resourceId()),
                        verified.resourceName(),
                        verified.watermarkEnforced(),
                        verified.remainingAccessCount(),
                        verified.expiresAt()),
                TraceContextConstants.currentTraceId()));
    }

    @ExceptionHandler(ManageGuestShareLinkUseCase.GuestShareAccessException.class)
    public ResponseEntity<ApiResponse<Void>> handleAccessError(
            ManageGuestShareLinkUseCase.GuestShareAccessException ex) {
        return ResponseEntity.status(HttpStatus.FORBIDDEN)
                .body(ApiResponse.error(ex.errorCode(), ex.getMessage(), TraceContextConstants.currentTraceId()));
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

    public record CreateGuestShareLinkRequest(
            @NotBlank String resourceType,
            @Positive long resourceId,
            String resourceName,
            String passcode,
            Integer maxAccessCount,
            Boolean watermarkEnforced,
            Instant expiresAt) {
    }

    public record VerifyGuestShareRequest(
            @NotBlank String token,
            String passcode) {
    }

    public record RevokeGuestShareResponse(String linkId, boolean revoked) {
    }

    public record CreatedGuestShareLinkResponse(
            GuestShareLinkResponse link,
            String shareToken) {
    }

    public record GuestShareLinkResponse(
            String id,
            String tenantId,
            String resourceType,
            String resourceId,
            String resourceName,
            String createdBy,
            boolean passcodeRequired,
            int maxAccessCount,
            int accessCount,
            boolean watermarkEnforced,
            String status,
            Instant expiresAt,
            Instant revokedAt,
            Instant createdAt) {

        static GuestShareLinkResponse from(GuestShareLink link) {
            return new GuestShareLinkResponse(
                    String.valueOf(link.id()),
                    String.valueOf(link.tenantId()),
                    link.resourceType(),
                    String.valueOf(link.resourceId()),
                    link.resourceName(),
                    String.valueOf(link.createdBy()),
                    link.requiresPasscode(),
                    link.maxAccessCount(),
                    link.accessCount(),
                    link.watermarkEnforced(),
                    link.status(),
                    link.expiresAt(),
                    link.revokedAt(),
                    link.createdAt());
        }
    }

    public record VerifiedGuestAccessResponse(
            String linkId,
            String tenantId,
            String resourceType,
            String resourceId,
            String resourceName,
            boolean watermarkEnforced,
            int remainingAccessCount,
            Instant expiresAt) {
    }
}
