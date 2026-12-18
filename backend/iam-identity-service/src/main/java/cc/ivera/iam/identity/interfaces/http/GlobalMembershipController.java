package cc.ivera.iam.identity.interfaces.http;

import cc.ivera.iam.common.web.ApiResponse;
import cc.ivera.iam.identity.application.port.out.UserRepository;
import cc.ivera.iam.identity.application.service.ManageGlobalMembershipUseCase;
import cc.ivera.iam.identity.domain.model.OffboardingHandoverTask;
import cc.ivera.iam.identity.domain.model.UserTenantMembership;
import cc.ivera.iam.security.delegation.TrustedContextViolationException;
import cc.ivera.iam.security.delegation.TrustedRequestContextResolver;
import cc.ivera.iam.security.permission.RequirePermission;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RestController;

import java.time.Instant;
import java.util.List;
import java.util.Objects;
import java.util.UUID;

/**
 * Global natural person cross-tenant memberships and cross-service JML offboarding handover
 * checklist endpoints (DEF-173 ①).
 */
@RestController
@ConditionalOnProperty(prefix = "iam.identity", name = "enabled", havingValue = "true")
public class GlobalMembershipController {

    private final ManageGlobalMembershipUseCase useCase;
    private final UserRepository userRepository;

    public GlobalMembershipController(ManageGlobalMembershipUseCase useCase) {
        this(useCase, null);
    }

    @org.springframework.beans.factory.annotation.Autowired
    public GlobalMembershipController(
            ManageGlobalMembershipUseCase useCase,
            org.springframework.beans.factory.ObjectProvider<UserRepository> userRepositoryProvider) {
        this.useCase = Objects.requireNonNull(useCase);
        this.userRepository = userRepositoryProvider == null ? null : userRepositoryProvider.getIfAvailable();
    }

    @GetMapping("/api/v1/memberships/me")
    public ResponseEntity<ApiResponse<List<MembershipResponse>>> myMemberships(
            @RequestHeader(value = "X-Tenant-Id", required = false) Long headerTenantId,
            @RequestHeader(value = "X-User-Id", required = false) Long headerUserId,
            HttpServletRequest httpRequest) {
        long tenantId = TrustedRequestContextResolver.resolveTenantId(httpRequest, headerTenantId);
        long userId = TrustedRequestContextResolver.resolveSubjectId(httpRequest, headerUserId);
        List<MembershipResponse> items = useCase.listMyMemberships(tenantId, userId).stream()
                .map(MembershipResponse::from)
                .toList();
        return ResponseEntity.ok(ApiResponse.ok(items, UUID.randomUUID().toString()));
    }

    /** DEF-194: Validate active cross-tenant membership for workspace switch authorization. */
    @PostMapping("/api/v1/memberships/switch-tenant")
    public ResponseEntity<ApiResponse<MembershipResponse>> validateSwitchTenant(
            @RequestHeader(value = "X-Tenant-Id", required = false) Long headerTenantId,
            @RequestHeader(value = "X-User-Id", required = false) Long headerUserId,
            @Valid @RequestBody SwitchTenantRequest request,
            HttpServletRequest httpRequest) {
        long tenantId = TrustedRequestContextResolver.resolveTenantId(httpRequest, headerTenantId);
        long userId = TrustedRequestContextResolver.resolveSubjectId(httpRequest, headerUserId);
        UserTenantMembership target = useCase.listMyMemberships(tenantId, userId).stream()
                .filter(m -> m.tenantId() == request.targetTenantId() && "ACTIVE".equals(m.status()))
                .findFirst()
                .orElseThrow(() -> new SecurityException("IAM_TENANT_MEMBERSHIP_NOT_FOUND"));
        return ResponseEntity.ok(ApiResponse.ok(MembershipResponse.from(target), UUID.randomUUID().toString()));
    }

    @PostMapping("/admin/v1/users/{userId}/global-membership")
    @RequirePermission(resource = "user", operation = "update")
    public ResponseEntity<ApiResponse<MembershipResponse>> linkGlobalPerson(
            @RequestHeader(value = "X-Tenant-Id", required = false) Long headerTenantId,
            @RequestHeader(value = "X-User-Id", required = false) Long headerUserId,
            @PathVariable long userId,
            @Valid @RequestBody LinkGlobalPersonRequest request,
            HttpServletRequest httpRequest) {
        long tenantId = TrustedRequestContextResolver.resolveTenantId(httpRequest, headerTenantId);
        long actorId = TrustedRequestContextResolver.resolveSubjectId(httpRequest, headerUserId);
        boolean isPlatformAdmin = userRepository != null && userRepository.isPlatformAdmin(tenantId, actorId);
        UserTenantMembership membership = useCase.linkUserToGlobalPerson(
                tenantId,
                userId,
                request.fullName(),
                request.primaryEmail(),
                request.primaryPhone(),
                request.membershipRole(),
                Boolean.TRUE.equals(request.isDefault()),
                actorId,
                isPlatformAdmin);
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(ApiResponse.ok(MembershipResponse.from(membership), UUID.randomUUID().toString()));
    }

    @PostMapping("/admin/v1/users/{userId}/offboarding-handover")
    @RequirePermission(resource = "user", operation = "disable")
    public ResponseEntity<ApiResponse<List<HandoverTaskResponse>>> initiateHandover(
            @RequestHeader(value = "X-Tenant-Id", required = false) Long headerTenantId,
            @RequestHeader(value = "X-User-Id", required = false) Long headerUserId,
            @PathVariable long userId,
            @RequestBody(required = false) InitiateHandoverRequest request,
            HttpServletRequest httpRequest) {
        long tenantId = TrustedRequestContextResolver.resolveTenantId(httpRequest, headerTenantId);
        long actorId = TrustedRequestContextResolver.resolveSubjectId(httpRequest, headerUserId);
        Long successorUserId = request == null ? null : request.successorUserId();
        String notes = request == null ? null : request.notes();
        List<HandoverTaskResponse> items = useCase.initiateOffboardingHandover(
                        tenantId, userId, successorUserId, notes, actorId)
                .stream()
                .map(HandoverTaskResponse::from)
                .toList();
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(ApiResponse.ok(items, UUID.randomUUID().toString()));
    }

    @GetMapping("/admin/v1/users/{userId}/offboarding-handover")
    @RequirePermission(resource = "user", operation = "read")
    public ResponseEntity<ApiResponse<List<HandoverTaskResponse>>> listHandover(
            @RequestHeader(value = "X-Tenant-Id", required = false) Long headerTenantId,
            @PathVariable long userId,
            HttpServletRequest httpRequest) {
        long tenantId = TrustedRequestContextResolver.resolveTenantId(httpRequest, headerTenantId);
        List<HandoverTaskResponse> items = useCase.listHandoverTasks(tenantId, userId).stream()
                .map(HandoverTaskResponse::from)
                .toList();
        return ResponseEntity.ok(ApiResponse.ok(items, UUID.randomUUID().toString()));
    }

    @PostMapping("/admin/v1/offboarding-handover/{taskId}/resolve")
    @RequirePermission(resource = "user", operation = "disable")
    public ResponseEntity<ApiResponse<ResolveHandoverResponse>> resolveHandover(
            @RequestHeader(value = "X-Tenant-Id", required = false) Long headerTenantId,
            @RequestHeader(value = "X-User-Id", required = false) Long headerUserId,
            @PathVariable long taskId,
            @Valid @RequestBody ResolveHandoverRequest request,
            HttpServletRequest httpRequest) {
        long tenantId = TrustedRequestContextResolver.resolveTenantId(httpRequest, headerTenantId);
        long actorId = TrustedRequestContextResolver.resolveSubjectId(httpRequest, headerUserId);
        boolean resolved = useCase.resolveHandoverTask(tenantId, taskId, request.status(), request.notes(), actorId);
        return ResponseEntity.ok(ApiResponse.ok(
                new ResolveHandoverResponse(String.valueOf(taskId), resolved),
                UUID.randomUUID().toString()));
    }

    @ExceptionHandler(TrustedContextViolationException.class)
    public ResponseEntity<ApiResponse<Void>> handleTrustedContextViolation(TrustedContextViolationException ex) {
        return ResponseEntity.status(HttpStatus.FORBIDDEN)
                .body(ApiResponse.error(ex.errorCode(), ex.getMessage(), UUID.randomUUID().toString()));
    }

    @ExceptionHandler(SecurityException.class)
    public ResponseEntity<ApiResponse<Void>> handleSecurityViolation(SecurityException ex) {
        String code = (ex.getMessage() != null && ex.getMessage().contains("IAM_CROSS_TENANT_IDENTITY_LINK_FORBIDDEN"))
                ? "IAM_CROSS_TENANT_IDENTITY_LINK_FORBIDDEN"
                : (ex.getMessage() != null && ex.getMessage().contains("IAM_TENANT_MEMBERSHIP_NOT_FOUND"))
                ? "IAM_TENANT_MEMBERSHIP_NOT_FOUND"
                : "IAM_PERMISSION_DENIED";
        return ResponseEntity.status(HttpStatus.FORBIDDEN)
                .body(ApiResponse.error(code, UUID.randomUUID().toString()));
    }

    @ExceptionHandler(IllegalArgumentException.class)
    public ResponseEntity<ApiResponse<Void>> handleIllegalArgument(IllegalArgumentException ex) {
        return ResponseEntity.badRequest()
                .body(ApiResponse.error("IAM_INVALID_REQUEST", ex.getMessage(), UUID.randomUUID().toString()));
    }

    public record SwitchTenantRequest(@jakarta.validation.constraints.NotNull Long targetTenantId) {
    }

    public record LinkGlobalPersonRequest(
            @NotBlank String fullName,
            String primaryEmail,
            String primaryPhone,
            String membershipRole,
            Boolean isDefault) {
    }

    public record InitiateHandoverRequest(Long successorUserId, String notes) {
    }

    public record ResolveHandoverRequest(@NotBlank String status, String notes) {
    }

    public record ResolveHandoverResponse(String taskId, boolean resolved) {
    }

    public record MembershipResponse(
            String id,
            String personId,
            String tenantId,
            String userId,
            String membershipRole,
            String status,
            boolean isDefault,
            Instant createdAt) {

        static MembershipResponse from(UserTenantMembership m) {
            return new MembershipResponse(
                    String.valueOf(m.id()),
                    String.valueOf(m.personId()),
                    String.valueOf(m.tenantId()),
                    String.valueOf(m.userId()),
                    m.membershipRole(),
                    m.status(),
                    m.isDefault(),
                    m.createdAt());
        }
    }

    public record HandoverTaskResponse(
            String id,
            String tenantId,
            String departingUserId,
            String successorUserId,
            String handoverDomain,
            String status,
            String notes,
            Instant completedAt,
            Instant createdAt) {

        static HandoverTaskResponse from(OffboardingHandoverTask t) {
            return new HandoverTaskResponse(
                    String.valueOf(t.id()),
                    String.valueOf(t.tenantId()),
                    String.valueOf(t.departingUserId()),
                    t.successorUserId() == null ? null : String.valueOf(t.successorUserId()),
                    t.handoverDomain(),
                    t.status(),
                    t.notes(),
                    t.completedAt(),
                    t.createdAt());
        }
    }
}
